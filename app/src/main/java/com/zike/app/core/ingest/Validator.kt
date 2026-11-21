package com.zike.app.core.ingest

import com.zike.app.core.dict.DictMatch
import com.zike.app.core.dict.DictMatcher
import com.zike.app.core.dict.Dictionary
import com.zike.app.core.dict.DictEntry
import com.zike.app.core.pinyin.Pinyin
import com.zike.app.core.pinyin.PinyinForms
import com.zike.app.core.pinyin.PinyinGenerator

/** Outcome ladder, ordered by severity — `worseOf` relies on the ordinal. */
enum class WordStatus { OK, FIXED, UNVERIFIED, NEEDS_REVIEW, REJECTED }

/**
 * The three statuses the `words` table can hold. Questions (needs review,
 * rejected) never become rows, so they map to null.
 */
fun WordStatus.dbValue(): String? = when (this) {
    WordStatus.OK -> "ok"
    WordStatus.FIXED -> "fixed"
    WordStatus.UNVERIFIED -> "unverified"
    WordStatus.NEEDS_REVIEW, WordStatus.REJECTED -> null
}

/** One short sentence per issue, shared by the fix shelf and its errors. */
fun Issue.humanName(): String = when (this) {
    Issue.TONE_DIFFERS -> "tones were corrected"
    Issue.PINYIN_MISMATCH -> "pinyin doesn't match the characters"
    Issue.UNKNOWN_WORD -> "not in the dictionary"
    Issue.GENERATED_PINYIN -> "reading was generated"
    Issue.MULTIPLE_READINGS -> "more than one reading"
    Issue.MISSING_GLOSS -> "no meaning"
    Issue.NO_HANZI -> "no hanzi"
}

enum class Issue {
    /** Typed pinyin matched the word tonelessly — tones were corrected. */
    TONE_DIFFERS,

    /** Typed pinyin does not belong to this hanzi at all. */
    PINYIN_MISMATCH,

    /** Hanzi is not in CC-CEDICT (slang, names, typos, multi-word phrases). */
    UNKNOWN_WORD,

    /** Pinyin produced by the generator, not by a person or the dictionary. */
    GENERATED_PINYIN,

    /** Word has several readings and none was supplied. */
    MULTIPLE_READINGS,

    /** No gloss available from notes or dictionary. */
    MISSING_GLOSS,

    /** Pinyin-only note: no hanzi, so only produce (meaning → pinyin) cards. */
    NO_HANZI,
}

data class ValidatedWord(
    val hanzi: String,
    val forms: PinyinForms,
    val gloss: String?,
    val status: WordStatus,
    val issues: List<Issue>,
    /** Dictionary row that was matched, if any. */
    val entry: DictEntry?,
    /** Other readings, for the review UI to offer. */
    val alternatives: List<String> = emptyList(),
    val candidate: RawCandidate? = null,
    /** Every source line this word came from — repeats are evidence. */
    val lines: List<Int> = emptyList(),
)

/**
 * Turns untrusted note rows into something safe to schedule.
 *
 * Order matters: existence first, pinyin second, gloss last. Learning a card
 * with the wrong reading is worse than learning one word fewer this week.
 */
class Validator(private val dictionary: Dictionary) {

    fun validate(candidate: RawCandidate): ValidatedWord {
        val hanzi = candidate.hanzi.trim()
        if (hanzi.isEmpty()) {
            return rejected(candidate, "empty word")
        }

        val entries = dictionary.lookup(hanzi)
        val typed = candidate.pinyinRaw?.let { Pinyin.canon(Pinyin.parseLoose(it).joinToString(" ")) }

        val word = when {
            typed.isNullOrEmpty() -> validateWithoutPinyin(candidate, hanzi, entries)
            else -> validateWithPinyin(candidate, hanzi, entries, typed)
        }
        return word.copy(lines = listOf(candidate.lineNumber))
    }

    /**
     * A spoken-class list like `juede - to think` has no characters to read or
     * write, but meaning → pinyin is still a real card. It is stored with an
     * empty hanzi and marked unverified; card creation only gives it a produce
     * card.
     */
    fun validatePinyinOnly(candidate: RawCandidate): ValidatedWord {
        val canonical = Pinyin.canon(candidate.pinyinRaw.orEmpty())
        return ValidatedWord(
            hanzi = "",
            forms = PinyinForms(
                display = canonical,
                plain = canonical.replace(" ", ""),
                num = canonical,
            ),
            gloss = candidate.glossRaw,
            status = WordStatus.UNVERIFIED,
            issues = listOfNotNull(
                Issue.NO_HANZI,
                Issue.MISSING_GLOSS.takeIf { candidate.glossRaw.isNullOrBlank() },
            ),
            entry = null,
            candidate = candidate,
        ).copy(lines = listOf(candidate.lineNumber))
    }

