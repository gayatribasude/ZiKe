package com.zike.app.core.srs

import java.time.Duration
import java.time.Instant
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Again / Hard / Good / Easy, as four buttons on the review screen. */
enum class Rating { AGAIN, HARD, GOOD, EASY }

enum class Phase { NEW, LEARNING, REVIEW, RELEARNING }

data class SrsCard(
    val stability: Double? = null,
    val difficulty: Double? = null,
    val reps: Int = 0,
    val lapses: Int = 0,
    val phase: Phase = Phase.NEW,
    val dueAt: Instant? = null,
    val lastReview: Instant? = null,
    val elapsedDays: Int? = null,
    val scheduledDays: Int? = null,
)

data class SrsResult(
    val card: SrsCard,
    /** Days until the next review (fractional for short steps). */
    val intervalDays: Double,
)

/**
 * FSRS-4.5, default weights, no randomness.
 *
 * Chosen over a hand-rolled SM-2 because the app's promise is "fewer reviews
 * for the same retention"; approximating that promise would be worse than
 * using the published model. No fuzz: determinism makes tests and reasoning
 * possible, and one user never needs load spreading.
 */
object Fsrs {

    /** FSRS-4.5 default parameters (17 values). */
    private val W = doubleArrayOf(
        0.4072, 1.1829, 3.1262, 15.4722, 7.2102, 0.5316, 1.0651, 0.0234,
        1.616, 0.1544, 1.0824, 1.9813, 0.0953, 0.2975, 2.2042, 0.2407, 2.9466,
    )

    private const val DECAY = -0.5
    private const val FACTOR = 19.0 / 81.0 // makes R(t=S) = 0.9 exactly
    private const val DESIRED_RETENTION = 0.9
    private const val MIN_STABILITY = 0.01
    private const val MAX_INTERVAL_DAYS = 3650.0
    private const val MIN_INTERVAL_MINUTES = 10.0
    private const val MIN_INTERVAL_DAYS = MIN_INTERVAL_MINUTES / (24.0 * 60.0)

    fun retrievability(elapsedDays: Double, stability: Double): Double {
        if (stability <= 0.0) return 0.0
        return (1.0 + FACTOR * elapsedDays / stability).pow(DECAY)
    }

    /** Interval that lands on [DESIRED_RETENTION] for a given stability. */
    fun intervalFor(stability: Double): Double =
        (stability / FACTOR) * (DESIRED_RETENTION.pow(1.0 / DECAY) - 1.0)

    fun schedule(card: SrsCard, rating: Rating, now: Instant): SrsResult {
        val r = rating.ordinal + 1 // 1..4

        // New card: stability and difficulty come straight from the rating.
        if (card.stability == null || card.phase == Phase.NEW) {
            val stability = max(MIN_STABILITY, W[r - 1])
            val difficulty = clampDifficulty(W[4] - (r - 3) * W[5])
            val interval = max(intervalFor(stability), MIN_INTERVAL_DAYS)
            return SrsResult(
                card = card.copy(
                    stability = stability,
                    difficulty = difficulty,
                    reps = card.reps + 1,
                    lapses = card.lapses + if (rating == Rating.AGAIN) 1 else 0,
                    phase = if (rating == Rating.AGAIN) Phase.LEARNING else Phase.REVIEW,
                    dueAt = now.plusMillis((interval * 86_400_000).toLong()),
                    lastReview = now,
                    elapsedDays = 0,
                    scheduledDays = interval.toInt(),
                ),
                intervalDays = interval,
            )
        }

        val stability = card.stability
        val difficulty = card.difficulty ?: W[4]
        val lastReview = card.lastReview ?: now
        val elapsedDays = max(
            0.0,
            Duration.between(lastReview, now).seconds / 86_400.0,
        )
        val retrievability = retrievability(elapsedDays, stability)
        val forgotten = rating == Rating.AGAIN

        val nextDifficulty = nextDifficulty(difficulty, r)
        val (nextStability, phase) = if (forgotten) {
            val s = forgetStability(stability, difficulty, retrievability)
            s to Phase.RELEARNING
        } else {
            successStability(stability, difficulty, retrievability, r) to Phase.REVIEW
        }

        val interval = max(intervalFor(nextStability), MIN_INTERVAL_DAYS)
            .coerceAtMost(MAX_INTERVAL_DAYS)

        return SrsResult(
            card = card.copy(
                stability = nextStability,
                difficulty = nextDifficulty,
                reps = card.reps + 1,
                lapses = card.lapses + if (forgotten) 1 else 0,
                phase = phase,
                dueAt = now.plusMillis((interval * 86_400_000).toLong()),
                lastReview = now,
                elapsedDays = elapsedDays.toInt(),
                scheduledDays = interval.toInt(),
            ),
            intervalDays = interval,
        )
    }

    private fun successStability(
        stability: Double,
        difficulty: Double,
        retrievability: Double,
        rating: Int,
    ): Double {
        val hardPenalty = if (rating == 2) W[15] else 1.0
        val easyBonus = if (rating == 4) W[16] else 1.0
        val growth = exp(W[8]) *
            (11.0 - difficulty) *
            stability.pow(-W[9]) *
            (exp((1.0 - retrievability) * W[10]) - 1.0) *
            hardPenalty *
            easyBonus
        return max(MIN_STABILITY, stability * (1.0 + growth))
    }

    private fun forgetStability(
        stability: Double,
        difficulty: Double,
        retrievability: Double,
    ): Double {
        val s = W[11] *
            difficulty.pow(-W[12]) *
            ((stability + 1.0).pow(W[13]) - 1.0) *
            exp((1.0 - retrievability) * W[14])
        return max(MIN_STABILITY, min(s, stability))
    }

    private fun nextDifficulty(difficulty: Double, rating: Int): Double {
        val delta = -W[6] * (rating - 3)
        val next = difficulty + delta
        // Mean reversion towards the "Easy" starting difficulty.
        val reverted = W[7] * W[4] + (1.0 - W[7]) * next
        return clampDifficulty(reverted)
    }

    private fun clampDifficulty(d: Double): Double = min(10.0, max(1.0, d))
}
