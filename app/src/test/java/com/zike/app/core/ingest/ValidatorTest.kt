package com.zike.app.core.ingest

import com.zike.app.core.dict.Cedict
import com.zike.app.core.dict.MemoryDictionary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ValidatorTest {

    private val dictionary: MemoryDictionary by lazy {
        val file = File("src/main/assets/cedict.tsv")
        val entries = Cedict.openFile(file).use { Cedict.parse(it).toList() }
        MemoryDictionary(entries)
    }

    private val validator = Validator(dictionary)

    private fun validate(hanzi: String, pinyin: String? = null, gloss: String? = null) =
        validator.validate(RawCandidate(hanzi, pinyin, gloss, lineNumber = 1))

    @Test
    fun `accepts a correct reading`() {
        val w = validate("银行", "yínháng", "bank")
        assertEquals(WordStatus.OK, w.status)
        assertEquals("yin2 hang2", w.forms.num)
        assertTrue(w.issues.isEmpty())
    }

    @Test
    fun `repairs pinyin typed without tones or spaces`() {
        val w = validate("学生", "xuesheng", "student")
        assertEquals(WordStatus.FIXED, w.status)
        assertEquals("xue2 sheng5", w.forms.num)
        assertEquals(listOf(Issue.TONE_DIFFERS), w.issues)
    }

    @Test
    fun `adopts the dictionary neutral tone instead of fighting it`() {
        // Typed xuéshēng, CC-CEDICT stores sheng5. Both are "right"; the card
        // must use one, and dictionary truth wins.
        val w = validate("学生", "xuéshēng", "student")
        assertEquals(WordStatus.FIXED, w.status)
        assertEquals("xue2 sheng5", w.forms.num)
    }

    @Test
    fun `flags a homophone that is not a word`() {
        val w = validate("在见", "zàijiàn", "goodbye")
        assertEquals(WordStatus.UNVERIFIED, w.status)
        assertTrue(Issue.UNKNOWN_WORD in w.issues)
        assertEquals("zai4 jian4", w.forms.num) // keeps what the teacher typed
    }

    @Test
    fun `flags a reading that belongs to another word`() {
        val w = validate("学生", "lao3 shi1", "teacher")
        assertEquals(WordStatus.NEEDS_REVIEW, w.status)
        assertTrue(Issue.PINYIN_MISMATCH in w.issues)
        assertTrue(w.alternatives.contains("xue2 sheng5"))
    }

    @Test
    fun `fills pinyin from the dictionary when the note omits it`() {
        val w = validate("密码", null, "password")
        assertEquals(WordStatus.OK, w.status)
        assertEquals("mi4 ma3", w.forms.num)
    }

    @Test
    fun `asks instead of guessing when a word has several readings`() {
        val w = validate("行", null, null)
        assertEquals(WordStatus.NEEDS_REVIEW, w.status)
        assertTrue(Issue.MULTIPLE_READINGS in w.issues)
        assertTrue(w.alternatives.contains("xing2"))
        assertTrue(w.alternatives.contains("hang2"))
    }

    @Test
    fun `marks unknown words with generated pinyin`() {
        val w = validate("打工魂", null, "workaholic spirit")
        assertEquals(WordStatus.UNVERIFIED, w.status)
        assertTrue(Issue.UNKNOWN_WORD in w.issues)
        assertTrue(Issue.GENERATED_PINYIN in w.issues)
        assertTrue(w.forms.num.isNotBlank())
    }

    @Test
    fun `falls back to the dictionary gloss`() {
        val w = validate("密码", null, null)
        assertEquals("cipher; secret code", w.gloss)
    }

    @Test
    fun `keeps the teacher gloss over the dictionary one`() {
        val w = validate("银行", "yínháng", "the bank downtown")
        assertEquals("the bank downtown", w.gloss)
    }

    @Test
    fun `rejects an empty row`() {
        assertEquals(WordStatus.REJECTED, validate("", null, null).status)
    }
}
