package com.zike.app.core.pinyin

/**
 * Three stored forms per word:
 *   display  xuéshēng      tone marks, for UI
 *   plain    xuesheng      no tones, for search / tolerance
 *   num      xue2 sheng1   canonical comparison key (all identity uses this)
 */
data class PinyinForms(
    val display: String,
    val plain: String,
    val num: String,
)

/**
 * Pinyin normalization rules, ported from the validated TypeScript version.
 *
 * Sources disagree about spelling, so everything is funnelled into [num]:
 *  - CC-CEDICT writes ü as `u:`        (nu:3  → nü3)
 *  - pinyin4j and pinyin-pro write the neutral tone as `0` sometimes (`de0`)
 *    while CC-CEDICT uses `5`         (de5)
 *  - apostrophes are syllable joins, never part of a syllable
 */
object Pinyin {

    private val VOWELS = setOf('a', 'o', 'e')

    fun normalizeSyllable(raw: String): String =
        raw.trim()
            .lowercase()
            .replace("u:", "ü")
            .replace("0", "5")
            .replace("'", "")
            .replace("’", "")

    /** Vowel + tone digit for every marked character. */
    private val MARKS: Map<Char, Pair<Char, Int>> = buildMap {
        fun add(base: Char, vararg marked: Char) {
            marked.forEachIndexed { i, ch -> put(ch, base to i + 1) }
        }
        add('a', 'ā', 'á', 'ǎ', 'à')
        add('e', 'ē', 'é', 'ě', 'è')
        add('i', 'ī', 'í', 'ǐ', 'ì')
        add('o', 'ō', 'ó', 'ǒ', 'ò')
        add('u', 'ū', 'ú', 'ǔ', 'ù')
        add('ü', 'ǖ', 'ǘ', 'ǚ', 'ǜ')
    }

    /**
     * `xuésheng` → `xue2 sheng5`? No — per syllable: `xué` → `xue2`.
     * The digit is appended at the end because the marked vowel is not always
     * final (`shēng` → `sheng1`, not `she1ng`).
     */
    fun numericSyllable(syllable: String): String {
        var tone = 0
        val plain = buildString {
            for (ch in syllable) {
                val marked = MARKS[ch]
                if (marked != null) {
                    tone = marked.second
                    append(marked.first)
                } else {
                    append(ch)
                }
            }
        }
        return if (tone == 0) plain else "$plain$tone"
    }

    /** Canonical space-joined form. */
    fun canon(input: String): String =
        input.replace("'", " ").replace("’", " ")
            .trim()
            .split(Regex("\\s+"))
            .map(::normalizeSyllable)
            .filter { it.isNotEmpty() }
            .joinToString(" ")

    /** Toneless canonical form: `xue2 sheng5` → `xue sheng`. */
    fun toneless(num: String): String = canon(num).replace(Regex("[0-5]"), "")

    fun sameSyllables(a: String, b: String): Boolean = toneless(a) == toneless(b)

    /**
     * Erhua mismatch: generators produce 哪儿 → `na3 er2`, CC-CEDICT stores
     * `na3 r5`. Exact matches always win, so 女儿 (`nü3 er2`) is unaffected.
     */
    fun variants(num: String): List<String> {
        val parts = canon(num).split(" ").filter { it.isNotEmpty() }
        if (parts.isEmpty()) return emptyList()

        val out = linkedSetOf(canon(num))
        val head = parts.dropLast(1)
        when (parts.last()) {
            "er2", "er5" -> out += (head + "r5").joinToString(" ")
            "r5" -> out += (head + "er2").joinToString(" ")
        }
        return out.toList()
    }

    /** Best-effort parse of pinyin as a human typed it: `ni3hao3`, `nǐhǎo`. */
    fun parseLoose(input: String): List<String> {
        val prepared = input.trim().lowercase()
            .replace(Regex("([0-5])(?!\\s|$)"), "$1 ")
        return prepared.split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .flatMap(::parseToken)
    }

