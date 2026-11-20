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

    private val pinyinOnlyNotes = """
        Day1
        1. juede - to think
        2. yi xia (isha) - a little
        3. yitian - a little
        4. ni guo de zenme yang - you living how? (How's your live)
        5. wo ting hao.
        6. wo bu tai hao.
        7. wo fei chang hao.
        8. da (ता)
        9. shang ke - taking a class/ starting a class
        10. yinwein - because
        11. ji ge - some
        12. suo yi - therefore
        13. dou - each and every (****) - ALL?
        14. gen - with
        15. ping chang - frequently
        16. location + zai + verb + de
        17. zhen de (ज्यंद)- really
        18. duo - plus
    """.trimIndent()

    @Test
    fun `pinyin-only class notes become candidates`() {
        val rows = IngestParser.candidates(pinyinOnlyNotes)

        // Lines 5-8 have no meaning, 16 is a grammar rule; everything else is a
        // pinyin - meaning row.
        assertEquals(13, rows.size)
        assertTrue(rows.all { it.hanzi.isEmpty() })
        assertEquals("to think", rows.first { it.glossRaw == "to think" }.glossRaw)
        assertEquals(
            listOf("jue de", "yi xia", "yi tian"),
            rows.take(3).map { it.pinyinRaw },
        )
    }

    @Test
    fun `pinyin-only notes survive typos and parentheticals`() {
        val rows = IngestParser.candidates(pinyinOnlyNotes)

        // `yinwein` is one deleted letter from yin|wei.
        assertEquals("yin wei", rows.first { it.glossRaw == "because" }.pinyinRaw)
        // Hindi gloss hints and missing space before the dash are stripped.
        assertEquals("zhen de", rows.first { it.glossRaw == "really" }.pinyinRaw)
        assertEquals(2, rows.count { it.glossRaw == "a little" })
        assertTrue(rows.any { it.pinyinRaw == "yi xia" })
    }

    @Test
    fun `prose is not mistaken for pinyin`() {
        val rows = IngestParser.candidates(pinyinOnlyNotes)
        assertTrue(rows.none { it.glossRaw?.contains("location") == true })
        assertTrue(rows.none { it.pinyinRaw?.contains("location") == true })
    }
}
