-- 0002_pending_rows.sql — rows that need a human decision before import.
--
-- These are questions, not words: they never enter `words` and never get a
-- card. Keeping them here (rather than dropping them at commit time) means a
-- typo can be fixed later instead of vanishing with the paste.

CREATE TABLE pending_rows (
  id           INTEGER PRIMARY KEY AUTOINCREMENT,
  source_id    INTEGER REFERENCES sources(id) ON DELETE CASCADE,
  lesson_id    INTEGER NOT NULL REFERENCES lessons(id) ON DELETE CASCADE,
  hanzi        TEXT NOT NULL,
  pinyin_raw   TEXT NOT NULL DEFAULT '',   -- exactly what the notes said
  gloss        TEXT NOT NULL DEFAULT '',
  issues       TEXT NOT NULL DEFAULT '',   -- comma-separated Issue names
  alternatives TEXT NOT NULL DEFAULT '',   -- comma-separated readings
  line_no      INTEGER NOT NULL DEFAULT 0,
  created_at   TEXT NOT NULL DEFAULT (datetime('now')),
  -- Re-importing the same lesson must not duplicate the question.
  UNIQUE (lesson_id, hanzi, pinyin_raw, gloss)
);

CREATE INDEX pending_rows_lesson ON pending_rows(lesson_id);
