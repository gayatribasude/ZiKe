package com.zike.app.core.dict

import com.zike.app.core.pinyin.PinyinGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Runs against the real bundled asset (125k entries), not hand-written
 * fixtures — the web prototype's most valuable lesson was that toy fixtures
 * hide real-data surprises like CC-CEDICT's neutral tones.
 */
class DictTest {

    private val asset = File("src/main/assets/cedict.tsv")

    private val entries: List<DictEntry> by lazy {
        check(asset.exists()) { "missing asset: ${asset.absolutePath}" }
        Cedict.parse(Cedict.openFile(asset)).toList()
    }

    private val index: Map<String, List<DictEntry>> by lazy {
        Cedict.index(entries.asSequence())
    }

    @Test
    fun `bundled dictionary is complete`() {
        assertEquals(125_446, entries.size)
        assertTrue(asset.length() in 1_000_000..12_000_000)
    }

    @Test
    fun `looks up an exact word`() {
        val m = DictMatcher.match("银行", "yin2 hang2", index.getValue("银行"))
        assertNotNull(m)
        assertEquals("yin2 hang2", m!!.entry.pinyinNum)
        assertTrue(m.exact)
    }

    @Test
    fun `generated pinyin must not be trusted for polyphones`() {
        // pinyin4j: 银行 → yin2 xing2. The dictionary: yin2 hang2.
        assertEquals("yin2 xing2", PinyinGenerator.forms("银行").forms.num)
        assertNull(DictMatcher.match("银行", "yin2 xing2", index.getValue("银行")))
        assertTrue(DictMatcher.readings(index.getValue("银行")).contains("yin2 hang2"))
    }

    @Test
    fun `matches through a neutral-tone disagreement`() {
        // pinyin4j says sheng1, CC-CEDICT says sheng5 — the word is still real.
        val forms = PinyinGenerator.forms("学生")
        assertEquals("xue2 sheng1", forms.forms.num)
        val m = DictMatcher.match("学生", forms.forms.num, index.getValue("学生"))
        assertNotNull(m)
        assertEquals("xue2 sheng5", m!!.entry.pinyinNum)
        assertEquals(false, m.exact)
    }

    @Test
    fun `matches erhua through the r5 variant`() {
        val m = DictMatcher.match("哪儿", PinyinGenerator.forms("哪儿").forms.num, index.getValue("哪儿"))
        assertNotNull(m)
        assertEquals("na3 r5", m!!.entry.pinyinNum)
        assertTrue(m.exact)
    }

    @Test
    fun `rejects a homophone that is not a word`() {
        assertNull(index["在见"])
    }

    @Test
    fun `keeps every reading of a polyphone`() {
        val readings = index.getValue("行").map { it.pinyinNum }
        assertTrue(readings.contains("xing2"))
        assertTrue(readings.contains("hang2"))
    }

    @Test
    fun `parses glosses and hides classifiers`() {
        val bank = index.getValue("银行").first()
        assertEquals(listOf("bank", "CL:家[jia1],個|个[ge4]"), DictMatcher.glosses(bank.glosses))
        assertEquals("bank", DictMatcher.primaryGloss(bank.glosses))
    }

    @Test
    fun `asset has no malformed rows`() {
        assertTrue(entries.all { it.simp.isNotBlank() && it.pinyinNum.isNotBlank() })
        assertTrue(entries.none { it.pinyinNum.contains("u:") })
        assertTrue(entries.none { it.pinyinNum.contains("0") })
    }
}
