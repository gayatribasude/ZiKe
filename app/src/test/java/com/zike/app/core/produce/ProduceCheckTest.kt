package com.zike.app.core.produce

import org.junit.Assert.assertEquals
import org.junit.Test

class ProduceCheckTest {

    private val bank = "yin2 hang2"
    private val student = "xue2 sheng5"

    @Test
    fun `toneless pinyin is accepted`() {
        assertEquals(ProduceVerdict.CORRECT, ProduceCheck.check("yinhang", "银行", bank))
    }

    @Test
    fun `spaces and case do not matter`() {
        assertEquals(ProduceVerdict.CORRECT, ProduceCheck.check("YIN HANG", "银行", bank))
    }

    @Test
    fun `tone marks are accepted`() {
        assertEquals(ProduceVerdict.CORRECT, ProduceCheck.check("yínháng", "银行", bank))
    }

    @Test
    fun `tone numbers are accepted`() {
        assertEquals(ProduceVerdict.CORRECT, ProduceCheck.check("yin2hang2", "银行", bank))
        assertEquals(ProduceVerdict.CORRECT, ProduceCheck.check("yin2 hang2", "银行", bank))
    }

    @Test
    fun `wrong tone is reported separately from wrong syllables`() {
        assertEquals(ProduceVerdict.TONES, ProduceCheck.check("yin4 hang2", "银行", bank))
        assertEquals(ProduceVerdict.TONES, ProduceCheck.check("yin3 hang2", "银行", bank))
    }

    @Test
    fun `omitting a neutral tone is not an error`() {
        assertEquals(ProduceVerdict.CORRECT, ProduceCheck.check("xue2 sheng", "学生", student))
        assertEquals(ProduceVerdict.CORRECT, ProduceCheck.check("xuésheng", "学生", student))
    }

    @Test
    fun `unspaced tone numbers split at the digits`() {
        assertEquals(ProduceVerdict.CORRECT, ProduceCheck.check("xue2sheng5", "学生", student))
        assertEquals(ProduceVerdict.TONES, ProduceCheck.check("xue3sheng5", "学生", student))
    }

    @Test
    fun `wrong syllables are wrong`() {
        assertEquals(ProduceVerdict.WRONG, ProduceCheck.check("xuesheng", "银行", bank))
        assertEquals(ProduceVerdict.WRONG, ProduceCheck.check("hello", "银行", bank))
    }

    @Test
    fun `typing the hanzi counts as correct`() {
        assertEquals(ProduceVerdict.CORRECT, ProduceCheck.check("银行", "银行", bank))
    }

    @Test
    fun `a pinyin-only card has no tones to get wrong`() {
        assertEquals(ProduceVerdict.CORRECT, ProduceCheck.check("jue de", "", "jue de"))
        assertEquals(ProduceVerdict.CORRECT, ProduceCheck.check("jue2de5", "", "jue de"))
    }

    @Test
    fun `empty input is called out rather than marked wrong`() {
        assertEquals(ProduceVerdict.EMPTY, ProduceCheck.check("   ", "银行", bank))
    }
}
