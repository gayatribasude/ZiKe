package com.zike.app.core.pinyin

/**
 * The set of legal Mandarin syllables, used for two jobs that both need the
 * same knowledge:
 *
 *  - deciding whether a toneless latin token is pinyin at all
 *    (`xuesheng` yes, `student` no)
 *  - splitting unspaced marked pinyin into syllables (`yínháng` → yín + háng)
 */
object Syllables {

    val SET: Set<String> = run {
        val initials = listOf(
            "", "zh", "ch", "sh", "b", "p", "m", "f", "d", "t", "n", "l",
            "g", "k", "h", "j", "q", "x", "r", "z", "c", "s", "y", "w",
        )
        val finals = listOf(
            "a", "o", "e", "ai", "ei", "ao", "ou", "an", "en", "ang", "eng", "er",
            "i", "ia", "ie", "iao", "iu", "ian", "in", "iang", "ing", "iong",
            "u", "ua", "uo", "uai", "ui", "uan", "un", "uang", "ong",
            "ü", "üe", "üan", "ün", "v", "ve", "van", "vn",
            // Orthographic forms: xue/jue/que/yue write üe as ue.
            "ue", "ê",
        )
        initials.flatMap { initial -> finals.map { initial + it } }.toSet()
    }

    /** True when [word] decomposes end-to-end into syllables. */
    fun isRun(word: String): Boolean {
        if (word.isEmpty()) return false
        val n = word.length
        val ok = BooleanArray(n + 1)
        ok[0] = true
        for (start in 0 until n) {
            if (!ok[start]) continue
            for (len in 1..minOf(6, n - start)) {
                if (word.substring(start, start + len) in SET) ok[start + len] = true
            }
        }
        return ok[n]
    }

    /**
     * Segmentation of marked or plain pinyin.
     *
     * When tone marks are present they anchor the syllables: standard pinyin
     * puts exactly one mark per syllable, so the split is the one where every
     * segment contains exactly one marked vowel. That is why `xuéshēng` is
     * `xue2|sheng1` and not the greedy `xu|e2|sheng1`.
     */
    fun segment(word: String): List<String>? {
        val stripped = StringBuilder()
        val tones = mutableListOf<Pair<Int, Int>>() // position in stripped → tone

        for (ch in word) {
            val marked = markedVowel(ch)
            if (marked != null) {
                tones += stripped.length to marked.second
                stripped.append(marked.first)
            } else {
                stripped.append(ch)
            }
        }

        val plain = stripped.toString()
        if (plain.isEmpty()) return null

        if (tones.isEmpty()) return greedy(plain)

        val toneAt = tones.associate { it.first to it.second }
        val n = plain.length
        val parts = tones.size

        // dp[i][k]: prefix of length i splits into k syllables, one mark each.
        val dp = Array(n + 1) { BooleanArray(parts + 1) }
        dp[0][0] = true
        for (i in 0..n) {
            for (k in 0 until parts) {
                if (!dp[i][k]) continue
                for (len in 1..minOf(6, n - i)) {
                    val j = i + len
                    if (plain.substring(i, j) !in SET) continue
                    val marks = (i until j).count { it in toneAt }
                    if (marks == 1) dp[j][k + 1] = true
                }
            }
        }
        if (!dp[n][parts]) return null

        val out = ArrayDeque<String>()
        var pos = n
        var remaining = parts
        while (remaining > 0) {
            var found = -1
            for (len in 1..minOf(6, pos)) {
                val start = pos - len
                if (!dp[start][remaining - 1]) continue
                if (plain.substring(start, pos) !in SET) continue
                val marks = (start until pos).count { it in toneAt }
                if (marks == 1) {
                    found = start
                    break
                }
            }
            if (found < 0) return null
            val tone = toneAt.entries.first { it.key in found until pos }.value
            out.addFirst(plain.substring(found, pos) + tone)
            pos = found
            remaining--
        }
        return out.toList()
    }

    private fun greedy(plain: String): List<String>? {
        val out = mutableListOf<String>()
        var i = 0
        while (i < plain.length) {
            var len = minOf(6, plain.length - i)
            var matched = 0
            while (len >= 1) {
                if (plain.substring(i, i + len) in SET) {
                    matched = len
                    break
                }
                len--
            }
            if (matched == 0) return null
            out += plain.substring(i, i + matched)
            i += matched
        }
        return out
    }

    private fun markedVowel(ch: Char): Pair<Char, Int>? = when (ch) {
        'ā' -> 'a' to 1; 'á' -> 'a' to 2; 'ǎ' -> 'a' to 3; 'à' -> 'a' to 4
        'ē' -> 'e' to 1; 'é' -> 'e' to 2; 'ě' -> 'e' to 3; 'è' -> 'e' to 4
        'ī' -> 'i' to 1; 'í' -> 'i' to 2; 'ǐ' -> 'i' to 3; 'ì' -> 'i' to 4
        'ō' -> 'o' to 1; 'ó' -> 'o' to 2; 'ǒ' -> 'o' to 3; 'ò' -> 'o' to 4
        'ū' -> 'u' to 1; 'ú' -> 'u' to 2; 'ǔ' -> 'u' to 3; 'ù' -> 'u' to 4
        'ǖ' -> 'ü' to 1; 'ǘ' -> 'ü' to 2; 'ǚ' -> 'ü' to 3; 'ǜ' -> 'ü' to 4
        else -> null
    }
}
