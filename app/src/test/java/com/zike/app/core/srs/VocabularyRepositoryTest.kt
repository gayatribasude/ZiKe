package com.zike.app.core.srs

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zike.app.core.db.ZiKeDb
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class VocabularyRepositoryTest {

    private lateinit var helper: ZiKeDb
    private lateinit var db: SQLiteDatabase
    private lateinit var srs: SrsRepository
    private lateinit var vocab: VocabularyRepository

    private val now = Instant.parse("2026-11-20T09:00:00Z")

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        helper = ZiKeDb(ctx, name = null)
        db = helper.writableDatabase
        srs = SrsRepository(db)
        vocab = VocabularyRepository(db)
        seed()
    }

    @After
    fun tearDown() = helper.close()

    private fun seed() {
        insertWord("学生", "xuésheng", "xuesheng", "xue2 sheng5", "student")
        insertWord("银行", "yínháng", "yinhang", "yin2 hang2", "bank")
        insertWord("", "jue de", "juede", "jue de", "to think", status = "unverified")

        srs.createCards("read", now = now)
        srs.createCards("listen", now = now)
        srs.createCards("produce", now = now)
    }

    private fun insertWord(
        hanzi: String,
        pinyin: String,
        plain: String,
        num: String,
        gloss: String,
        status: String = "ok",
    ): Long = db.insertOrThrow("words", null, ContentValues().apply {
        put("hanzi", hanzi)
        put("pinyin", pinyin)
        put("pinyin_plain", plain)
        put("pinyin_num", num)
        put("gloss", gloss)
        put("status", status)
    })

    private fun wordId(hanzi: String): Long =
        db.rawQuery("SELECT id FROM words WHERE hanzi = ?", arrayOf(hanzi)).use {
            it.moveToFirst(); it.getLong(0)
        }

    private fun cardId(wordId: Long, skill: String): Long =
        db.rawQuery(
            "SELECT id FROM cards WHERE word_id = ? AND skill = ?",
            arrayOf(wordId.toString(), skill),
        ).use { it.moveToFirst(); it.getLong(0) }

    private fun schedule(cardId: Long, dueAt: Instant) {
        db.execSQL(
            "UPDATE cards SET due_at = ?, state = 'review', reps = 3, stability = 12.4 WHERE id = ?",
            arrayOf(dueAt.toString(), cardId.toString()),
        )
    }

    @Test
    fun `lists every word with its cards`() {
        val words = vocab.list()

        assertEquals(3, words.size)
        val xuesheng = words.first { it.hanzi == "学生" }
        assertEquals("student", xuesheng.gloss)
        assertEquals(3, xuesheng.activeSkills.size)
        assertEquals(listOf("read", "listen", "produce"), xuesheng.skills.map { it.skill })

        val pinyinOnly = words.first { it.hanzi.isBlank() }
        assertEquals("jue de", pinyinOnly.pinyin)
        assertEquals(listOf("produce"), pinyinOnly.skills.map { it.skill })
    }

    @Test
    fun `searches by hanzi, toneless pinyin and gloss`() {
        assertEquals(listOf("银行"), vocab.list("银行").map { it.hanzi })
        assertEquals(listOf("学生"), vocab.list("xuesheng").map { it.hanzi })
        assertEquals(listOf("学生"), vocab.list("stude").map { it.hanzi })
        assertEquals(listOf(""), vocab.list("jue").map { it.hanzi })
        assertTrue(vocab.list("nothing here").isEmpty())
    }

    @Test
    fun `find returns one word and unknown ids are null`() {
        val id = wordId("银行")

        assertEquals("bank", vocab.find(id)?.gloss)
        assertNull(vocab.find(999_999))
    }

    @Test
    fun `future and retired cards are reported honestly`() {
        val id = wordId("学生")
        schedule(cardId(id, "read"), now.plusSeconds(86_400))
        srs.retire(cardId(id, "listen"), now)

        val word = vocab.find(id)!!
        assertEquals(3, word.skills.size)
        assertEquals(2, word.activeSkills.size)
        assertTrue(word.skills.first { it.skill == "listen" }.suspended)
        assertEquals(1, word.dueCount(now)) // produce only
        assertEquals(now, word.nextDue) // the untouched produce card is due now
    }

    @Test
    fun `updates a word gloss`() {
        val id = wordId("学生")

        vocab.updateGloss(id, "learner")
        assertEquals("learner", vocab.find(id)?.gloss)

        vocab.updateGloss(id, "  ")
        assertNull(vocab.find(id)?.gloss)
    }
}
