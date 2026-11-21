package com.zike.app.core.ingest

import android.database.sqlite.SQLiteDatabase
import java.time.Instant

data class CommitResult(
    val sourceId: Long,
    val lessonId: Long,
    val insertedWords: Int,
    val updatedWords: Int,
    val occurrences: Int,
    val skipped: Int,
    /** Cards materialised by the caller after the commit (read + listen). */
    val cardsCreated: Int = 0,
    /** Word rows touched by this import, so cards can be created for them. */
    val wordIds: List<Long> = emptyList(),
    /** Same text was already ingested — nothing changed. */
    val alreadyImported: Boolean = false,
)

/**
 * Writes a previewed paste.
 *
 * Only `ok`, `fixed` and `unverified` words become rows. `needs_review` items
 * are deliberately not persisted as words: they are questions, and persisting
 * them would create rows the scheduler must then learn to ignore.
 */
class IngestRepository(private val db: SQLiteDatabase) {

    fun commit(
        text: String,
        preview: IngestPreview,
        title: String? = null,
        kind: String = "paste",
    ): CommitResult {
        val hash = contentHash(text)
        val externalKey = title ?: hash.take(16)

        db.beginTransaction()
        try {
            val existingSource = db.rawQuery(
                "SELECT id FROM sources WHERE kind = ? AND external_key = ? AND hash = ?",
                arrayOf(kind, externalKey, hash),
            ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }

            if (existingSource != null) {
                val lessonId = latestLesson(existingSource) ?: 0L
                db.setTransactionSuccessful()
                return CommitResult(
                    sourceId = existingSource,
                    lessonId = lessonId,
                    insertedWords = 0,
                    updatedWords = 0,
                    occurrences = 0,
                    skipped = preview.items.size,
                    alreadyImported = true,
                )
            }

            val now = Instant.now().toString()
            val sourceId = db.insertOrThrow("sources", null, android.content.ContentValues().apply {
                put("kind", kind)
                put("external_key", externalKey)
                put("title", title)
                put("markdown", text)
                put("hash", hash)
                put("fetched_at", now)
            })

            val lessonId = db.insertOrThrow("lessons", null, android.content.ContentValues().apply {
                put("source_id", sourceId)
                put("title", title)
                put("created_at", now)
            })

            var inserted = 0
            var updated = 0
            var occurrences = 0
            var skipped = 0
            val touched = mutableListOf<Long>()

            for (word in preview.items) {
                val dbStatus = word.status.dbValue()
                if (dbStatus == null) {
                    skipped++
                    // A needs-review row is a question, not a word: keep it on
                    // the fix shelf instead of letting the typo disappear.
                    if (word.status == WordStatus.NEEDS_REVIEW) {
                        savePending(word, sourceId, lessonId, now)
                    }
                    continue
                }

                val wordId = findWord(word.hanzi, word.forms.num)
                val id = if (wordId == null) {
                    inserted++
                    db.insertOrThrow("words", null, android.content.ContentValues().apply {
                        put("hanzi", word.hanzi)
                        put("pinyin", word.forms.display)
                        put("pinyin_plain", word.forms.plain)
                        put("pinyin_num", word.forms.num)
                        put("gloss", word.gloss)
                        put("status", dbStatus)
                        put("origin", "teacher_extra")
                        put("first_lesson", lessonId)
                        put("created_at", now)
                    })
                } else {
                    updated++
                    // Repeats are evidence: fill gaps, never overwrite the gloss
                    // or disturb whatever the scheduler knows.
                    db.execSQL(
                        "UPDATE words SET gloss = COALESCE(gloss, ?) WHERE id = ? AND (gloss IS NULL OR gloss = '')",
                        arrayOf(word.gloss, wordId),
                    )
                    wordId
                }

                touched += id

                val added = db.compileStatement(
                    "INSERT OR IGNORE INTO word_occurrences (word_id, lesson_id, block_ref) VALUES (?, ?, ?)",
                ).apply {
                    bindLong(1, id)
                    bindLong(2, lessonId)
                    bindString(3, word.lines.sorted().joinToString(",") { "line:$it" }
                        .ifEmpty { "line:${word.candidate?.lineNumber ?: 0}" })
                }.executeInsert()

                if (added > 0) occurrences++
            }

            db.setTransactionSuccessful()
            return CommitResult(
                sourceId = sourceId,
                lessonId = lessonId,
                insertedWords = inserted,
                updatedWords = updated,
                occurrences = occurrences,
                skipped = skipped,
                wordIds = touched,
            )
        } finally {
            db.endTransaction()
        }
    }

    fun wordCount(): Int = db.rawQuery("SELECT COUNT(*) FROM words", null).use { c ->
        c.moveToFirst(); c.getInt(0)
    }

    /**
     * Records one malformed row for the fix shelf. `INSERT OR IGNORE` makes a
     * repeated import of the same lesson idempotent: the human sees one
     * question per malformed line, not one per import attempt.
     */
    private fun savePending(
        word: ValidatedWord,
        sourceId: Long,
        lessonId: Long,
        now: String,
    ) {
        db.insertWithOnConflict(
            "pending_rows",
            null,
            android.content.ContentValues().apply {
                put("source_id", sourceId)
                put("lesson_id", lessonId)
                put("hanzi", word.hanzi)
                put("pinyin_raw", word.candidate?.pinyinRaw ?: word.forms.num)
                put("gloss", word.gloss.orEmpty())
                put("issues", word.issues.joinToString(",") { it.name })
                put("alternatives", word.alternatives.joinToString(","))
                put("line_no", word.lines.firstOrNull() ?: word.candidate?.lineNumber ?: 0)
                put("created_at", now)
            },
            android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE,
        )
    }

    fun occurrenceCount(): Int =
        db.rawQuery("SELECT COUNT(*) FROM word_occurrences", null).use { c ->
            c.moveToFirst(); c.getInt(0)
        }

    fun findWord(hanzi: String, pinyinNum: String): Long? =
        db.rawQuery(
            "SELECT id FROM words WHERE hanzi = ? AND pinyin_num = ?",
            arrayOf(hanzi, pinyinNum),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }

    private fun latestLesson(sourceId: Long): Long? =
        db.rawQuery(
            "SELECT id FROM lessons WHERE source_id = ? ORDER BY id DESC LIMIT 1",
            arrayOf(sourceId.toString()),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }
}
