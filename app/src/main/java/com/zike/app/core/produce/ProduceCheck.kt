package com.zike.app.core.produce

import com.zike.app.core.pinyin.Pinyin

/**
 * What the learner's typed answer was worth.
 *
 * Syllables are the hard requirement; tones are reported separately because a
 * learner who types `xuesheng` has produced the right word, while one who types
 * `xué sheng1` has the right syllables and a wrong tone. Both are useful, and
 * conflating them makes the feedback lie.
 */
enum class ProduceVerdict {
    CORRECT,
    /** Syllables match, but at least one supplied tone differs. */
    TONES,
    WRONG,
    EMPTY,
}

/**
 * Compares typed pinyin (or hanzi, if the IME produced it) with the card.
 *
 * Accepted inputs for 学生 (`xue2 sheng5`):
 *   xuesheng · xue sheng · xuésheng · xue2sheng5 · xue2 sheng5 · 学生
 */
object ProduceCheck {

    fun check(raw: String, hanzi: String, pinyinNum: String): ProduceVerdict {
        val input = raw.trim()
        if (input.isEmpty()) return ProduceVerdict.EMPTY

        // Typing the characters is at least as strong an answer as pinyin.
        if (input.filterNot { it.isWhitespace() } == hanzi) return ProduceVerdict.CORRECT

        val typed = Pinyin.parseLoose(input).joinToString(" ")
        if (compact(Pinyin.toneless(typed)) != compact(Pinyin.toneless(pinyinNum))) {
            return ProduceVerdict.WRONG
        }

        return if (tonesMatch(input, typed, pinyinNum)) {
            ProduceVerdict.CORRECT
        } else {
            ProduceVerdict.TONES
        }
    }

    private fun compact(s: String): String =
        s.replace(Regex("[\\s'’]"), "")

    /**
     * Only supplied tones are checked: `xue2 sheng` passes against
     * `xue2 sheng5`, because omitting a neutral tone is not an error. A digit
     * that is present must be right.
     */
    private fun tonesMatch(raw: String, typedNum: String, expectedNum: String): Boolean {
        // Untoned input is a valid answer; there is nothing to compare. The
        // same applies when the card itself is pinyin-only and has no tones.
        if (raw.none { it.isDigit() || Pinyin.markedTone(it) != null }) return true
        if (expectedNum.none { it.isDigit() }) return true

        val typed = Pinyin.canon(typedNum).split(" ").filter { it.isNotEmpty() }
        val expected = Pinyin.canon(expectedNum).split(" ").filter { it.isNotEmpty() }

        if (typed.size == expected.size) {
            return typed.indices.all { i ->
                val typedTone = toneOf(typed[i]) ?: return@all true
                val expectedTone = toneOf(expected[i]) ?: 5
                typedTone == expectedTone
            }
        }

        // Partially marked, unspaced input (`xuésheng`) cannot be split into
        // syllables by its marks. Align the marks against the expected
        // syllables by position instead of rejecting a correct answer.
        return marksMatch(raw, expected)
    }

    private fun marksMatch(raw: String, expected: List<String>): Boolean {
        val tones = mutableListOf<Int?>()
        for (ch in raw.lowercase()) {
            when {
                ch.isWhitespace() || ch == '\'' || ch == '’' -> Unit
                ch in '1'..'5' -> if (tones.isNotEmpty()) tones[tones.lastIndex] = ch.digitToInt()
                else -> tones += Pinyin.markedTone(ch)
            }
        }

        val expectedPlain = expected.joinToString("") { it.filterNot(Char::isDigit) }
        if (tones.size != expectedPlain.length) return true // not verifiable

        var pos = 0
        for (syllable in expected) {
            val width = syllable.count { it !in '1'..'5' }
            val supplied = (pos until pos + width).firstNotNullOfOrNull { tones.getOrNull(it) }
            if (supplied != null && supplied != (toneOf(syllable) ?: 5)) return false
            pos += width
        }
        return true
    }

    private fun toneOf(syllable: String): Int? =
        syllable.lastOrNull()?.takeIf { it in '1'..'5' }?.digitToInt()
}
