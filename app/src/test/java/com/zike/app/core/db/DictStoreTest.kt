package com.zike.app.core.db

import android.database.sqlite.SQLiteConstraintException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zike.app.core.dict.DictEntry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DictStoreTest {

    private lateinit var helper: ZiKeDb
    private lateinit var store: DictStore

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        helper = ZiKeDb(ctx, name = null) // in-memory
        store = DictStore(helper.writableDatabase)
    }

    @After
    fun tearDown() = helper.close()

    private val sample = listOf(
        DictEntry("学生", "xue2 sheng5", "student/schoolchild"),
        DictEntry("银行", "yin2 hang2", "bank/CL:家[jia1]"),
        DictEntry("行", "xing2", "to walk/to go"),
        DictEntry("行", "hang2", "row/line"),
    )

    @Test
    fun `schema creates every table`() {
        val db = helper.writableDatabase
        val tables = db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_%'",
            null,
        ).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        listOf(
            "sources", "lessons", "media", "words", "word_occurrences", "sentences",
            "sentence_occurrences", "word_sentences", "cards", "reviews", "jobs",
            "settings", "overrides", "curriculum", "curriculum_state",
            "dict_cedict", "dict_hsk",
        ).forEach { assertTrue("missing table $it", it in tables) }
    }

    @Test
    fun `imports and looks up entries`() {
        assertEquals(4, store.replaceAll(sample.asSequence()))
        assertEquals(2, store.lookup("行").size)
        assertEquals("yin2 hang2", store.lookup("银行").single().pinyinNum)
        assertTrue(store.lookup("在见").isEmpty())
    }

    @Test
    fun `replace is idempotent, not additive`() {
        store.replaceAll(sample.asSequence())
        store.replaceAll(sample.asSequence())
        assertEquals(4, store.count())
    }

    @Test
    fun `searches dictionary glosses by English meaning`() {
        store.replaceAll(sample.asSequence())

        assertEquals(listOf("银行"), store.searchGloss("bank").map { it.simp })
        assertEquals(listOf("银行"), store.searchGloss("BANK").map { it.simp })
        assertEquals(listOf("行"), store.searchGloss("walk").map { it.simp })
        assertTrue(store.searchGloss("b").isEmpty())
        assertTrue(store.searchGloss("zzzz").isEmpty())
    }

    @Test
    fun `words are unique per hanzi and reading`() {
        val db = helper.writableDatabase
        db.execSQL(
            "INSERT INTO words (hanzi, pinyin, pinyin_plain, pinyin_num) VALUES ('行','xíng','xing','xing2')",
        )
        db.execSQL(
            "INSERT INTO words (hanzi, pinyin, pinyin_plain, pinyin_num) VALUES ('行','háng','hang','hang2')",
        )
        try {
            db.execSQL(
                "INSERT INTO words (hanzi, pinyin, pinyin_plain, pinyin_num) VALUES ('行','xíng','xing','xing2')",
            )
            throw AssertionError("duplicate word was accepted")
        } catch (expected: SQLiteConstraintException) {
            assertEquals(2, db.rawQuery("SELECT COUNT(*) FROM words", null).use { c ->
                c.moveToFirst(); c.getInt(0)
            })
        }
    }

    @Test
    fun `cards allow one per word per skill`() {
        val db = helper.writableDatabase
        db.execSQL(
            "INSERT INTO words (hanzi, pinyin, pinyin_plain, pinyin_num) VALUES ('学生','xuéshēng','xuesheng','xue2 sheng5')",
        )
        val wordId = db.rawQuery("SELECT id FROM words", null).use { c ->
            c.moveToFirst(); c.getLong(0)
        }
        db.execSQL("INSERT INTO cards (word_id, skill) VALUES ($wordId, 'read')")
        try {
            db.execSQL("INSERT INTO cards (word_id, skill) VALUES ($wordId, 'read')")
            throw AssertionError("duplicate card accepted")
        } catch (expected: SQLiteConstraintException) {
            assertTrue(true)
        }
        // A different skill is a different card.
        db.execSQL("INSERT INTO cards (word_id, skill) VALUES ($wordId, 'listen')")
        assertEquals(2, db.rawQuery("SELECT COUNT(*) FROM cards", null).use { c ->
            c.moveToFirst(); c.getInt(0)
        })
    }

    @Test
    fun `imports the real bundled dictionary`() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val started = System.currentTimeMillis()
        val count = store.importBundled(ctx.assets)
        val elapsed = System.currentTimeMillis() - started

        assertEquals(125_446, count)
        assertEquals("xue2 sheng5", store.lookup("学生").single().pinyinNum)
        // 行 genuinely has three readings in CC-CEDICT (xing2, hang2, hang4).
        val readings = store.lookup("行").map { it.pinyinNum }
        assertTrue(readings.contains("xing2"))
        assertTrue(readings.contains("hang2"))
        assertTrue(readings.size >= 2)
        assertFalse(store.isEmpty())
        println("full dictionary import: ${elapsed}ms")
    }
}
