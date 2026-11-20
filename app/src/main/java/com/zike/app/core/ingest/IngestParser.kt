package com.zike.app.core.ingest

import com.zike.app.core.pinyin.Pinyin
import com.zike.app.core.pinyin.Syllables

/**
 * One row of a pasted lecture, before any validation.
 *
 * Everything here is untrusted: the teacher typed it, Notion mangled it, and
 * the pinyin may be wrong. Validation turns it into a card or an issue.
 */
data class RawCandidate(
    val hanzi: String,
    val pinyinRaw: String?,
    val glossRaw: String?,
    val lineNumber: Int,
    /** Which form it arrived in, for the review UI. */
    val shape: Shape = Shape.LINE,
) {
    enum class Shape { TABLE_ROW, TAB_ROW, LINE }
}

/**
 * Deterministic reading of pasted notes. No LLM.
 *
 * Real lecture exports look like this in practice, often in one paste:
 *
 *   | 词   | 拼音      | 意思        |
 *   |------|-----------|-------------|
 *   | 银行 | yínháng   | bank        |
 *
 *   生词：
 *   - 取钱 qǔ qián to withdraw money
 *
 * Markdown tables win first because they carry unambiguous columns. Free lines
 * are parsed conservatively: pinyin is only claimed when a token carries a tone
 * mark or a tone number. Otherwise the rest of the line is treated as gloss and
 * the dictionary supplies the reading — guessing "to" is a pinyin syllable
 * would silently corrupt half the notes.
 */
object IngestParser {

    private val HANZI = Regex("[\\u3400-\\u9fff]")
    private val HANZI_RUN = Regex("^[\\u3400-\\u9fff]+")
    private val SEPARATOR_CELL = Regex("^:?-{3,}:?$")
    private val BULLET = Regex("^\\s*(?:[-*•·]|\\d+[.)])\\s+")
    private val TONE_MARK = Regex("[āáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜê]")
    private val TONE_DIGIT = Regex("[0-5]")
    private val HEADER_CELLS = setOf(
        "词", "词语", "词汇", "生词", "中文", "汉字",
        "拼音", "读音", "意思", "含义", "解释", "翻译", "英文", "英语",
        "word", "words", "hanzi", "pinyin", "meaning", "gloss", "english",
    )

    private val NOISE_LINE = Regex("^[#>*=_`~\\s-]*$")

    fun candidates(text: String): List<RawCandidate> {
        val out = mutableListOf<RawCandidate>()

        text.replace("\r\n", "\n")
            .replace('\u00a0', ' ')
            .lineSequence()
            .forEachIndexed { index, rawLine ->
                val line = rawLine.trimEnd()
                if (line.isBlank()) return@forEachIndexed

                val table = isTableRow(line)
                if (!table && '\t' !in line) {
                    // A class note is often `juede - to think`: pinyin first,
                    // no hanzi. Keep it as a pinyin-only candidate instead of
                    // dropping the whole line.
                    val pinyinOnly = pinyinOnlyLine(line, index + 1)
                    if (pinyinOnly != null) {
                        out += pinyinOnly
                        return@forEachIndexed
                    }
                }

                val cells = when {
                    table -> tableCells(line)
                    '\t' in line -> line.split('\t').map { it.trim() }.filter { it.isNotEmpty() }
                    else -> lineRow(line)
                }

                if (cells.isEmpty()) return@forEachIndexed
                if (cells.all { SEPARATOR_CELL.matches(it) }) return@forEachIndexed
                if (cells.first().lowercase() in HEADER_CELLS) return@forEachIndexed

                val candidate = fromCells(cells, index + 1, table)
                if (candidate != null) out += candidate
            }

        return out
    }

    private fun isTableRow(line: String): Boolean {
        val t = line.trim()
        return t.startsWith("|") && t.count { it == '|' } >= 2
    }

    private fun tableCells(line: String): List<String> {
        var body = line.trim()
        if (body.startsWith("|")) body = body.substring(1)
        if (body.endsWith("|")) body = body.dropLast(1)
        return body.split('|').map { it.trim() }
    }

    /** Free line: `取钱 qǔ qián to withdraw money` → cells. */
    private fun lineRow(rawLine: String): List<String> {
        val line = rawLine.replace(BULLET, "").trim()
        if (line.isEmpty() || NOISE_LINE.matches(line)) return emptyList()

        val hanzi = HANZI_RUN.find(line)?.value ?: return emptyList()
        val rest = line.removePrefix(hanzi).trim()
        if (rest.isEmpty()) return listOf(hanzi)

        val tokens = rest.split(Regex("\\s+"))
        val pinyin = mutableListOf<String>()
        var i = 0
        while (i < tokens.size && pinyin.size < 8 && carriesTone(tokens[i])) {
            pinyin += tokens[i]
            i++
        }
        val gloss = tokens.drop(i).joinToString(" ").trim()

        // A heading like `补充：` is not vocabulary: hanzi plus punctuation only.
        if (pinyin.isEmpty() && gloss.none { it.isLetterOrDigit() }) return emptyList()

        return buildList {
            add(hanzi)
            if (pinyin.isNotEmpty()) add(pinyin.joinToString(" "))
            if (gloss.isNotEmpty()) add(gloss)
        }
    }

