package com.zike.app.core.srs

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zike.app.core.db.ZiKeDb
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WordEditorTest {

    private lateinit var helper: ZiKeDb
    private lateinit var db: SQLiteDatabase
    private lateinit var editor: WordEditor
    private lateinit var srs: SrsRepository
    private lateinit var vocab: VocabularyRepository

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        helper = ZiKeDb(ctx, name = null)
        db = helper.writableDatabase
        editor = WordEditor(db)
        srs = SrsRepository(db)
        vocab = VocabularyRepository(db)
    }

    @After
    fun tearDown() = helper.close()

    private fun insertWord(hanzi: String, pinyin: String, plain: String, num: String, gloss: String?): Long =
        db.insertOrThrow("words", null, ContentValues().apply {
            put("hanzi", hanzi)
            put("pinyin", pinyin)
            put("pinyin_plain", plain)
            put("pinyin_num", num)
            if (gloss != null) put("gloss", gloss)
            put("status", "ok")
        })

    @Test
    fun `edits hanzi pinyin and gloss`() {
        val id = insertWord("后人", "hòurén", "houren", "hou4 ren2", "descendants")
        srs.createCards("read", listOf(id))
        srs.createCards("listen", listOf(id))
        srs.createCards("produce", listOf(id))

        val result = editor.edit(id, "华人", "huaren", "ethnic Chinese person")

        assertTrue(result is EditWordResult.Saved)
        val word = vocab.find(id)!!
        assertEquals("华人", word.hanzi)
        assertEquals("huaren", word.pinyin)
        assertEquals("ethnic Chinese person", word.gloss)
        assertEquals(3, word.skills.size)
    }

    @Test
    fun `merge keeps target word and moves source cards and reviews`() {
        val source = insertWord("后人", "hòurén", "houren", "hou4 ren2", "wrong")
        val target = insertWord("华人", "huárén", "huaren", "hua2 ren2", "ethnic Chinese person")
        srs.createCards("read", listOf(source, target))
        srs.createCards("produce", listOf(source, target))

        // Give source read card review history so merge should keep it.
        val sourceRead = cardId(source, "read")
        srs.rate(sourceRead, Rating.GOOD, Instant.parse("2026-11-20T09:00:00Z"))
        val targetRead = cardId(target, "read")

        val result = editor.edit(source, "华人", "huaren", "ethnic Chinese person")

        assertTrue(result is EditWordResult.Saved)
        val saved = result as EditWordResult.Saved
        assertEquals(target, saved.wordId)
        assertTrue(saved.merged)
        assertNull(vocab.find(source))

        val merged = vocab.find(target)!!
        assertEquals("华人", merged.hanzi)
        assertEquals("huárén", merged.pinyin)
        assertEquals(listOf("produce", "read"), merged.skills.map { it.skill }.sorted())

        // Source read card (with history) should have been kept; target reviews moved.
        val readCard = merged.skills.first { it.skill == "read" }
        assertEquals(sourceRead, readCard.cardId)
        assertTrue(readCard.reps >= 1)
        assertEquals(0, countRows("cards", "id = ?", arrayOf(targetRead.toString())))
    }

    @Test
    fun `rejects invalid hanzi`() {
        val id = insertWord("学生", "xuésheng", "xuesheng", "xue2 sheng5", "student")

        val result = editor.edit(id, "student", "xuesheng", "student")

        assertTrue(result is EditWordResult.Invalid)
    }

    @Test
    fun `plan reports merge target before applying`() {
        val source = insertWord("后人", "hòurén", "houren", "hou4 ren2", "wrong")
        val target = insertWord("华人", "huárén", "huaren", "hua2 ren2", "ethnic Chinese person")

        val plan = editor.plan(source, "华人", "hua2ren2", "ethnic Chinese person").getOrThrow()

        assertEquals(target, plan.mergeTargetId)
        assertNotNull(vocab.find(source))
        assertNotNull(vocab.find(target))
    }

    private fun cardId(wordId: Long, skill: String): Long =
        db.rawQuery(
            "SELECT id FROM cards WHERE word_id = ? AND skill = ?",
            arrayOf(wordId.toString(), skill),
        ).use { c -> c.moveToFirst(); c.getLong(0) }

    private fun countRows(table: String, where: String, args: Array<String>): Int =
        db.rawQuery("SELECT COUNT(*) FROM $table WHERE $where", args).use { c ->
            c.moveToFirst(); c.getInt(0)
        }
}
