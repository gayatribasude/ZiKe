package com.zike.app.core.ingest

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import java.time.Instant

/** A malformed row kept on the fix shelf. Not a word, not scheduled. */
data class PendingRow(
    val id: Long,
    val lessonId: Long,
    val hanzi: String,
    /** Exactly what the notes said, so the learner can see the typo. */
    val pinyinRaw: String,
    val gloss: String,
    val issues: List<Issue>,
    /** Dictionary readings to offer as one-tap fixes. */
    val alternatives: List<String>,
    val lineNo: Int,
)

sealed class FixOutcome {
    data class Added(val wordId: Long) : FixOutcome()

    /** The corrected row is still ambiguous; the human must choose a reading. */
    data class StillNeedsReview(val message: String) : FixOutcome()

    data class Invalid(val message: String) : FixOutcome()
}

/**
 * Reads, resolves and discards `needs_review` rows.
 *
 * Accepting re-runs the same validator as import: the fix shelf is not a
 * loophole that lets bad data into `words`.
 */
class PendingRepository(
    private val db: SQLiteDatabase,
    private val validator: Validator,
) {

    fun list(): List<PendingRow> = db.rawQuery(
        "SELECT id, lesson_id, hanzi, pinyin_raw, gloss, issues, alternatives, line_no " +
            "FROM pending_rows ORDER BY line_no, id",
        null,
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(
                    PendingRow(
                        id = c.getLong(0),
                        lessonId = c.getLong(1),
                        hanzi = c.getString(2),
                        pinyinRaw = c.getString(3),
                        gloss = c.getString(4),
                        issues = parseIssues(c.getString(5)),
                        alternatives = c.getString(6).split(',').map { it.trim() }.filter { it.isNotEmpty() },
                        lineNo = c.getInt(7),
                    ),
                )
            }
        }
    }

    fun count(): Int = db.rawQuery("SELECT COUNT(*) FROM pending_rows", null).use { c ->
        c.moveToFirst(); c.getInt(0)
    }

    fun discard(id: Long) {
        db.delete("pending_rows", "id = ?", arrayOf(id.toString()))
    }

    /**
     * Validate the human's correction and, if it survives, write the word and
     * its occurrence. Returns the word id so the caller can create cards.
     */
    fun accept(id: Long, hanzi: String, pinyin: String, gloss: String): FixOutcome {
        val row = find(id) ?: return FixOutcome.Invalid("This row was already handled.")
        val cleanHanzi = hanzi.trim()

        if (cleanHanzi.isEmpty()) {
            return FixOutcome.Invalid("Enter the characters this word should be, or discard the row.")
        }
        if (!HAN.containsMatchIn(cleanHanzi)) {
            return FixOutcome.Invalid(
                "“$cleanHanzi” has no Chinese characters. Type hanzi, or discard the row.",
            )
        }

        val candidate = RawCandidate(
            hanzi = cleanHanzi,
            pinyinRaw = pinyin.trim().ifEmpty { null },
            glossRaw = gloss.trim().ifEmpty { null },
            lineNumber = row.lineNo,
        )
        val word = validator.validate(candidate)
        val status = word.status.dbValue()
            ?: return FixOutcome.StillNeedsReview(stillNeedsReview(word))

        db.beginTransaction()
        try {
            val now = Instant.now().toString()
            val existing = findWord(word.hanzi, word.forms.num)
            val wordId = if (existing == null) {
                db.insertOrThrow("words", null, ContentValues().apply {
                    put("hanzi", word.hanzi)
                    put("pinyin", word.forms.display)
                    put("pinyin_plain", word.forms.plain)
                    put("pinyin_num", word.forms.num)
                    put("gloss", word.gloss)
                    put("status", status)
                    put("origin", "manual")
                    put("first_lesson", row.lessonId)
                    put("created_at", now)
                })
            } else {
                db.execSQL(
                    "UPDATE words SET gloss = COALESCE(gloss, ?) WHERE id = ? AND (gloss IS NULL OR gloss = '')",
                    arrayOf(word.gloss, existing),
                )
                existing
            }

            db.execSQL(
                "INSERT OR IGNORE INTO word_occurrences (word_id, lesson_id, block_ref) VALUES (?, ?, ?)",
                arrayOf(wordId, row.lessonId, "line:${row.lineNo}"),
            )
            db.delete("pending_rows", "id = ?", arrayOf(id.toString()))
            db.setTransactionSuccessful()
            return FixOutcome.Added(wordId)
        } finally {
            db.endTransaction()
        }
    }

    private fun find(id: Long): PendingRow? = list().firstOrNull { it.id == id }

    private fun stillNeedsReview(word: ValidatedWord): String =
        if (word.alternatives.isNotEmpty()) {
            "Still needs a reading — choose one: ${word.alternatives.joinToString(", ")}."
        } else {
            "Still needs review (${word.issues.joinToString(", ") { it.humanName() }})."
        }

    private fun findWord(hanzi: String, pinyinNum: String): Long? =
        db.rawQuery(
            "SELECT id FROM words WHERE hanzi = ? AND pinyin_num = ?",
            arrayOf(hanzi, pinyinNum),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }

    private fun parseIssues(raw: String): List<Issue> =
        raw.split(',').mapNotNull { name ->
            Issue.entries.firstOrNull { it.name == name.trim() }
        }

    private companion object {
        val HAN = Regex("\\p{IsHan}")
    }
}
