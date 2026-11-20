package com.zike.app.core.srs

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import java.time.Instant

data class ReviewCard(
    val cardId: Long,
    val wordId: Long,
    val hanzi: String,
    val pinyin: String,
    val pinyinPlain: String,
    val gloss: String?,
    val skill: String,
    val state: SrsCard,
    /** Canonical reading (`xue2 sheng5`); empty only for hand-built cards. */
    val pinyinNum: String = "",
)

/**
 * Scheduling state lives in `cards`; every rating also appends to `reviews`.
 * The log is what makes "why is this card due in 40 days" answerable later.
 */
class SrsRepository(private val db: SQLiteDatabase) {

    /**
     * Materialises cards for words that do not have them yet. The partial
     * unique index guarantees one card per (word, skill) even under races.
     */
    fun createCards(
        skill: String = "read",
        onlyWordIds: Collection<Long>? = null,
        now: Instant = Instant.now(),
    ): Int {
        val args = mutableListOf<String>(skill)
        val filter = if (onlyWordIds != null) {
            val placeholders = onlyWordIds.joinToString(",") { "?" }
            args += onlyWordIds.map { it.toString() }
            "AND w.id IN ($placeholders)"
        } else {
            ""
        }

        // Pinyin-only notes have no characters to show or speak. They can still
        // be produced from their meaning, so only produce cards are allowed.
        val hanziFilter = if (skill == "produce") "" else "AND w.hanzi <> '' "

        val wordIds = db.rawQuery(
            "SELECT w.id FROM words w " +
                "WHERE NOT EXISTS (SELECT 1 FROM cards c WHERE c.word_id = w.id AND c.skill = ?) " +
                hanziFilter +
                filter,
            args.toTypedArray(),
        ).use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0)) }
        }

        var created = 0
        db.beginTransaction()
        try {
            for (wordId in wordIds) {
                val values = ContentValues().apply {
                    put("word_id", wordId)
                    put("skill", skill)
                    put("state", "new")
                    put("due_at", now.toString())
                }
                db.insertWithOnConflict("cards", null, values, SQLiteDatabase.CONFLICT_IGNORE)
                created++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return created
    }

    fun dueCount(now: Instant = Instant.now()): Int =
        db.rawQuery(
            "SELECT COUNT(*) FROM cards WHERE suspended = 0 " +
                "AND (due_at IS NULL OR due_at <= ?)",
            arrayOf(now.toString()),
        ).use { c -> c.moveToFirst(); c.getInt(0) }

    /** Due now, oldest first, with sibling cards kept apart. */
    fun due(now: Instant = Instant.now(), limit: Int = 50): List<ReviewCard> {
        val cards = db.rawQuery(
            "SELECT c.id, c.word_id, w.hanzi, w.pinyin, w.pinyin_plain, w.gloss, c.skill, " +
                "c.stability, c.difficulty, c.reps, c.lapses, c.state, c.due_at, c.last_review, " +
                "c.elapsed_days, c.scheduled_days, w.pinyin_num " +
                "FROM cards c JOIN words w ON w.id = c.word_id " +
                "WHERE c.suspended = 0 AND c.word_id IS NOT NULL " +
                "AND (c.due_at IS NULL OR c.due_at <= ?) " +
                "ORDER BY c.due_at IS NULL, c.due_at, c.id LIMIT ?",
            arrayOf(now.toString(), limit.toString()),
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        ReviewCard(
                            cardId = c.getLong(0),
                            wordId = c.getLong(1),
                            hanzi = c.getString(2),
                            pinyin = c.getString(3),
                            pinyinPlain = c.getString(4),
                            gloss = if (c.isNull(5)) null else c.getString(5),
                            skill = c.getString(6),
                            state = SrsCard(
                                stability = if (c.isNull(7)) null else c.getDouble(7),
                                difficulty = if (c.isNull(8)) null else c.getDouble(8),
                                reps = c.getInt(9),
                                lapses = c.getInt(10),
                                phase = Phase.valueOf(c.getString(11).uppercase()),
                                dueAt = if (c.isNull(12)) null else Instant.parse(c.getString(12)),
                                lastReview = if (c.isNull(13)) null else Instant.parse(c.getString(13)),
                                elapsedDays = if (c.isNull(14)) null else c.getInt(14),
                                scheduledDays = if (c.isNull(15)) null else c.getInt(15),
                            ),
                            pinyinNum = c.getString(16),
                        ),
                    )
                }
            }
        }
        return SiblingSpacing.space(cards)
    }

    fun findCard(cardId: Long): ReviewCard? =
        db.rawQuery(
            "SELECT c.id, c.word_id, w.hanzi, w.pinyin, w.pinyin_plain, w.gloss, c.skill, " +
                "c.stability, c.difficulty, c.reps, c.lapses, c.state, c.due_at, c.last_review, " +
                "c.elapsed_days, c.scheduled_days, w.pinyin_num " +
                "FROM cards c JOIN words w ON w.id = c.word_id WHERE c.id = ?",
            arrayOf(cardId.toString()),
        ).use { c ->
            if (!c.moveToFirst()) return null
            ReviewCard(
                cardId = c.getLong(0),
                wordId = c.getLong(1),
                hanzi = c.getString(2),
                pinyin = c.getString(3),
                pinyinPlain = c.getString(4),
                gloss = if (c.isNull(5)) null else c.getString(5),
                skill = c.getString(6),
                state = SrsCard(
                    stability = if (c.isNull(7)) null else c.getDouble(7),
                    difficulty = if (c.isNull(8)) null else c.getDouble(8),
                    reps = c.getInt(9),
                    lapses = c.getInt(10),
                    phase = Phase.valueOf(c.getString(11).uppercase()),
                    dueAt = if (c.isNull(12)) null else Instant.parse(c.getString(12)),
                    lastReview = if (c.isNull(13)) null else Instant.parse(c.getString(13)),
                    elapsedDays = if (c.isNull(14)) null else c.getInt(14),
                    scheduledDays = if (c.isNull(15)) null else c.getInt(15),
                ),
                pinyinNum = c.getString(16),
            )
        }

    fun rate(cardId: Long, rating: Rating, now: Instant = Instant.now()): SrsResult {
        val card = findCard(cardId) ?: error("no card $cardId")
        val result = Fsrs.schedule(card.state, rating, now)

        db.beginTransaction()
        try {
            db.update(
                "cards",
                ContentValues().apply {
                    put("stability", result.card.stability)
                    put("difficulty", result.card.difficulty)
                    put("reps", result.card.reps)
                    put("lapses", result.card.lapses)
                    put("state", result.card.phase.name.lowercase())
                    put("due_at", result.card.dueAt?.toString())
                    put("last_review", result.card.lastReview?.toString())
                    put("elapsed_days", result.card.elapsedDays)
                    put("scheduled_days", result.card.scheduledDays)
                },
                "id = ?",
                arrayOf(cardId.toString()),
            )
            db.insertOrThrow("reviews", null, ContentValues().apply {
                put("card_id", cardId)
                put("rating", rating.ordinal + 1)
                put("reviewed_at", now.toString())
                put(
                    "elapsed_ms",
                    card.state.lastReview?.let { java.time.Duration.between(it, now).toMillis() },
                )
            })
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return result
    }

    /** Retirement keeps the row and its history; it only leaves the queue. */
    fun retire(cardId: Long, now: Instant = Instant.now()): Boolean =
        db.update(
            "cards",
            ContentValues().apply {
                put("suspended", 1)
                put("suspended_reason", "retired")
                put("retired_at", now.toString())
            },
            "id = ?",
            arrayOf(cardId.toString()),
        ) > 0

    fun unretire(cardId: Long): Boolean =
        db.update(
            "cards",
            ContentValues().apply {
                put("suspended", 0)
                putNull("suspended_reason")
                putNull("retired_at")
            },
            "id = ?",
            arrayOf(cardId.toString()),
        ) > 0

    /** Browsable retirement shelf — everything kept, nothing scheduled. */
    fun retired(): List<ReviewCard> =
        db.rawQuery(
            "SELECT c.id, c.word_id, w.hanzi, w.pinyin, w.pinyin_plain, w.gloss, c.skill, " +
                "c.stability, c.difficulty, c.reps, c.lapses, c.state, c.due_at, c.last_review, " +
                "w.pinyin_num " +
                "FROM cards c JOIN words w ON w.id = c.word_id " +
                "WHERE c.suspended = 1 ORDER BY c.retired_at DESC",
            null,
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        ReviewCard(
                            cardId = c.getLong(0),
                            wordId = c.getLong(1),
                            hanzi = c.getString(2),
                            pinyin = c.getString(3),
                            pinyinPlain = c.getString(4),
                            gloss = if (c.isNull(5)) null else c.getString(5),
                            skill = c.getString(6),
                            state = SrsCard(
                                stability = if (c.isNull(7)) null else c.getDouble(7),
                                difficulty = if (c.isNull(8)) null else c.getDouble(8),
                                reps = c.getInt(9),
                                lapses = c.getInt(10),
                                phase = Phase.valueOf(c.getString(11).uppercase()),
                            ),
                            pinyinNum = c.getString(14),
                        ),
                    )
                }
            }
        }
}
