# Tasks

Legend: `[x]` done · `[ ]` next · `[~]` in progress

## M3 — Review loop

- [x] T3.1 `SrsRepository`: materialise cards, due queue, rate, retire
- [x] T3.2 FSRS-4.5 with injectable clock
- [x] T3.3 Home / Paste / Review / Retired screens
- [x] T3.4 Sibling spacing (max 2 deferrals) applied to the due queue
- [x] T3.5 `read` + `listen` cards created on import
- [x] T3.6 Pinyin-only notes (`juede - to think`) import as `produce`-only words;
      Import works without a separate preview tap
- [x] T3.7 Needs-review shelf (`pending_rows`): malformed rows are kept as
      questions, corrected through validation, or discarded; version-1
      databases migrate in place
- [x] T3.8 Word browser: searchable list of imported words and a detail view
      showing each skill's scheduling state (due/new/reps/lapses/stability),
      with "Review due" / "Practice ahead" that opens a one-word session. This
      answers "words exist but nothing is due" — the library is visible even
      when the scheduler is quiet.
- [x] T3.9 Add by meaning: typing an English word in the browser searches the
      bundled dictionary and lets the learner add a word (read/listen/produce
      cards) directly to the collection.
- [x] T3.10 Edit word meaning (gloss) from the word detail screen, so wrong or
      missing meanings can be corrected without changing the word identity or
      its scheduling history.
- [x] T3.11 Edit imported word hanzi/pinyin/meaning from word detail. Identity
      is `(hanzi, pinyin_num)`; edits that land on an existing word merge cards,
      reviews and occurrences safely instead of creating duplicates.

## M4 — Audio

- [x] T4.1 `AudioStore`: content-addressed names, size, clear
- [x] T4.2 `AndroidSpeech`: system TTS, WAV cache, MediaPlayer playback
- [x] T4.3 `listen` card hides hanzi; play/replay button
- [x] T4.4 Honest failure when no Chinese voice is installed
- [ ] T4.5 Cache cap + "clear audio cache" in settings
- [ ] T4.6 Voice picker (per-engine voice names)

## M5 — Produce

- [x] T5.1 Pinyin input field + tone-insensitive matching
- [x] T5.2 Resolve typed pinyin to the word's hanzi; reveal on check
- [x] T5.3 Create `produce` cards on import
- [ ] T5.4 Accept a hanzi answer typed with an IME (already accepted) and
      show alternate readings when the word is polyphonic

## M6 — Handwriting

- [ ] T6.1 Stroke capture canvas (no external data yet)
- [ ] T6.2 Self-check against the character, then reveal
- [ ] T6.3 Stroke-order data decision (hanzi-writer dataset vs none)
- [ ] T6.4 Create `handwrite` cards

## M7 — Speaking

- [ ] T7.1 `MediaRecorder` capture, playback next to TTS reference
- [ ] T7.2 Self-compare flow; no ASR in this phase
- [ ] T7.3 Create `speak` cards

## M8 — Settings / polish

- [ ] T8.1 Adjustable limits (currently 40k chars, 500 rows, 300 new words)
- [ ] T8.2 Daily new-card cap
- [ ] T8.3 Notion sync (optional; paste already works)
- [ ] T8.4 HSK chapter vocabulary source (deferred, see web prototype B1)
- [x] T8.5 Backup/export (full DB snapshot via SAF)
  - [x] Export: checkpointed/consistent DB copy written to a user-chosen file
        (CreateDocument). Includes words, cards/reviews/scheduling, pending,
        sources/lessons, settings — full progress restore.
  - [x] Import: validate backup (SQLite integrity, app DB, version <= current),
        warn that restore replaces all current data, replace DB, prompt restart.
        Older backups migrate forward on open.
  - [x] UI: Settings screen entry from Home; export/import actions with
        clear status and errors. TTS cache is regenerable (not required in
        backup contract).

## Guardrails

- Never truncate: throw a typed error with the limit in the message.
- Every feature lands with tests against the real schema/dictionary.
- A long paste, preview or gloss must never push actions off-screen:
  inputs are height-capped and their screens scroll.
- Keep the APK under ~20 MB and the build under 1.5 GB.
