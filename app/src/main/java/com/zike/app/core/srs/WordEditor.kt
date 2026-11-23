package com.zike.app.core.srs

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.zike.app.core.pinyin.Pinyin
import com.zike.app.core.pinyin.PinyinForms
import com.zike.app.core.pinyin.Syllables

sealed class EditWordResult {
    data class Saved(val wordId: Long, val merged: Boolean = false) : EditWordResult()
    data class Invalid(val message: String) : EditWordResult()
}

/**
 * Edits a word's identity (hanzi/pinyin) and/or gloss.
 *
 * Identity is `(hanzi, pinyin_num)`. When the edit lands on an existing word,
 * the two records are merged so cards/reviews/occurrences are preserved and
 * unique card-per-skill constraints stay intact.
 */
class WordEditor(private val db: SQLiteDatabase) {

    data class EditPlan(
        val wordId: Long,
        val hanzi: String,
        val forms: PinyinForms,
        val gloss: String?,
        val mergeTargetId: Long?,
    )

    fun plan(wordId: Long, hanziInput: String, pinyinInput: String, glossInput: String): Result<EditPlan> {
        val current = readWord(wordId) ?: return Result.failure(IllegalArgumentException("That word no longer exists."))
        val gloss = glossInput.trim().ifEmpty { null }

        val hanzi = hanziInput.trim()
        val pinyinRaw = pinyinInput.trim()

        val isPinyinOnly = hanzi.isEmpty() && current.hanzi.isEmpty()
        val hasHanzi = hanzi.any { it.isLetter() } && hanzi.any { it.code > 127 }

        val forms: PinyinForms
        val nextHanzi: String

        if (isPinyinOnly || (!hasHanzi && hanzi.isEmpty() && pinyinRaw.isNotEmpty())) {
            if (pinyinRaw.isEmpty()) return Result.failure(IllegalArgumentException("Enter the pinyin."))
            val canon = Pinyin.canon(pinyinRaw)
            if (canon.isBlank()) return Result.failure(IllegalArgumentException("Enter valid pinyin."))
            nextHanzi = ""
            forms = PinyinForms(
                display = canon,
                plain = canon.replace(Regex("[0-5]"), "").replace(" ", ""),
                num = canon,
            )
        } else {
            if (!hasHanzi) return Result.failure(IllegalArgumentException("Enter the hanzi (Chinese characters)."))
            if (pinyinRaw.isEmpty()) return Result.failure(IllegalArgumentException("Enter the pinyin."))
            val parsedTokens = Pinyin.parseLoose(pinyinRaw).flatMap { tok ->
                val t = Pinyin.normalizeSyllable(tok)
                val hasTone = t.any { it.isDigit() } || t.any { Pinyin.markedTone(it) != null }
                if (hasTone) listOf(t)
                else Syllables.segment(t.replace(Regex("[0-5]"), "")) ?: listOf(t)
            }
            var canon = Pinyin.canon(parsedTokens.joinToString(" "))
            if (canon.isBlank()) return Result.failure(IllegalArgumentException("Enter valid pinyin."))
            if (canon.none { it.isDigit() }) {
                val existing = findByToneless(hanzi, canon)
                canon = existing ?: canon.split(" ").filter { it.isNotBlank() }.joinToString(" ") { "${it}5" }
            }
            nextHanzi = hanzi
            forms = PinyinForms(
                display = Pinyin.marksFromNumbers(canon),
                plain = canon.replace(Regex("[0-5]"), "").replace(" ", ""),
                num = canon,
            )
        }

        val targetId = findWord(nextHanzi, forms.num)
        val mergeTargetId = if (targetId != null && targetId != wordId) targetId else null
        return Result.success(EditPlan(wordId, nextHanzi, forms, gloss, mergeTargetId))
    }

    fun apply(plan: EditPlan): EditWordResult {
        db.beginTransaction()
        try {
            val result = if (plan.mergeTargetId == null) {
                updateWord(plan.wordId, plan.hanzi, plan.forms, plan.gloss)
                EditWordResult.Saved(plan.wordId)
            } else {
                mergeWords(sourceId = plan.wordId, targetId = plan.mergeTargetId, gloss = plan.gloss)
                EditWordResult.Saved(plan.mergeTargetId, merged = true)
            }
            db.setTransactionSuccessful()
            return result
        } finally {
            db.endTransaction()
        }
    }

    fun edit(wordId: Long, hanziInput: String, pinyinInput: String, glossInput: String): EditWordResult {
        val plan = plan(wordId, hanziInput, pinyinInput, glossInput).getOrElse {
            return EditWordResult.Invalid(it.message ?: "Invalid edit.")
        }
        return apply(plan)
    }

    private data class WordRow(val id: Long, val hanzi: String)

    private fun readWord(wordId: Long): WordRow? =
        db.rawQuery("SELECT id, hanzi FROM words WHERE id = ?", arrayOf(wordId.toString())).use { c ->
            if (c.moveToFirst()) WordRow(c.getLong(0), c.getString(1)) else null
        }

    private fun findWord(hanzi: String, pinyinNum: String): Long? =
        db.rawQuery(
            "SELECT id FROM words WHERE hanzi = ? AND pinyin_num = ?",
            arrayOf(hanzi, pinyinNum),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }

