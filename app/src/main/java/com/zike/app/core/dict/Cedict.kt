package com.zike.app.core.dict

import java.io.File
import java.io.InputStream

/** One CC-CEDICT record. Glosses keep their "/" separators; parsed on demand. */
data class DictEntry(
    val simp: String,
    val pinyinNum: String,
    val glosses: String,
)

/**
 * Reads the bundled dictionary asset.
 *
 * Format (built by tools/build-cedict-asset.mjs):
 *   simp \t pinyin_num \t glosses
 * Pinyin is already canonical (u: → ü), so no repair happens here.
 * Stored uncompressed because the asset merger gunzips `.gz` inputs.
 */
object Cedict {

    private const val ASSET = "cedict.tsv"

    fun openBundled(assets: android.content.res.AssetManager): InputStream =
        assets.open(ASSET)

    fun openFile(file: File): InputStream = file.inputStream()

    /** Streams entries without holding the whole file in memory at once. */
    fun parse(input: InputStream): Sequence<DictEntry> = sequence {
        input.bufferedReader(Charsets.UTF_8).useLines { lines ->
            for (line in lines) {
                if (line.isEmpty()) continue
                val first = line.indexOf('\t')
                if (first < 0) continue
                val second = line.indexOf('\t', first + 1)
                if (second < 0) continue
                yield(
                    DictEntry(
                        simp = line.substring(0, first),
                        pinyinNum = line.substring(first + 1, second),
                        glosses = line.substring(second + 1),
                    ),
                )
            }
        }
    }

    /** In-memory index for lookups; 多音字 produce several entries per hanzi. */
    fun index(entries: Sequence<DictEntry>): Map<String, List<DictEntry>> {
        val map = HashMap<String, MutableList<DictEntry>>(200_000)
        for (entry in entries) {
            map.getOrPut(entry.simp) { ArrayList(2) }.add(entry)
        }
        return map
    }
}