    private fun parseToken(token: String): List<String> {
        val normalized = normalizeSyllable(token)
        if (normalized.isEmpty()) return emptyList()

        // Tone-marked and unspaced: 银行 yínháng → yin2 hang2.
        if (normalized.any { it in MARKS }) {
            val segments = Syllables.segment(normalized) ?: return listOf(numericSyllable(normalized))
            return segments.map { numericSyllable(it) }
        }
        return listOf(normalized)
    }

    /**
     * Levenshtein distance over syllables — used to recognize probable tone
     * typos rather than flagging them as unknown words.
     */
    fun syllableDistance(a: String, b: String): Int {
        val left = canon(a).split(" ").filter { it.isNotEmpty() }
        val right = canon(b).split(" ").filter { it.isNotEmpty() }

        val dp = Array(left.size + 1) { IntArray(right.size + 1) }
        for (i in 0..left.size) dp[i][0] = i
        for (j in 0..right.size) dp[0][j] = j

        for (i in 1..left.size) {
            for (j in 1..right.size) {
                val cost = if (left[i - 1] == right[j - 1]) 0 else 1
                dp[i][j] = minOf(
                    dp[i - 1][j] + 1,
                    dp[i][j - 1] + 1,
                    dp[i - 1][j - 1] + cost,
                )
            }
        }
        return dp[left.size][right.size]
    }

    private fun startsWithVowel(syllable: String): Boolean {
        val base = syllable
            .replace("ā", "a").replace("á", "a").replace("ǎ", "a").replace("à", "a")
            .replace("ē", "e").replace("é", "e").replace("ě", "e").replace("è", "e")
            .replace("ō", "o").replace("ó", "o").replace("ǒ", "o").replace("ò", "o")
        return base.isNotEmpty() && base[0] in VOWELS
    }

    /** `nǚ` + `ér` → `nǚ'ér`; `xī` + `ān` → `xī'ān`. */
    fun joinDisplay(syllables: List<String>): String = buildString {
        syllables.forEachIndexed { i, syllable ->
            if (i > 0 && startsWithVowel(syllable)) append('\'')
            append(syllable)
        }
    }

    /** Tone carried by a marked vowel (1–4), or null for an unmarked character. */
    fun markedTone(ch: Char): Int? = MARKS[ch]?.second

    /** `xue2 sheng1` → `xuésheng` (best effort, per syllable). */
    fun marksFromNumbers(num: String): String =
        canon(num).split(" ").filter { it.isNotEmpty() }
            .map(::syllableToMarks)
            .let(::joinDisplay)

    private fun syllableToMarks(syllable: String): String {
        val m = Regex("^([a-zü]+)([0-5])$").find(syllable) ?: return syllable
        val (letters, tone) = m.destructured
        if (tone == "0" || tone == "5") return letters

        val marked = when {
            // a/e take the mark; in "ou" the o does; else the last vowel
            'a' in letters -> letters.replaceFirst("a", mark('a', tone))
            'e' in letters -> letters.replaceFirst("e", mark('e', tone))
            "ou" in letters -> letters.replaceFirst("o", mark('o', tone))
            else -> {
                val idx = letters.indexOfLast { it in "aeiouü" }
                if (idx < 0) letters
                else letters.substring(0, idx) + mark(letters[idx], tone) +
                    letters.substring(idx + 1)
            }
        }
        return marked
    }

    private fun mark(vowel: Char, tone: String): String = when (vowel) {
        'a' -> when (tone) { "1" -> "ā"; "2" -> "á"; "3" -> "ǎ"; else -> "à" }
        'e' -> when (tone) { "1" -> "ē"; "2" -> "é"; "3" -> "ě"; else -> "è" }
        'i' -> when (tone) { "1" -> "ī"; "2" -> "í"; "3" -> "ǐ"; else -> "ì" }
        'o' -> when (tone) { "1" -> "ō"; "2" -> "ó"; "3" -> "ǒ"; else -> "ò" }
        'u' -> when (tone) { "1" -> "ū"; "2" -> "ú"; "3" -> "ǔ"; else -> "ù" }
        'ü' -> when (tone) { "1" -> "ǖ"; "2" -> "ǘ"; "3" -> "ǚ"; else -> "ǜ" }
        else -> vowel.toString()
    }
}
