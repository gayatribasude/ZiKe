package com.zike.app.core.pinyin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinyinTest {

    @Test
    fun `converts CC-CEDICT u colon notation to ü`() {
        assertEquals("nü3 er2", Pinyin.canon("nu:3 er2"))
        assertEquals("lü4 se4", Pinyin.canon("lu:4 se4"))
    }

    @Test
    fun `normalizes neutral tone zero to five`() {
        assertEquals("fa5", Pinyin.canon("fa0"))
        assertEquals("de5", Pinyin.canon("de0"))
    }

    @Test
    fun `treats apostrophes as syllable separators`() {
        assertEquals("xī ān", Pinyin.canon("Xī'ān"))
        assertEquals("nǚ ér", Pinyin.canon("nǚ'ér"))
    }

    @Test
    fun `lowercases and collapses whitespace`() {
        assertEquals("ni3 hao3", Pinyin.canon("  Ni3   Hao3 "))
    }

    @Test
    fun `toneless strips tone digits and keeps syllables apart`() {
        assertEquals("xue sheng", Pinyin.toneless("xue2 sheng5"))
        assertEquals("lü se", Pinyin.toneless("lü4 se4"))
        assertTrue(Pinyin.sameSyllables("xue2 sheng5", "xue2 sheng1"))
        assertFalse(Pinyin.sameSyllables("xue2 sheng5", "lao3 shi1"))
    }

    @Test
    fun `offers the CEDICT r5 form for erhua`() {
        assertTrue(Pinyin.variants("na3 er2").contains("na3 r5"))
        assertTrue(Pinyin.variants("na3 r5").contains("na3 er2"))
        assertEquals(listOf("xue2 sheng1"), Pinyin.variants("xue2 sheng1"))
    }

    @Test
    fun `parses pinyin without spaces`() {
        assertEquals(listOf("ni3", "hao3"), Pinyin.parseLoose("ni3hao3"))
        assertEquals(listOf("xue2", "sheng1"), Pinyin.parseLoose("xue2 sheng1"))
        assertEquals(listOf("ni3", "hao3"), Pinyin.parseLoose("nǐ hǎo"))
        assertTrue(Pinyin.parseLoose("   ").isEmpty())
    }

    @Test
    fun `syllable distance counts tone edits`() {
        assertEquals(0, Pinyin.syllableDistance("xue2 sheng1", "xue2 sheng1"))
        assertEquals(1, Pinyin.syllableDistance("xue2 sheng1", "xue2 sheng4"))
        assertEquals(2, Pinyin.syllableDistance("xue2 sheng1", "lao3 shi1"))
        assertEquals(1, Pinyin.syllableDistance("xue2 sheng1", "xue2 sheng1 men5"))
    }

    @Test
    fun `parses unspaced tone-marked pinyin`() {
        assertEquals(listOf("yin2", "hang2"), Pinyin.parseLoose("yínháng"))
        assertEquals(listOf("xue2", "sheng1"), Pinyin.parseLoose("xuéshēng"))
        assertEquals(listOf("zhong1", "wen2"), Pinyin.parseLoose("zhōngwén"))
        assertEquals(listOf("lü4", "se4"), Pinyin.parseLoose("lǜsè"))
    }

    @Test
    fun `converts tone marks to tone numbers`() {
        assertEquals("xue2", Pinyin.numericSyllable("xué"))
        assertEquals("sheng1", Pinyin.numericSyllable("shēng"))
        assertEquals("lü4", Pinyin.numericSyllable("lǜ"))
        assertEquals("hao3", Pinyin.numericSyllable("hǎo"))
    }

    @Test
    fun `renders tone marks on the right vowel`() {
        assertEquals("xuéshēng", Pinyin.marksFromNumbers("xue2 sheng1"))
        assertEquals("nǐhǎo", Pinyin.marksFromNumbers("ni3 hao3"))
        assertEquals("lǜsè", Pinyin.marksFromNumbers("lü4 se4"))
        assertEquals("juéde", Pinyin.marksFromNumbers("jue2 de5"))
        assertEquals("liú", Pinyin.marksFromNumbers("liu2"))
    }

    @Test
    fun `apostrophe before vowel-initial later syllables`() {
        assertEquals("nǚ'ér", Pinyin.marksFromNumbers("nü3 er2"))
        assertEquals("xī'ān", Pinyin.marksFromNumbers("xi1 an1"))
    }

    @Test
    fun `generates pinyin for unambiguous words`() {
        assertEquals("lao3 shi1", PinyinGenerator.forms("老师").forms.num)
        assertEquals("zhong1 wen2", PinyinGenerator.forms("中文").forms.num)
        assertEquals("ni3 hao3", PinyinGenerator.forms("你好").forms.num)
        assertEquals("xue2 sheng1", PinyinGenerator.forms("学生").forms.num)
        assertEquals("lǎoshī", PinyinGenerator.forms("老师").forms.display)
        assertEquals("laoshi", PinyinGenerator.forms("老师").forms.plain)
    }

    @Test
    fun `flags characters it cannot read`() {
        val g = PinyinGenerator.forms("OK")
        assertEquals(2, g.nonChinese)
    }

    /**
     * Documents the known weakness of the fallback. These are not desired
     * results — they are why cards must take pinyin from CC-CEDICT first and
     * mark generator output `unverified`.
     */
    @Test
    fun `fallback is knowingly wrong on polyphones`() {
        assertEquals("yin2 xing2", PinyinGenerator.forms("银行").forms.num)   // not hang2
        assertEquals("yin1 le4", PinyinGenerator.forms("音乐").forms.num)     // not yue4
        assertEquals("zhong4 qing4", PinyinGenerator.forms("重庆").forms.num) // not chong2
        assertTrue(PinyinGenerator.forms("银行").ambiguous)
    }

    @Test
    fun `generator keeps ü as ü`() {
        assertEquals("lü4 se4", PinyinGenerator.forms("绿色").forms.num)
        assertEquals("lǜsè", PinyinGenerator.forms("绿色").forms.display)
    }
}
