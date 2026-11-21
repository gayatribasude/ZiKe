package com.zike.app.core.srs

import android.database.sqlite.SQLiteDatabase
import java.time.Instant

/** One card's scheduling snapshot, as shown on the word detail screen. */
data class SkillProgress(
    val cardId: Long,
    val skill: String,
    val phase: Phase,
    val dueAt: Instant?,
    val reps: Int,
    val lapses: Int,
    val stability: Double?,
    val suspended: Boolean,
)

/** A word plus all of its cards. The list screen and detail screen share this. */
data class WordSummary(
    val wordId: Long,
    val hanzi: String,
    val pinyin: String,
    val pinyinPlain: String,
    val gloss: String?,
    val status: String,
    val skills: List<SkillProgress>,
) {
    val activeSkills: List<SkillProgress> get() = skills.filter { !it.suspended }

    /** Earliest due among live cards; null means "no cards" or "not due yet". */
    val nextDue: Instant? get() = activeSkills.mapNotNull { it.dueAt }.minOrNull()

    fun dueCount(now: Instant): Int =
        activeSkills.count { it.dueAt == null || !it.dueAt.isAfter(now) }}

/**
 * Read-only browsing over `words` + `cards`. The app had no way to see what it
 * had learned; this is that view. No scheduling decisions live here.
 */
class VocabularyRepository(private val db: SQLiteDatabase) {

    fun list(query: String = ""): List<WordSummary> {
        val needle = query.trim()
        val like = "%$needle%"

        val sql = """
            SELECT w.id, w.hanzi, w.pinyin, w.pinyin_plain, w.gloss, w.status,
                   c.id, c.skill, c.state, c.suspended, c.due_at, c.reps, c.lapses, c.stability
            FROM words w
            LEFT JOIN cards c ON c.word_id = w.id
            WHERE ? = '' OR w.hanzi LIKE ? OR w.pinyin_plain LIKE ? OR IFNULL(w.gloss, '') LIKE ?
            ORDER BY w.id DESC,
                     CASE c.skill WHEN 'read' THEN 0 WHEN 'listen' THEN 1
                                  WHEN 'produce' THEN 2 WHEN 'handwrite' THEN 3
                                  WHEN 'speak' THEN 4 ELSE 5 END
        """.trimIndent()

        val grouped = LinkedHashMap<Long, WordSummary>()
        db.rawQuery(sql, arrayOf(needle, like, like, like)).use { c ->
            while (c.moveToNext()) {
                val wordId = c.getLong(0)
                val skill = if (c.isNull(6)) {
                    null
                } else {
                    SkillProgress(
                        cardId = c.getLong(6),
                        skill = c.getString(7),
                        phase = Phase.valueOf(c.getString(8).uppercase()),
                        suspended = c.getInt(9) == 1,
                        dueAt = if (c.isNull(10)) null else Instant.parse(c.getString(10)),
                        reps = c.getInt(11),
                        lapses = c.getInt(12),
                        stability = if (c.isNull(13)) null else c.getDouble(13),
                    )
                }

                val existing = grouped[wordId]
                grouped[wordId] = if (existing == null) {
                    WordSummary(
                        wordId = wordId,
                        hanzi = c.getString(1),
                        pinyin = c.getString(2),
                        pinyinPlain = c.getString(3),
                        gloss = if (c.isNull(4)) null else c.getString(4),
                        status = c.getString(5),
                        skills = listOfNotNull(skill),
                    )
                } else {
                    existing.copy(skills = existing.skills + listOfNotNull(skill))
                }
            }
        }
        return grouped.values.toList()
    }

    fun find(wordId: Long): WordSummary? = list().firstOrNull { it.wordId == wordId }

    /** Corrects the meaning shown for a word. Empty becomes null (no gloss). */
    fun updateGloss(wordId: Long, gloss: String?) {
        val value = gloss?.trim()?.ifEmpty { null }
        db.execSQL("UPDATE words SET gloss = ? WHERE id = ?", arrayOf(value, wordId.toString()))
    }
}
