package com.zike.app.core.srs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.math.abs

class FsrsTest {

    private val now = Instant.parse("2026-11-20T09:00:00Z")

    /** A card that has been seen a few times. */
    private fun reviewed(stability: Double = 10.0, difficulty: Double = 5.0) = SrsCard(
        stability = stability,
        difficulty = difficulty,
        reps = 3,
        phase = Phase.REVIEW,
        lastReview = now.minus(10, ChronoUnit.DAYS),
        dueAt = now,
    )

    @Test
    fun `retrievability is 90 percent exactly at the scheduled interval`() {
        assertEquals(0.9, Fsrs.retrievability(10.0, 10.0), 1e-9)
        assertEquals(0.9, Fsrs.retrievability(3.0, 3.0), 1e-9)
    }

    @Test
    fun `interval is stable at 90 percent retention`() {
        assertTrue(abs(Fsrs.intervalFor(10.0) - 10.0) < 1e-6)
        assertTrue(abs(Fsrs.intervalFor(1.0) - 1.0) < 1e-6)
    }

    @Test
    fun `a new card uses the published initial stability`() {
        val result = Fsrs.schedule(SrsCard(), Rating.GOOD, now)
        assertEquals(3.1262, result.card.stability!!, 1e-9)
        assertEquals(Phase.REVIEW, result.card.phase)
        assertEquals(1, result.card.reps)
        assertEquals(0, result.card.lapses)
        // Due roughly three days out, never minutes.
        assertTrue(result.intervalDays > 3.0 - 1e-6)
    }

    @Test
    fun `again on a new card makes it learn soon and counts a lapse`() {
        val result = Fsrs.schedule(SrsCard(), Rating.AGAIN, now)
        assertEquals(Phase.LEARNING, result.card.phase)
        assertEquals(1, result.card.lapses)
        assertTrue(result.intervalDays < 1.0)
        assertEquals(0.4072, result.card.stability!!, 1e-9)
    }

    @Test
    fun `hard is shorter than good and easy is longer`() {
        val hard = Fsrs.schedule(reviewed(), Rating.HARD, now).intervalDays
        val good = Fsrs.schedule(reviewed(), Rating.GOOD, now).intervalDays
        val easy = Fsrs.schedule(reviewed(), Rating.EASY, now).intervalDays

        assertTrue("hard $hard < good $good", hard < good)
        assertTrue("good $good < easy $easy", good < easy)
    }

    @Test
    fun `forgetting shortens stability and enters relearning`() {
        val result = Fsrs.schedule(reviewed(stability = 10.0), Rating.AGAIN, now)
        assertEquals(Phase.RELEARNING, result.card.phase)
        assertEquals(1, result.card.lapses)
        assertTrue(result.card.stability!! <= 10.0)
    }

    @Test
    fun `difficulty stays inside the published bounds`() {
        var card = SrsCard()
        repeat(30) {
            card = Fsrs.schedule(card, Rating.EASY, card.dueAt ?: now).card
        }
        assertTrue(card.difficulty!! >= 1.0)
        assertTrue(card.difficulty!! <= 10.0)

        var bad = SrsCard()
        repeat(10) {
            bad = Fsrs.schedule(bad, Rating.AGAIN, bad.dueAt ?: now).card
        }
        assertTrue(bad.difficulty!! >= 1.0)
        assertTrue(bad.difficulty!! <= 10.0)
    }

    @Test
    fun `successful reviews grow the interval`() {
        var card = reviewed()
        var previous = Fsrs.intervalFor(card.stability!!)
        repeat(5) {
            val result = Fsrs.schedule(card, Rating.GOOD, card.dueAt ?: now)
            card = result.card
            assertTrue("interval should grow: $previous → ${result.intervalDays}", result.intervalDays >= previous)
            previous = result.intervalDays
        }
    }

    @Test
    fun `due dates are in the future and match the interval`() {
        val result = Fsrs.schedule(reviewed(), Rating.GOOD, now)
        val due = result.card.dueAt!!
        assertTrue(due.isAfter(now))
        val days = (due.toEpochMilli() - now.toEpochMilli()) / 86_400_000.0
        assertTrue(abs(days - result.intervalDays) < 0.01)
    }

    @Test
    fun `retrievability decays with time and flags an overdue card`() {
        assertTrue(Fsrs.retrievability(1.0, 10.0) > Fsrs.retrievability(30.0, 10.0))
        assertTrue(Fsrs.retrievability(30.0, 10.0) < 0.9)

        // An overdue card still schedules forward; it never stays due in the past.
        val overdue = Fsrs.schedule(
            reviewed().copy(lastReview = now.minus(60, ChronoUnit.DAYS)),
            Rating.GOOD,
            now,
        )
        assertTrue(overdue.card.dueAt!!.isAfter(now))
    }
}