    private fun findByToneless(hanzi: String, toneless: String): String? {
        val want = toneless.replace(" ", "")
        return db.rawQuery(
            "SELECT pinyin_num FROM words WHERE hanzi = ?",
            arrayOf(hanzi),
        ).use { c ->
            while (c.moveToNext()) {
                val num = c.getString(0)
                if (Pinyin.toneless(num).replace(" ", "") == want) return@use num
            }
            null
        }
    }

    private fun updateWord(wordId: Long, hanzi: String, forms: PinyinForms, gloss: String?) {
        db.update(
            "words",
            ContentValues().apply {
                put("hanzi", hanzi)
                put("pinyin", forms.display)
                put("pinyin_plain", forms.plain)
                put("pinyin_num", forms.num)
                if (gloss != null) put("gloss", gloss) else putNull("gloss")
            },
            "id = ?",
            arrayOf(wordId.toString()),
        )
        // Pinyin-only words can't have read/listen cards.
        if (hanzi.isEmpty()) {
            db.delete("cards", "word_id = ? AND skill IN ('read','listen')", arrayOf(wordId.toString()))
        }
    }

    private fun mergeWords(sourceId: Long, targetId: Long, gloss: String?) {
        // Fill missing target gloss; prefer explicit gloss from edit.
        db.execSQL(
            "UPDATE words SET gloss = COALESCE(?, gloss, (SELECT gloss FROM words WHERE id = ?)) WHERE id = ?",
            arrayOf(gloss, sourceId.toString(), targetId.toString()),
        )
        // Keep target identity as-is; it already matches the edited canonical key.

        // Move occurrences.
        db.execSQL(
            "INSERT OR IGNORE INTO word_occurrences(word_id, lesson_id, block_ref) " +
                "SELECT ?, lesson_id, block_ref FROM word_occurrences WHERE word_id = ?",
            arrayOf(targetId.toString(), sourceId.toString()),
        )
        db.delete("word_occurrences", "word_id = ?", arrayOf(sourceId.toString()))

        // Move sentence links.
        db.execSQL(
            "INSERT OR IGNORE INTO word_sentences(word_id, sentence_id) " +
                "SELECT ?, sentence_id FROM word_sentences WHERE word_id = ?",
            arrayOf(targetId.toString(), sourceId.toString()),
        )
        db.delete("word_sentences", "word_id = ?", arrayOf(sourceId.toString()))

        mergeCards(sourceId, targetId)

        // Remove source word (cascades any leftovers).
        db.delete("words", "id = ?", arrayOf(sourceId.toString()))
    }

    private fun mergeCards(sourceId: Long, targetId: Long) {
        val sourceCards = readCards(sourceId)
        val targetCards = readCards(targetId).associateBy { it.skill }.toMutableMap()

        for (src in sourceCards) {
            val tgt = targetCards[src.skill]
            if (tgt == null) {
                db.execSQL(
                    "UPDATE cards SET word_id = ? WHERE id = ?",
                    arrayOf(targetId.toString(), src.id.toString()),
                )
                targetCards[src.skill] = src.copy(wordId = targetId)
            } else {
                // Keep the card with more review history; move reviews over.
                val keepSource = shouldKeepSource(src, tgt)
                if (keepSource) {
                    // Source becomes keeper: move target reviews into source, drop target, then move source.
                    db.execSQL("UPDATE reviews SET card_id = ? WHERE card_id = ?", arrayOf(src.id.toString(), tgt.id.toString()))
                    db.delete("cards", "id = ?", arrayOf(tgt.id.toString()))
                    db.execSQL("UPDATE cards SET word_id = ? WHERE id = ?", arrayOf(targetId.toString(), src.id.toString()))
                    targetCards[src.skill] = src.copy(wordId = targetId)
                } else {
                    db.execSQL("UPDATE reviews SET card_id = ? WHERE card_id = ?", arrayOf(tgt.id.toString(), src.id.toString()))
                    db.delete("cards", "id = ?", arrayOf(src.id.toString()))
                }
            }
        }

        // Pinyin-only target can't keep read/listen cards.
        val targetHanzi = db.rawQuery("SELECT hanzi FROM words WHERE id = ?", arrayOf(targetId.toString())).use {
            if (it.moveToFirst()) it.getString(0) else ""
        }
        if (targetHanzi.isEmpty()) {
            db.delete("cards", "word_id = ? AND skill IN ('read','listen')", arrayOf(targetId.toString()))
        }
    }

    private data class CardRow(
        val id: Long,
        val wordId: Long,
        val skill: String,
        val reps: Int,
        val lapses: Int,
        val stability: Double?,
        val suspended: Int,
    )

    private fun readCards(wordId: Long): List<CardRow> =
        db.rawQuery(
            "SELECT id, word_id, skill, reps, lapses, stability, suspended FROM cards WHERE word_id = ?",
            arrayOf(wordId.toString()),
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        CardRow(
                            id = c.getLong(0),
                            wordId = c.getLong(1),
                            skill = c.getString(2),
                            reps = c.getInt(3),
                            lapses = c.getInt(4),
                            stability = if (c.isNull(5)) null else c.getDouble(5),
                            suspended = c.getInt(6),
                        )
                    )
                }
            }
        }

    private fun shouldKeepSource(src: CardRow, tgt: CardRow): Boolean {
        if (src.suspended != tgt.suspended) return src.suspended == 0 // prefer active
        if (src.reps != tgt.reps) return src.reps > tgt.reps
        val ss = src.stability ?: -1.0
        val ts = tgt.stability ?: -1.0
        if (ss != ts) return ss > ts
        return src.lapses <= tgt.lapses
    }
}
