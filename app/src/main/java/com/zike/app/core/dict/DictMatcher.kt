package com.zike.app.core.dict

import com.zike.app.core.pinyin.Pinyin

data class DictMatch(
    val entry: DictEntry,
    /** True when tone and syllables both matched. */
    val exact: Boolean,
)

/**
 * Two-tier dictionary match.
 *
 * Tier 1 — exact canonical pinyin, including erhua variants. Handles ordinary
 * words and legitimate alternate readings (行 xing2 / hang2 are separate rows).
 *
 * Tier 2 — toneless. Sources disagree about neutral tone in very common words:
 *   学生  CC-CEDICT `xue2 sheng5`  vs  pinyin4j `xue2 sheng1`
 * Requiring exact tone would flag half the vocabulary as suspect, which makes
 * the review queue useless. Tier 2 confirms the *word exists*; the open
 * question is only which tone to display.
 */
object DictMatcher {

    fun match(hanzi: String, pinyinNum: String, entries: List<DictEntry>): DictMatch? {
        if (entries.isEmpty()) return null

        val variants = Pinyin.variants(pinyinNum)
        entries.firstOrNull { it.pinyinNum in variants }
            ?.let { return DictMatch(it, exact = true) }

        val target = Pinyin.toneless(pinyinNum)
        val compact = target.replace(" ", "")
        entries.firstOrNull {
            val entryToneless = Pinyin.toneless(it.pinyinNum)
            // Compact comparison matters for pinyin typed without spaces:
            // "xuesheng" must still resolve to 学生 (xue2 sheng5).
            entryToneless == target || entryToneless.replace(" ", "") == compact
        }?.let { return DictMatch(it, exact = false) }

        return null
    }

    /**
     * Every distinct reading the dictionary knows for a hanzi — used when the
     * note gives a word but no pinyin. This is also the only safe source for
     * polyphones: the generator gets 银行 wrong (`yin2 xing2`), the dictionary
     * does not (`yin2 hang2`).
     */
    fun readings(entries: List<DictEntry>): List<String> =
        entries.map { it.pinyinNum }.distinct()

    /** CC-CEDICT glosses are "/"-separated senses. */
    fun glosses(raw: String): List<String> =
        raw.split('/').map { it.trim() }.filter { it.isNotEmpty() }

    /** First gloss with CL: classifiers removed, for card display. */
    fun primaryGloss(raw: String): String? =
        glosses(raw).firstOrNull { !it.startsWith("CL:") }
}