    /**
     * `1. juede - to think` → a pinyin-only candidate with no hanzi.
     * Rejects prose (`location + zai + verb + de`) by requiring the head to
     * decompose into Mandarin syllables, allowing one typo (`yinwein`).
     */
    private fun pinyinOnlyLine(rawLine: String, lineNumber: Int): RawCandidate? {
        val line = rawLine.replace(BULLET, "").trim()
        if (line.isEmpty() || HANZI.containsMatchIn(line)) return null

        val parts = line.split(Regex("\\s*[-–—]\\s+"), limit = 2)
        if (parts.size != 2) return null

        val gloss = parts[1].trim()
        if (gloss.isEmpty()) return null
        val head = pinyinHead(parts[0]) ?: return null

        return RawCandidate(
            hanzi = "",
            pinyinRaw = head,
            glossRaw = gloss,
            lineNumber = lineNumber,
            shape = RawCandidate.Shape.LINE,
        )
    }

    /** Returns canonical pinyin with syllable spaces, or null if this is not pinyin. */
    private fun pinyinHead(raw: String): String? {
        val cleaned = raw
            .replace(Regex("\\([^)]*\\)"), " ") // `yi xia (isha)` → `yi xia`
            .replace(Regex("[^A-Za-züÜ\\s'’]"), " ") // Hindi, punctuation, `+`
            .trim()
            .lowercase()

        val compact = cleaned.replace(Regex("[\\s'’]"), "")
        if (compact.length < 2 || compact.length > 40) return null

        val direct = Syllables.segment(compact)
        if (direct != null) return Pinyin.canon(direct.joinToString(" "))

        // `yinwein` is a valid run but greedy segmentation dead-ends; a single
        // deleted letter gives `yin|wei`.
        val fixed = oneTypoFix(compact)?.let(Syllables::segment)
        if (fixed != null) return Pinyin.canon(fixed.joinToString(" "))

        // Valid under DP but not greedly splittable: keep it rather than guess.
        return if (Syllables.isRun(compact)) Pinyin.canon(compact) else null
    }

    /**
     * `yinwein` → `yinwei`: drop one letter and keep the first deletion that
     * still reads as syllables. Deletions are tried from the end because a
     * stray trailing letter is the usual typo, while letters at the start
     * change the whole word.
     */
    private fun oneTypoFix(compact: String): String? {
        if (compact.length < 3) return null
        for (i in compact.indices.reversed()) {
            val candidate = compact.removeRange(i, i + 1)
            if (Syllables.segment(candidate) != null) return candidate
        }
        return null
    }

    private fun carriesTone(token: String): Boolean {
        val cleaned = token.trim().trim('(', ')', '（', '）', '[', ']', ',', '，')
        if (cleaned.isEmpty() || HANZI.containsMatchIn(cleaned)) return false
        return cleaned.any { it.isDigit() } || TONE_MARK.containsMatchIn(cleaned)
    }

    private fun fromCells(cells: List<String>, lineNumber: Int, table: Boolean): RawCandidate? {
        val hanziCell = cells.firstOrNull { HANZI.containsMatchIn(it) } ?: return null
        val hanzi = HANZI_RUN.find(hanziCell.trim())?.value ?: hanziCell.trim()
        if (hanzi.isEmpty()) return null

        val others = cells.filter { it != hanziCell }
        val pinyinCell = others
            .map { it to scorePinyin(it) }
            .filter { it.second > 0 }
            .maxWithOrNull(compareBy({ it.second }, { -it.first.split(Regex("\\s+")).size }))
            ?.first

        val gloss = others
            .filter { it != pinyinCell }
            .lastOrNull { it.isNotBlank() }

        return RawCandidate(
            hanzi = hanzi,
            pinyinRaw = pinyinCell?.trim()?.takeIf { it.isNotEmpty() },
            glossRaw = gloss?.trim()?.takeIf { it.isNotEmpty() },
            lineNumber = lineNumber,
            shape = if (table) RawCandidate.Shape.TABLE_ROW else RawCandidate.Shape.TAB_ROW,
        )
    }

    /**
     * 2 = carries an explicit tone, 1 = plausible all-latin cell, 0 = not pinyin.
     * Table columns make this reliable enough; the gloss is simply the cell that
     * is not chosen.
     */
    private fun scorePinyin(cell: String): Int {
        val t = cell.trim().trim('(', ')', '（', '）', '[', ']')
        if (t.isEmpty() || HANZI.containsMatchIn(t)) return 0
        val tokens = t.split(Regex("\\s+"))
        if (tokens.size > 8) return 0

        if (tokens.any { carriesTone(it) }) return 2

        // Toneless pinyin: every token must decompose into real syllables.
        // "xuesheng" → xue|sheng ✓, "student" → su|den|t ✗, "password" ✗.
        return if (tokens.all { Syllables.isRun(it.lowercase()) }) 1 else 0
    }

}