    private fun validateWithPinyin(
        candidate: RawCandidate,
        hanzi: String,
        entries: List<DictEntry>,
        typed: String,
    ): ValidatedWord {
        if (entries.isNotEmpty()) {
            val match = DictMatcher.match(hanzi, typed, entries)
            if (match != null) {
                val forms = dictionaryForms(hanzi, match.entry)
                val gloss = candidate.glossRaw ?: DictMatcher.primaryGloss(match.entry.glosses)
                return if (match.exact) {
                    ValidatedWord(
                        hanzi, forms, gloss, WordStatus.OK, emptyList(), match.entry, candidate = candidate,
                    )
                } else {
                    ValidatedWord(
                        hanzi, forms, gloss, WordStatus.FIXED, listOf(Issue.TONE_DIFFERS), match.entry,
                        candidate = candidate,
                    )
                }
            }

            // Word exists, but the typed reading is for something else (or a typo).
            val suggestion = entries.first()
            return ValidatedWord(
                hanzi = hanzi,
                forms = dictionaryForms(hanzi, suggestion),
                gloss = candidate.glossRaw ?: DictMatcher.primaryGloss(suggestion.glosses),
                status = WordStatus.NEEDS_REVIEW,
                issues = listOf(Issue.PINYIN_MISMATCH),
                entry = suggestion,
                alternatives = DictMatcher.readings(entries),
                candidate = candidate,
            )
        }

        // Hanzi unknown, but the teacher supplied a reading: keep it, mark it.
        return ValidatedWord(
            hanzi = hanzi,
            forms = formsOf(hanzi, typed),
            gloss = candidate.glossRaw,
            status = WordStatus.UNVERIFIED,
            issues = listOfNotNull(
                Issue.UNKNOWN_WORD,
                Issue.MISSING_GLOSS.takeIf { candidate.glossRaw.isNullOrBlank() },
            ),
            entry = null,
            candidate = candidate,
        )
    }

    private fun validateWithoutPinyin(
        candidate: RawCandidate,
        hanzi: String,
        entries: List<DictEntry>,
    ): ValidatedWord {
        val gloss = candidate.glossRaw

        if (entries.isEmpty()) {
            val generated = PinyinGenerator.forms(hanzi)
            return ValidatedWord(
                hanzi = hanzi,
                forms = generated.forms,
                gloss = gloss,
                status = WordStatus.UNVERIFIED,
                issues = listOfNotNull(
                    Issue.UNKNOWN_WORD,
                    Issue.GENERATED_PINYIN,
                    Issue.MISSING_GLOSS.takeIf { gloss.isNullOrBlank() },
                ),
                entry = null,
                candidate = candidate,
            )
        }

        if (entries.size > 1) {
            // 行 has xing2/hang2/hang4 — picking one silently would be a coin flip.
            val first = entries.first()
            return ValidatedWord(
                hanzi = hanzi,
                forms = dictionaryForms(hanzi, first),
                gloss = gloss ?: DictMatcher.primaryGloss(first.glosses),
                status = WordStatus.NEEDS_REVIEW,
                issues = listOf(Issue.MULTIPLE_READINGS),
                entry = first,
                alternatives = DictMatcher.readings(entries),
                candidate = candidate,
            )
        }

        val only = entries.single()
        return ValidatedWord(
            hanzi = hanzi,
            forms = dictionaryForms(hanzi, only),
            gloss = gloss ?: DictMatcher.primaryGloss(only.glosses),
            status = WordStatus.OK,
            issues = listOfNotNull(Issue.MISSING_GLOSS.takeIf { gloss.isNullOrBlank() && only.glosses.isBlank() }),
            entry = only,
            candidate = candidate,
        )
    }

    private fun rejected(candidate: RawCandidate, why: String): ValidatedWord =
        ValidatedWord(
            hanzi = candidate.hanzi,
            forms = PinyinForms("", "", ""),
            gloss = candidate.glossRaw,
            status = WordStatus.REJECTED,
            issues = emptyList(),
            entry = null,
            candidate = candidate,
        )

    /** Prefer the dictionary's reading; render marks consistently. */
    private fun dictionaryForms(hanzi: String, entry: DictEntry): PinyinForms =
        formsOf(hanzi, entry.pinyinNum)

    private fun formsOf(hanzi: String, num: String): PinyinForms {
        val canonical = Pinyin.canon(num)
        return PinyinForms(
            display = Pinyin.marksFromNumbers(canonical),
            plain = canonical.replace(Regex("[0-5]"), "").replace(" ", ""),
            num = canonical,
        )
    }
}
