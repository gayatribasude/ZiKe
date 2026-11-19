package com.zike.app.core.db

import android.database.sqlite.SQLiteDatabase
import com.zike.app.core.dict.Cedict
import com.zike.app.core.dict.DictEntry

/** CC-CEDICT facts, stored once. Facts never change per user, so replace is safe. */
class DictStore(private val db: SQLiteDatabase) {

    fun count(): Int =
        db.rawQuery("SELECT COUNT(*) FROM dict_cedict", null).use { c ->
            c.moveToFirst()
            c.getInt(0)
        }

    fun lookup(simp: String): List<DictEntry> =
        db.rawQuery(
            "SELECT simp, pinyin_num, glosses FROM dict_cedict WHERE simp = ?",
            arrayOf(simp),
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(DictEntry(c.getString(0), c.getString(1), c.getString(2)))
                }
            }
        }

    /**
     * Bulk load. One transaction and one prepared statement — 125k rows land in
     * a couple of seconds on device, instead of minutes of per-row commits.
     */
    fun replaceAll(entries: Sequence<DictEntry>): Int {
        var inserted = 0
        db.beginTransaction()
        try {
            db.delete("dict_cedict", null, null)
            val insert = db.compileStatement(
                "INSERT INTO dict_cedict (simp, pinyin_num, glosses) VALUES (?, ?, ?)",
            )
            for (entry in entries) {
                insert.clearBindings()
                insert.bindString(1, entry.simp)
                insert.bindString(2, entry.pinyinNum)
                insert.bindString(3, entry.glosses)
                insert.executeInsert()
                inserted++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return inserted
    }

    fun isEmpty(): Boolean = count() == 0

    /** Convenience used by the first-run loader. */
    fun importBundled(assets: android.content.res.AssetManager): Int {
        // Materialize inside the `use` block: the parser is lazy and the stream
        // (and its gzip decoder) must stay open while rows are read.
        val entries = Cedict.openBundled(assets).use { Cedict.parse(it).toList() }
        return replaceAll(entries.asSequence())
    }
}
