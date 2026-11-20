package com.zike.app.core.srs

import android.content.ContentValues
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zike.app.core.db.ZiKeDb
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.temporal.ChronoUnit

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SrsRepositoryTest {

    private lateinit var helper: ZiKeDb
    private lateinit var repo: SrsRepository
    private val now = Instant.parse("2026-11-20T09:00:00Z")

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        helper = ZiKeDb(ctx, name = null)
        repo = SrsRepository(helper.writableDatabase)
        seedWords()
    }

    @After
    fun tearDown() = helper.close()

    private fun seedWords() {
        val db = helper.writableDatabase
        db.insertOrThrow("words", null, ContentValues().apply {
            put("hanzi", "学生")
            put("pinyin", "xuésheng")
            put("pinyin_plain", "xuesheng")
            put("pinyin_num", "xue2 sheng5")
            put("gloss", "student")
        })
        db.insertOrThrow("words", null, ContentValues().apply {
            put("hanzi", "银行")
            put("pinyin", "yínháng")
            put("pinyin_plain", "yinhang")
            put("pinyin_num", "yin2 hang2")
            put("gloss", "bank")
        })
    }

    @Test
    fun `creates one card per word and is idempotent`() {
        assertEquals(2, repo.createCards("read", now = now))
        assertEquals(0, repo.createCards("read", now = now))
        assertEquals(2, repo.due(now).size)
    }

    @Test
    fun `pinyin-only words get produce cards but not reading cards`() {
        helper.writableDatabase.insertOrThrow("words", null, ContentValues().apply {
            put("hanzi", "")
            put("pinyin", "jue de")
            put("pinyin_plain", "juede")
            put("pinyin_num", "jue de")
            put("gloss", "to think")
        })

        assertEquals(2, repo.createCards("read", now = now)) // hanzi words only
        assertEquals(3, repo.createCards("produce", now = now)) // all words

        val produce = repo.due(now).filter { it.skill == "produce" }
        val thinking = produce.first { it.gloss == "to think" }
        assertTrue(thinking.hanzi.isEmpty())
        assertEquals("jue de", thinking.pinyin)
    }

    @Test
    fun `different skills are different cards`() {
        repo.createCards("read", now = now)
        repo.createCards("listen", now = now)
        assertEquals(4, repo.due(now).size)
    }

    @Test
    fun `new cards are reviewable immediately`() {
        repo.createCards("read", now = now)
        assertEquals(2, repo.dueCount(now))
        val first = repo.due(now).first()
        assertEquals("student", first.gloss)
        assertEquals("read", first.skill)
    }

    @Test
    fun `rating schedules forward and logs the review`() {
        repo.createCards("read", now = now)
        val card = repo.due(now).first()

        val result = repo.rate(card.cardId, Rating.GOOD, now)
        assertTrue(result.card.dueAt!!.isAfter(now))
        assertEquals(Phase.REVIEW, result.card.phase)

        // No longer due today, and the log has exactly one entry.
        assertFalse(repo.due(now).any { it.cardId == card.cardId })
        val logged = helper.writableDatabase.rawQuery(
            "SELECT rating FROM reviews WHERE card_id = ?",
            arrayOf(card.cardId.toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(c.getInt(0)) } }
        assertEquals(listOf(3), logged)
    }

    @Test
    fun `again keeps the card in the near future, not the past`() {
        repo.createCards("read", now = now)
        val card = repo.due(now).first()
        val result = repo.rate(card.cardId, Rating.AGAIN, now)
        assertTrue(result.card.dueAt!!.isAfter(now))
        assertEquals(Phase.LEARNING, result.card.phase)
    }

    @Test
    fun `card becomes due again once its date passes`() {
        repo.createCards("read", now = now)
        val card = repo.due(now).first()
        repo.rate(card.cardId, Rating.GOOD, now)

        val later = now.plus(30, ChronoUnit.DAYS)
        assertTrue(repo.due(later).any { it.cardId == card.cardId })
    }

    @Test
    fun `retirement removes a card from the queue but keeps it browsable`() {
        repo.createCards("read", now = now)
        val card = repo.due(now).first()

        assertTrue(repo.retire(card.cardId, now))
        assertFalse(repo.due(now).any { it.cardId == card.cardId })
        assertEquals(1, repo.retired().size)
        assertEquals(card.hanzi, repo.retired().single().hanzi)

        assertTrue(repo.unretire(card.cardId))
        assertTrue(repo.due(now).any { it.cardId == card.cardId })
        assertTrue(repo.retired().isEmpty())
    }

    @Test
    fun `reps and lapses accumulate across reviews`() {
        repo.createCards("read", now = now)
        val card = repo.due(now).first()

        repo.rate(card.cardId, Rating.GOOD, now)
        val after = repo.findCard(card.cardId)!!
        assertEquals(1, after.state.reps)

        repo.rate(card.cardId, Rating.AGAIN, now.plus(1, ChronoUnit.DAYS))
        val lapsed = repo.findCard(card.cardId)!!
        assertEquals(2, lapsed.state.reps)
        assertEquals(1, lapsed.state.lapses)
        assertNotNull(lapsed.state.stability)
    }
}
