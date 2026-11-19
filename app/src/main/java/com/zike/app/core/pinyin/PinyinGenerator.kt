package com.zike.app.core.pinyin

import net.sourceforge.pinyin4j.PinyinHelper
import net.sourceforge.pinyin4j.format.HanyuPinyinCaseType
import net.sourceforge.pinyin4j.format.HanyuPinyinOutputFormat
import net.sourceforge.pinyin4j.format.HanyuPinyinToneType
import net.sourceforge.pinyin4j.format.HanyuPinyinVCharType

/**
 * Hanzi → pinyin for words the dictionary does not contain.
 *
 * Known limitation, and the reason [com.zike.app.core.dict] exists: pinyin4j
 * resolves characters one at a time, so polyphonic words come out wrong —
 * 银行 becomes `yin2 xing2` instead of `yin2 hang2`. That is acceptable for a
 * *fallback* only. Cards take their pinyin from CC-CEDICT whenever the word is
 * in it, and anything from here is marked `unverified`.
 */
object PinyinGenerator {

    data class Generated(
        val forms: PinyinForms,
        /** True when at least one character had several readings (多音字). */
        val ambiguous: Boolean,
        /** Characters pinyin4j could not read (digits, latin, punctuation). */
        val nonChinese: Int,
    )

    private val format = HanyuPinyinOutputFormat().apply {
        toneType = HanyuPinyinToneType.WITH_TONE_NUMBER
        vCharType = HanyuPinyinVCharType.WITH_U_UNICODE   // lǜ, not lv4
        caseType = HanyuPinyinCaseType.LOWERCASE
    }

    fun forms(hanzi: String): Generated {
        val syllables = mutableListOf<String>()
        var ambiguous = false
        var nonChinese = 0

        for (ch in hanzi) {
            val readings = try {
                PinyinHelper.toHanyuPinyinStringArray(ch, format)
            } catch (e: Exception) {
                null
            }

            if (readings.isNullOrEmpty()) {
                nonChinese++
                syllables += ch.toString()
            } else {
                if (readings.size > 1) ambiguous = true
                syllables += readings[0]
            }
        }

        val num = Pinyin.canon(syllables.joinToString(" "))
        return Generated(
            forms = PinyinForms(
                display = Pinyin.marksFromNumbers(num),
                plain = num.replace(Regex("[0-5]"), "").replace(" ", ""),
                num = num,
            ),
            ambiguous = ambiguous,
            nonChinese = nonChinese,
        )
    }
}
