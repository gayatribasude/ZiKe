package com.zike.app.core.dict

/** Lookup seam so validation can run against the asset, SQLite, or a test map. */
fun interface Dictionary {
    fun lookup(hanzi: String): List<DictEntry>
}

/** Test double backed by an in-memory index. */
class MemoryDictionary(entries: List<DictEntry>) : Dictionary {
    private val index: Map<String, List<DictEntry>> = Cedict.index(entries.asSequence())
    override fun lookup(hanzi: String): List<DictEntry> = index[hanzi].orEmpty()
}
