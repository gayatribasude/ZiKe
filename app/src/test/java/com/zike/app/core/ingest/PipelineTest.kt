package com.zike.app.core.ingest

import com.zike.app.core.dict.DictEntry
import com.zike.app.core.dict.MemoryDictionary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PipelineTest {

    private val dictionary = MemoryDictionary(
        listOf(
            DictEntry("学生", "xue2 sheng5", "student"),
            DictEntry("银行", "yin2 hang2", "bank"),
            DictEntry("行", "xing2", "to walk"),
            DictEntry("行", "hang2", "row"),
        ),
    )

    @Test
    fun `merges duplicates inside one paste`() {
        val text = """
            | 学生 | xuéshēng | student |
            | 学生 | xuéshēng | pupil |
            | 银行 | yínháng | bank |
        """.trimIndent()

        val preview = Pipeline(dictionary).preview(text)
        assertEquals(3, preview.totalCandidates)
        assertEquals(2, preview.items.size)
        assertEquals(1, preview.duplicatesMerged)

        val student = preview.items.first { it.hanzi == "学生" }
        assertEquals("student", student.gloss) // first gloss wins
    }

    @Test
    fun `one bad duplicate is enough to ask the human`() {
        val text = """
            | 学生 | xuéshēng | student |
            | 学生 | lao3 shi1 | wrong reading |
        """.trimIndent()

        val preview = Pipeline(dictionary).preview(text)
        assertEquals(WordStatus.NEEDS_REVIEW, preview.items.single().status)
    }

    @Test
    fun `rejects oversized pastes loudly`() {
        val error = assertThrows(IngestException::class.java) {
            Pipeline(dictionary, Limits(maxPasteChars = 50)).preview("学".repeat(51))
        }
        assertEquals(IngestCode.TOO_LARGE, error.code)
        assertTrue(error.message!!.contains("51 characters"))
        assertTrue(error.message!!.contains("bulk=1"))
    }

    @Test
    fun `refuses more rows than one import should handle`() {
        val text = (1..12).joinToString("\n") { "| 学生 | xuéshēng | student |" }
        val error = assertThrows(IngestException::class.java) {
            Pipeline(dictionary, Limits(maxItems = 10)).preview(text)
        }
        assertEquals(IngestCode.TOO_MANY_ITEMS, error.code)
        assertTrue(error.message!!.contains("12 word rows"))
    }

    @Test
    fun `import shock is an error, not a warning`() {
        val text = "| 打工魂 | | spirit |\n| 卷王 | | grind king |\n| 干饭王 | | rice king |"
        val error = assertThrows(IngestException::class.java) {
            Pipeline(dictionary, Limits(maxNewWords = 2)).preview(text)
        }
        assertEquals(IngestCode.IMPORT_SHOCK, error.code)
        assertTrue(error.message!!.contains("3 new words"))
    }

    @Test
    fun `bulk mode raises limits deliberately`() {
        val text = (1..12).joinToString("\n") { "| 学生 | xuéshēng | student |" }
        val preview = Pipeline(dictionary, Limits(maxItems = 10, bulk = true)).preview(text)
        assertEquals(1, preview.items.size)
    }

    @Test
    fun `pinyin-only notes are kept as unverified, meaning-to-pinyin cards`() {
        val text = """
            | 1. juede - to think
            | 2. shang ke - taking a class
            | 3. yinwein - because
        """.trimIndent()

        val preview = Pipeline(MemoryDictionary(emptyList())).preview(text)

        assertEquals(3, preview.items.size)
        assertTrue(preview.items.all { it.hanzi.isEmpty() })
        assertTrue(preview.items.all { it.status == WordStatus.UNVERIFIED })
        assertTrue(preview.items.all { Issue.NO_HANZI in it.issues })
        assertEquals(listOf("jue de", "shang ke", "yin wei"), preview.items.map { it.forms.display })
    }

    @Test
    fun `counts statuses for the review screen`() {
        val text = """
            | 银行 | yínháng | bank |
            | 学生 | xuesheng | student |
            | 在见 | zàijiàn | goodbye |
            | 行 | | |
        """.trimIndent()

        val preview = Pipeline(dictionary).preview(text)
        assertEquals(1, preview.count(WordStatus.OK))
        assertEquals(1, preview.count(WordStatus.FIXED))
        assertEquals(1, preview.count(WordStatus.UNVERIFIED))
        assertEquals(1, preview.count(WordStatus.NEEDS_REVIEW))
        assertEquals(2, preview.schedulable.size) // ok + fixed only
    }
}
