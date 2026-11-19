-- 0001_init.sql — full schema, PLAN §7
-- All timestamps are ISO-8601 strings (UTC).
-- Booleans are INTEGER 0/1.

PRAGMA foreign_keys = ON;

-- ── provenance ────────────────────────────────────────────────────────────────

CREATE TABLE sources (
  id           INTEGER PRIMARY KEY AUTOINCREMENT,
  kind         TEXT NOT NULL CHECK (kind IN ('notion', 'paste', 'inbox')),
  external_key TEXT NOT NULL,
  title        TEXT,
  markdown     TEXT NOT NULL,
  hash         TEXT NOT NULL,
  fetched_at   TEXT NOT NULL,
  UNIQUE (kind, external_key, hash)
);

CREATE TABLE lessons (
  id         INTEGER PRIMARY KEY AUTOINCREMENT,
  source_id  INTEGER NOT NULL REFERENCES sources(id) ON DELETE CASCADE,
  level      TEXT,
  chapter    INTEGER,
  title      TEXT,
  date       TEXT,
  created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE INDEX lessons_source ON lessons(source_id);

-- ── media (before sentences, which reference it) ──────────────────────────────

CREATE TABLE media (
  id          INTEGER PRIMARY KEY AUTOINCREMENT,
  sha256      TEXT NOT NULL UNIQUE,
  kind        TEXT NOT NULL CHECK (kind IN ('tts', 'recording')),
  voice       TEXT,
  path        TEXT NOT NULL,
  duration_ms INTEGER,
  created_at  TEXT NOT NULL DEFAULT (datetime('now'))
);

-- ── vocabulary ────────────────────────────────────────────────────────────────

CREATE TABLE words (
  id           INTEGER PRIMARY KEY AUTOINCREMENT,
  hanzi        TEXT NOT NULL,              -- simplified, canonical
  pinyin       TEXT NOT NULL,              -- display: xuésheng
  pinyin_plain TEXT NOT NULL,              -- search: xuesheng
  pinyin_num   TEXT NOT NULL,              -- canonical key: xue2 sheng1
  pos          TEXT,
  gloss        TEXT,
  gloss_alts   TEXT,                       -- JSON [{text, source}]
  level        TEXT,
  status       TEXT NOT NULL DEFAULT 'ok'
               CHECK (status IN ('ok', 'fixed', 'unverified')),
  origin       TEXT NOT NULL DEFAULT 'teacher_extra'
               CHECK (origin IN ('curriculum', 'teacher_extra', 'manual')),
  first_lesson INTEGER REFERENCES lessons(id) ON DELETE SET NULL,
  created_at   TEXT NOT NULL DEFAULT (datetime('now')),
  UNIQUE (hanzi, pinyin_num)
);

CREATE INDEX words_hanzi        ON words(hanzi);
CREATE INDEX words_pinyin_plain ON words(pinyin_plain);

CREATE TABLE word_occurrences (
  word_id   INTEGER NOT NULL REFERENCES words(id)   ON DELETE CASCADE,
  lesson_id INTEGER NOT NULL REFERENCES lessons(id) ON DELETE CASCADE,
  block_ref TEXT,
  PRIMARY KEY (word_id, lesson_id)
);

CREATE TABLE sentences (
  id          INTEGER PRIMARY KEY AUTOINCREMENT,
  hanzi       TEXT NOT NULL,
  pinyin      TEXT,
  translation TEXT,
  norm_hash   TEXT NOT NULL UNIQUE,
  origin      TEXT NOT NULL DEFAULT 'teacher'
              CHECK (origin IN ('teacher', 'mine', 'generated')),
  audio_id    INTEGER REFERENCES media(id) ON DELETE SET NULL,
  created_at  TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE TABLE sentence_occurrences (
  sentence_id INTEGER NOT NULL REFERENCES sentences(id) ON DELETE CASCADE,
  lesson_id   INTEGER NOT NULL REFERENCES lessons(id)   ON DELETE CASCADE,
  block_ref   TEXT,
  PRIMARY KEY (sentence_id, lesson_id)
);

CREATE TABLE word_sentences (
  word_id     INTEGER NOT NULL REFERENCES words(id)     ON DELETE CASCADE,
  sentence_id INTEGER NOT NULL REFERENCES sentences(id) ON DELETE CASCADE,
  PRIMARY KEY (word_id, sentence_id)
);

-- ── scheduling ────────────────────────────────────────────────────────────────

CREATE TABLE cards (
  id               INTEGER PRIMARY KEY AUTOINCREMENT,
  word_id          INTEGER REFERENCES words(id)     ON DELETE CASCADE,
  sentence_id      INTEGER REFERENCES sentences(id) ON DELETE CASCADE,
  skill            TEXT NOT NULL
                   CHECK (skill IN ('read', 'listen', 'produce', 'cloze',
                                    'handwrite', 'speak', 'tone')),
  suspended        INTEGER NOT NULL DEFAULT 0,
  suspended_reason TEXT CHECK (suspended_reason IN ('leech', 'retired', 'manual')),
  retired_at       TEXT,
  stability        REAL,
  difficulty       REAL,
  due_at           TEXT,
  last_review      TEXT,
  reps             INTEGER NOT NULL DEFAULT 0,
  lapses           INTEGER NOT NULL DEFAULT 0,
  state            TEXT NOT NULL DEFAULT 'new'
                   CHECK (state IN ('new', 'learning', 'review', 'relearning')),
  elapsed_days     INTEGER,
  scheduled_days   INTEGER,
  created_at       TEXT NOT NULL DEFAULT (datetime('now')),
  -- exactly one subject
  CHECK ((word_id IS NOT NULL) <> (sentence_id IS NOT NULL))
);

CREATE UNIQUE INDEX cards_word_skill
  ON cards(word_id, skill) WHERE word_id IS NOT NULL;
CREATE UNIQUE INDEX cards_sentence_skill
  ON cards(sentence_id, skill) WHERE sentence_id IS NOT NULL;
CREATE INDEX cards_due ON cards(suspended, due_at);

CREATE TABLE reviews (
  id          INTEGER PRIMARY KEY AUTOINCREMENT,
  card_id     INTEGER NOT NULL REFERENCES cards(id) ON DELETE CASCADE,
  rating      INTEGER NOT NULL CHECK (rating BETWEEN 1 AND 4),
  reviewed_at TEXT NOT NULL,
  elapsed_ms  INTEGER
);

CREATE INDEX reviews_card ON reviews(card_id, reviewed_at);

-- ── jobs (PLAN §8 / TECHNICAL §8) ─────────────────────────────────────────────

CREATE TABLE jobs (
  id         TEXT PRIMARY KEY,
  source_id  INTEGER REFERENCES sources(id) ON DELETE SET NULL,
  state      TEXT NOT NULL,
  progress   INTEGER NOT NULL DEFAULT 0,
  message    TEXT,
  error      TEXT,
  plan_json  TEXT,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);

CREATE INDEX jobs_state ON jobs(state);

-- ── config & learned corrections ──────────────────────────────────────────────

CREATE TABLE settings (
  key   TEXT PRIMARY KEY,
  value TEXT NOT NULL
);

CREATE TABLE overrides (
  id        INTEGER PRIMARY KEY AUTOINCREMENT,
  kind      TEXT NOT NULL CHECK (kind IN ('pinyin', 'hanzi', 'gloss')),
  from_text TEXT NOT NULL,
  to_text   TEXT NOT NULL,
  hits      INTEGER NOT NULL DEFAULT 1,
  UNIQUE (kind, from_text, to_text)
);

-- ── curriculum: the syllabus, independent of notes (P9) ───────────────────────

CREATE TABLE curriculum (
  id         INTEGER PRIMARY KEY AUTOINCREMENT,
  variant    TEXT NOT NULL DEFAULT 'hsk2.0',
  level      TEXT NOT NULL,
  chapter    INTEGER NOT NULL,
  ord        INTEGER NOT NULL,
  hanzi      TEXT NOT NULL,
  pinyin_num TEXT NOT NULL,
  UNIQUE (variant, level, chapter, hanzi, pinyin_num)
);

CREATE INDEX curriculum_chapter ON curriculum(variant, level, chapter);

CREATE TABLE curriculum_state (
  curriculum_id INTEGER PRIMARY KEY REFERENCES curriculum(id) ON DELETE CASCADE,
  state         TEXT NOT NULL
                CHECK (state IN ('expected', 'imported', 'known', 'skipped')),
  decided_at    TEXT
);

-- ── reference data (imported once) ────────────────────────────────────────────

CREATE TABLE dict_cedict (
  trad       TEXT,
  simp       TEXT NOT NULL,
  pinyin_num TEXT NOT NULL,
  glosses    TEXT NOT NULL
);

CREATE INDEX dict_cedict_simp   ON dict_cedict(simp);
CREATE INDEX dict_cedict_pinyin ON dict_cedict(pinyin_num);

CREATE TABLE dict_hsk (
  hanzi      TEXT NOT NULL,
  pinyin_num TEXT NOT NULL,
  level      INTEGER NOT NULL,
  variant    TEXT NOT NULL DEFAULT 'hsk2.0',
  PRIMARY KEY (variant, hanzi, pinyin_num)
);
