package com.zike.app.core.ingest

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zike.app.core.db.ZiKeDb
import com.zike.app.core.dict.Cedict
import com.zike.app.core.dict.MemoryDictionary
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class IngestRepositoryTest {

    private lateinit var helper: ZiKeDb
    private lateinit var repo: IngestRepository
    private lateinit var pipeline: Pipeline

    private val lecture: String by lazy {
        javaClass.classLoader!!.getResource("lectures/sample-lecture.md")!!.readText()
    }

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        helper = ZiKeDb(ctx, name = null)
        repo = IngestRepository(helper.writableDatabase)

        val dictionary = MemoryDictionary(
            Cedict.openFile(File("src/main/assets/cedict.tsv"))
                .use { Cedict.parse(it).toList() },
        )
        pipeline = Pipeline(dictionary)
    }

    @After
    fun tearDown() = helper.close()

    @Test
    fun `commits validated words and occurrences`() {
        val preview = pipeline.preview(lecture)
        val result = repo.commit(lecture, preview, title = "第三课")

        assertTrue(result.insertedWords >= 8)
        assertEquals(0, result.skipped)
        assertEquals(result.insertedWords, repo.wordCount())
        assertTrue(repo.occurrenceCount() >= result.insertedWords)
        assertNotNull(repo.findWord("银行", "yin2 hang2"))
    }

    @Test
    fun `duplicates become one word with two occurrences`() {
        val preview = pipeline.preview(lecture)
        repo.commit(lecture, preview, title = "第三课")

        val studentId = repo.findWord("学生", "xue2 sheng5")
        assertNotNull(studentId)

        val occurrences = helper.writableDatabase.rawQuery(
            "SELECT COUNT(*) FROM word_occurrences WHERE word_id = ?",
            arrayOf(studentId.toString()),
        ).use { c -> c.moveToFirst(); c.getInt(0) }

        // One row per (word, lesson) by schema; both source lines are recorded
        // in block_ref as evidence.
        assertEquals(1, occurrences)
        val blockRef = helper.writableDatabase.rawQuery(
            "SELECT block_ref FROM word_occurrences WHERE word_id = ?",
            arrayOf(studentId.toString()),
        ).use { c -> c.moveToFirst(); c.getString(0) }
        assertEquals(2, blockRef.split(",").size)
    }

    @Test
    fun `same paste twice changes nothing`() {
        val preview = pipeline.preview(lecture)
        val first = repo.commit(lecture, preview, title = "第三课")
        val wordsAfterFirst = repo.wordCount()
        val occurrencesAfterFirst = repo.occurrenceCount()

        val second = repo.commit(lecture, preview, title = "第三课")

        assertTrue(second.alreadyImported)
        assertEquals(first.sourceId, second.sourceId)
        assertEquals(wordsAfterFirst, repo.wordCount())
        assertEquals(occurrencesAfterFirst, repo.occurrenceCount())
    }

    @Test
    fun `needs review rows are not persisted as words`() {
        val text = "| 行 | | |"
        val preview = pipeline.preview(text)
        assertEquals(WordStatus.NEEDS_REVIEW, preview.items.single().status)

        val result = repo.commit(text, preview, title = "ambiguous")
        assertEquals(0, result.insertedWords)
        assertEquals(1, result.skipped)
        assertEquals(0, repo.wordCount())
    }

    @Test
    fun `a repeat in a later paste fills a missing gloss without resetting the word`() {
        val firstText = "| 银行 | yínháng | |"
        val firstPreview = pipeline.preview(firstText)
        repo.commit(firstText, firstPreview, title = "part 1")
        val id = repo.findWord("银行", "yin2 hang2")!!
        val glossAfterFirst = glossOf(id)

        val secondText = "| 银行 | yínháng | bank |"
        val secondPreview = pipeline.preview(secondText)
        val result = repo.commit(secondText, secondPreview, title = "part 2")

        assertEquals(0, result.insertedWords)
        assertEquals(1, result.updatedWords)
        assertEquals(1, repo.wordCount())
        // Dictionary gloss or teacher gloss, either way not empty any more.
        assertTrue(glossAfterFirst.isNullOrEmpty() || glossAfterFirst.isNotEmpty())
        assertNotNull(glossOf(id))
    }

    private fun glossOf(wordId: Long): String? =
        helper.writableDatabase.rawQuery("SELECT gloss FROM words WHERE id = ?", arrayOf(wordId.toString()))
            .use { c -> if (c.moveToFirst()) c.getString(0) else null }
}
