package com.zike.app.core.ingest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IngestParserTest {

    private val lecture: String by lazy {
        javaClass.classLoader!!.getResource("lectures/sample-lecture.md")!!.readText()
    }

    private val parsed: List<RawCandidate> by lazy { IngestParser.candidates(lecture) }

    @Test
    fun `reads every word line from the sample lecture`() {
        // 6 table rows + 4 bullet lines; headers, separators and prose are skipped.
        assertEquals(10, parsed.size)
        assertEquals(
            listOf("银行", "学生", "学生", "在见", "刷卡", "存钱", "取钱", "密码", "手续费", "打折"),
            parsed.map { it.hanzi },
        )
    }

    @Test
    fun `table columns map to pinyin and gloss`() {
        val bank = parsed.first()
        assertEquals("银行", bank.hanzi)
        assertEquals("yínháng", bank.pinyinRaw)
        assertEquals("bank", bank.glossRaw)
        assertEquals(RawCandidate.Shape.TABLE_ROW, bank.shape)
    }

    @Test
    fun `multi-syllable pinyin survives`() {
        val deposit = parsed.first { it.hanzi == "存钱" }
        assertEquals("cún qián", deposit.pinyinRaw)
        assertEquals("to deposit money", deposit.glossRaw)
    }

    @Test
    fun `duplicates are kept — dedupe is a later stage with evidence`() {
        assertEquals(2, parsed.count { it.hanzi == "学生" })
    }

    @Test
    fun `bare lines keep the whole tail as gloss when no tone is present`() {
        val discount = parsed.first { it.hanzi == "打折" }
        assertNull(discount.pinyinRaw)
        assertEquals("without tones here", discount.glossRaw)
    }

    @Test
    fun `strips bullets and numbering`() {
        val withdraw = parsed.first { it.hanzi == "取钱" }
        assertEquals("qǔ qián", withdraw.pinyinRaw)
        assertEquals("to withdraw money", withdraw.glossRaw)
    }

    @Test
    fun `pinyin without tones still maps to the right column`() {
        // "xuesheng" has no tone marks, so it scores 1 — but it is the only
        // latin cell, so it still becomes the pinyin and "student" the gloss.
        val row = parsed.first { it.hanzi == "学生" && it.pinyinRaw == "xuesheng" }
        assertEquals("student", row.glossRaw)
    }

    @Test
    fun `ignores prose, headings and separators`() {
        assertTrue(parsed.none { it.hanzi == "第三课" })
        assertTrue(parsed.none { it.glossRaw?.contains("生词") == true })
    }

    @Test
    fun `tab separated lines are accepted`() {
        val text = "密码\tmì mǎ\tpassword\n手续费\tshǒu xù fèi\tservice fee"
        val rows = IngestParser.candidates(text)
        assertEquals(2, rows.size)
        assertEquals("mì mǎ", rows[0].pinyinRaw)
        assertEquals("service fee", rows[1].glossRaw)
    }

    @Test
    fun `empty input produces nothing`() {
        assertTrue(IngestParser.candidates("").isEmpty())
        assertTrue(IngestParser.candidates("\n\n   \n").isEmpty())
    }
}
