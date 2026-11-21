package com.zike.app.core.ingest

import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zike.app.core.db.ZiKeDb
import com.zike.app.core.dict.DictEntry
import com.zike.app.core.dict.MemoryDictionary
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PendingRepositoryTest {

    private lateinit var helper: ZiKeDb
    private lateinit var db: SQLiteDatabase
    private lateinit var ingest: IngestRepository
    private lateinit var pending: PendingRepository
    private lateinit var pipeline: Pipeline

    private val notes = """
        | 行 | xue2 sheng5 | row |
        | 银行 | yinhang | bank |
    """.trimIndent()

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        helper = ZiKeDb(ctx, name = null)
        db = helper.writableDatabase

        val dictionary = MemoryDictionary(
            listOf(
                DictEntry("学生", "xue2 sheng5", "student"),
                DictEntry("银行", "yin2 hang2", "bank"),
                DictEntry("行", "xing2", "to walk"),
                DictEntry("行", "hang2", "row"),
            ),
        )
        pipeline = Pipeline(dictionary)
        ingest = IngestRepository(db)
        pending = PendingRepository(db, Validator(dictionary))
    }

    @After
    fun tearDown() = helper.close()

    private fun importNotes(): CommitResult {
        val preview = pipeline.preview(notes)
        return ingest.commit(notes, preview, title = "第一课")
    }

    @Test
    fun `needs-review rows become questions, not words`() {
        val preview = pipeline.preview(notes)
        assertEquals(
            WordStatus.NEEDS_REVIEW,
            preview.items.first { it.hanzi == "行" }.status,
        )

        val result = importNotes()

        assertEquals(1, result.skipped)
        assertEquals(1, ingest.wordCount())
        assertNull(ingest.findWord("行", "xue2 sheng5"))
        assertEquals(1, pending.count())

        val row = pending.list().single()
        assertEquals("行", row.hanzi)
        assertEquals("xue2 sheng5", row.pinyinRaw)
        assertEquals("row", row.gloss)
        assertEquals(listOf(Issue.PINYIN_MISMATCH), row.issues)
        assertEquals(setOf("xing2", "hang2"), row.alternatives.toSet())
        assertEquals(1, row.lineNo)
    }

    @Test
    fun `re-importing the same notes does not duplicate the question`() {
        importNotes()
        val again = importNotes()

        assertTrue(again.alreadyImported)
        assertEquals(1, pending.count())
    }

    @Test
    fun `accepting a corrected reading writes the word and clears the question`() {
        importNotes()
        val row = pending.list().single()

        val outcome = pending.accept(row.id, "行", "hang2", "row")

        assertTrue(outcome is FixOutcome.Added)
        assertTrue(pending.list().isEmpty())
        assertEquals(2, ingest.wordCount())
        assertNotNull(ingest.findWord("行", "hang2"))

        val occurrences = db.rawQuery(
            "SELECT COUNT(*) FROM word_occurrences o JOIN words w ON w.id = o.word_id WHERE w.hanzi = '行'",
            null,
        ).use { c -> c.moveToFirst(); c.getInt(0) }
        assertEquals(1, occurrences)
    }

    @Test
    fun `accepting a corrected hanzi works when only the characters were wrong`() {
        importNotes()
        val row = pending.list().single()

        val outcome = pending.accept(row.id, "银行", "", "bank")

        assertTrue(outcome is FixOutcome.Added)
        assertTrue(pending.list().isEmpty())
        assertEquals(1, ingest.wordCount()) // merged into the existing 银行
        assertNotNull(ingest.findWord("银行", "yin2 hang2"))
    }

    @Test
    fun `a still-ambiguous row stays a question with the readings named`() {
        importNotes()
        val row = pending.list().single()

        val outcome = pending.accept(row.id, "行", "", "row")

        assertTrue(outcome is FixOutcome.StillNeedsReview)
        assertTrue((outcome as FixOutcome.StillNeedsReview).message.contains("xing2"))
        assertEquals(1, pending.count())
        assertEquals(1, ingest.wordCount())
    }

    @Test
    fun `a fix without hanzi is rejected, not imported`() {
        importNotes()
        val row = pending.list().single()

        assertTrue(pending.accept(row.id, "xing", "xing2", "walk") is FixOutcome.Invalid)
        assertTrue(pending.accept(row.id, "", "xing2", "walk") is FixOutcome.Invalid)
        assertEquals(1, pending.count())
        assertEquals(1, ingest.wordCount())
    }

    @Test
    fun `discarding a question removes it without touching words`() {
        importNotes()
        val row = pending.list().single()

        pending.discard(row.id)

        assertTrue(pending.list().isEmpty())
        assertEquals(1, ingest.wordCount())
    }

    @Test
    fun `handled questions report a friendly error instead of crashing`() {
        importNotes()
        val row = pending.list().single()
        pending.discard(row.id)

        val outcome = pending.accept(row.id, "行", "hang2", "row")

        assertTrue(outcome is FixOutcome.Invalid)
        assertTrue((outcome as FixOutcome.Invalid).message.contains("already"))
    }
}
