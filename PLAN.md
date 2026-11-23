# 字课 ZiKe — native Android app

Offline-first HSK study app. Kotlin + Compose, single user, no server.
`../hsk/` is the web prototype and the original design of record; it is kept for
reference only. Where the two disagree, this file and the shipped code win.

## What it does

1. Paste lecture notes (markdown table, TSV, bullets).
2. Validate every row against CC-CEDICT + pinyin4j.
3. Commit words/lessons/occurrences, creating `read`, `listen` and `produce` cards.
4. Review with FSRS-4.5. Retirement moves cards to a browsable shelf.

## Invariants

- **Audio is synthesised from hanzi, never from pinyin.** A pinyin typo can
  never leak into what the learner hears.
- **Bulk limits throw typed errors.** Nothing is silently truncated.
- **`needs_review` rows are questions, not words.** They are kept in
  `pending_rows` for the fix shelf, never written to `words` and never
  scheduled. Fixing one re-runs the same validation as import.
- **Word identity is `(hanzi, pinyin_num)`.** Repeats merge into evidence.
- **Notes may be pinyin-only.** `juede - to think` has no characters, so it
  gets no `read`/`listen` card; the meaning → pinyin `produce` card is still
  real. It is stored with `hanzi = ''` and marked `unverified`.
- **Scheduling state lives in `cards`.** `reviews` is an audit log.
- **Tests use the real schema and the real 125k dictionary**, not mocks.

## Stack

- Kotlin 1.9.23, AGP 8.5.2, Gradle 8.7, JDK 21, min SDK 26 / target 34.
- SQLiteOpenHelper + `assets/schema/001_init.sql` (17 tables). No Room/KSP.
- CC-CEDICT shipped as `assets/cedict.tsv` (plain, 7.8 MB).
- pinyin4j fallback only; dictionary readings always win.
- Robolectric 4.12.2 for DB and Compose tests. No emulator required.

## Build

```sh
export JAVA_HOME="$HOME/.local/jdk-21"
export ANDROID_HOME="$HOME/.local/android-sdk"
~/.local/gradle-8.7/bin/gradle --no-daemon testDebugUnitTest assembleDebug
# app/build/outputs/apk/debug/app-debug.apk
```

Memory is capped for an 8 GB machine (`gradle.properties`): 1.5 GB heap, serial
GC, two workers, in-process Kotlin. Measured peak ≈ 771 MB.

## Backup (T8.5)

- **Export:** full, consistent SQLite snapshot of `zike.db` saved via SAF
  (CreateDocument). Restores vocabulary, cards/scheduling/reviews, pending rows,
  sources/lessons and settings. Reference data (`dict_cedict`) is included so a
  restore is self-contained.
- **Import:** user-selected file is validated (SQLite integrity, expected schema,
  `user_version` <= current). Restore **replaces** the local database after an
  explicit warning; the app restarts/reloads to bind the restored data. A backup
  from an older app version is migrated forward by the normal schema migrations.
- **Out of scope for now:** merging backups, exporting TTS cache (regenerable).
  Future user recordings (M7) must be included once they exist.

## Status

- M1 pinyin + dictionary — done
- M2 ingestion (parse, validate, limits, dedupe, needs-review shelf) — done
- Browse library (word list + detail) — done; see `T3.8` in TASKS
- M3 review loop (FSRS, retirement, screens) — done
- M3 audio (`listen` cards, Android TTS cache) — done
- M5 `produce` (English prompt → typed pinyin → hanzi) — done
- Backup/export (SAF snapshot, replace restore) — done
- Word meaning (gloss) editing from detail — done
- Word hanzi/pinyin/meaning editing with safe merge — done
- Next: handwriting canvas, speech recording

## Audio

- `AndroidSpeech` wraps the system TTS engine, Simplified Chinese, rate 1.0.
- Clips cached at `filesDir/audio/<sha256(voice + text)>.wav`.
- Cache is safe to delete; no database rows depend on it.
- If the device has no Chinese voice, the card says so instead of pretending.
- `listen` hides the hanzi until reveal. `read` shows it with a play button.

## Produce

- Prompt is the English gloss; hanzi and pinyin stay hidden.
- Accepts `xuesheng`, `xue sheng`, `xuésheng`, `xue2sheng5`, or `学生`.
- Syllables are required; tones are checked only when supplied. Omitting a
  neutral tone is not an error, a supplied wrong tone is.
- A check reveals the answer and says `Correct`, `Right syllables — check the
  tones`, or `Not quite`. FSRS rating stays manual: a lucky guess is not Easy.
