package com.zike.app.core.ingest

import com.zike.app.core.dict.Dictionary
import java.security.MessageDigest

/** Limits are errors, never silent truncation. Old notes must not vanish quietly. */
enum class IngestCode {
    /** The paste itself is too big for one job. */
    TOO_LARGE,

    /** The paste contains more rows than a single import should schedule. */
    TOO_MANY_ITEMS,

    /** More new words than a human can absorb; almost always the wrong file. */
    IMPORT_SHOCK,
}

class IngestException(
    val code: IngestCode,
    message: String,
) : Exception(message)

data class Limits(
    val maxPasteChars: Int = 40_000,
    val maxItems: Int = 500,
    val maxNewWords: Int = 300,
    /** Deliberate backfill: raise the caps, keep the hard ceiling. */
    val bulk: Boolean = false,
) {
    val effectiveMaxItems: Int get() = if (bulk) 5_000 else maxItems
    val effectiveMaxNewWords: Int get() = if (bulk) 5_000 else maxNewWords
}

/** Deduplicated, validated result of one paste. */
data class IngestPreview(
    val totalCandidates: Int,
    val items: List<ValidatedWord>,
    val duplicatesMerged: Int,
    val rejected: Int,
    val limits: Limits,
) {
    fun count(status: WordStatus): Int = items.count { it.status == status }
    val newWordCount: Int get() = items.count { it.entry == null }
    val schedulable: List<ValidatedWord>
        get() = items.filter { it.status == WordStatus.OK || it.status == WordStatus.FIXED }
}

/**
 * Text in, safe candidates out. Preview does no writes, so the UI can show
 * exactly what would happen before anything is scheduled.
 */
class Pipeline(
    private val dictionary: Dictionary,
    private val limits: Limits = Limits(),
) {
    private val validator = Validator(dictionary)

    fun preview(text: String): IngestPreview {
        if (text.length > limits.maxPasteChars) {
            throw IngestException(
                IngestCode.TOO_LARGE,
                "Paste is ${text.length} characters; the limit is ${limits.maxPasteChars}. " +
                    "Split the lecture, or retry with bulk=1 if this is a deliberate backfill.",
            )
        }

        val raw = IngestParser.candidates(text)
        if (raw.size > limits.effectiveMaxItems) {
            throw IngestException(
                IngestCode.TOO_MANY_ITEMS,
                "Paste produced ${raw.size} word rows; the limit is ${limits.effectiveMaxItems}. " +
                    "That usually means the whole chapter was pasted — ingest it in lecture-sized pieces.",
            )
        }

        val validated = raw.map { candidate ->
            if (candidate.hanzi.isEmpty()) {
                validator.validatePinyinOnly(candidate)
            } else {
                validator.validate(candidate)
            }
        }
        val merged = merge(validated)

        val newWords = merged.count { it.entry == null && it.status != WordStatus.REJECTED }
        if (newWords > limits.effectiveMaxNewWords) {
            throw IngestException(
                IngestCode.IMPORT_SHOCK,
                "$newWords new words in one paste; the limit is ${limits.effectiveMaxNewWords}. " +
                    "Anything above this is almost certainly a wrong file rather than a lecture.",
            )
        }

        return IngestPreview(
            totalCandidates = raw.size,
            items = merged,
            duplicatesMerged = validated.size - merged.size,
            rejected = validated.count { it.status == WordStatus.REJECTED },
            limits = limits,
        )
    }

    /**
     * Identity is (hanzi, pinyin_num): 行 xing2 and 行 hang2 are different words,
     * and repeats inside one paste are evidence, not noise — they collapse into
     * one candidate with a count, never two cards.
     */
    private fun merge(words: List<ValidatedWord>): List<ValidatedWord> {
        val out = LinkedHashMap<String, ValidatedWord>()

        for (word in words) {
            val key = "${word.hanzi}\u0000${word.forms.num}"
            val existing = out[key]
            if (existing == null) {
                out[key] = word
                continue
            }

            out[key] = existing.copy(
                // Keep the first gloss; a later blank row must not erase it.
                gloss = existing.gloss ?: word.gloss,
                issues = (existing.issues + word.issues).distinct(),
                alternatives = (existing.alternatives + word.alternatives).distinct(),
                lines = (existing.lines + word.lines).distinct().sorted(),
                // Worst status wins: one bad row is enough to ask the human.
                status = worseOf(existing.status, word.status),
                candidate = existing.candidate?.copy(
                    pinyinRaw = existing.candidate.pinyinRaw ?: word.candidate?.pinyinRaw,
                ),
            )
        }
        return out.values.toList()
    }

    private fun worseOf(a: WordStatus, b: WordStatus): WordStatus =
        if (a.ordinal >= b.ordinal) a else b
}

/** Stable content hash used to recognise the same paste twice. */
fun contentHash(text: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
    return digest.joinToString("") { "%02x".format(it) }
}
