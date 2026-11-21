package com.zike.app.core.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ZiKeDbTest {

    private val ctx = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `a fresh database has every migration applied`() {
        val helper = ZiKeDb(ctx, name = null)
        val db = helper.writableDatabase

        assertEquals(ZiKeDb.VERSION, db.version)
        assertTrue(tableExists(db, "words"))
        assertTrue(tableExists(db, "pending_rows"))
        helper.close()
    }

    /**
     * The phone in the drawer has version 1. Adding the fix shelf must upgrade
     * it in place — losing imported vocabulary to add a feature would be a
     * worse bug than the one being fixed.
     */
    @Test
    fun `upgrading from version 1 adds the shelf and keeps the words`() {
        val name = "zike-upgrade-test.db"
        ctx.deleteDatabase(name)

        val path = ctx.getDatabasePath(name)
        path.parentFile?.mkdirs()

        val v1 = SQLiteDatabase.openOrCreateDatabase(path, null)
        v1.execSQL(
            "CREATE TABLE sources (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL, " +
                "external_key TEXT NOT NULL, title TEXT, markdown TEXT NOT NULL, " +
                "hash TEXT NOT NULL, fetched_at TEXT NOT NULL, " +
                "UNIQUE(kind, external_key, hash))",
        )
        v1.execSQL(
            "CREATE TABLE lessons (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, source_id INTEGER NOT NULL, " +
                "title TEXT, created_at TEXT NOT NULL DEFAULT (datetime('now')))",
        )
        v1.execSQL(
            "CREATE TABLE words (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, hanzi TEXT NOT NULL, " +
                "pinyin TEXT NOT NULL, pinyin_plain TEXT NOT NULL, " +
                "pinyin_num TEXT NOT NULL, gloss TEXT, status TEXT NOT NULL DEFAULT 'ok', " +
                "UNIQUE(hanzi, pinyin_num))",
        )
        v1.execSQL(
            "INSERT INTO words (hanzi, pinyin, pinyin_plain, pinyin_num, gloss) " +
                "VALUES ('银行', 'yínháng', 'yinhang', 'yin2 hang2', 'bank')",
        )
        v1.version = 1
        v1.close()

        val helper = ZiKeDb(ctx, name)
        val upgraded = helper.writableDatabase

        assertEquals(2, upgraded.version)
        assertTrue(tableExists(upgraded, "pending_rows"))
        val words = upgraded.rawQuery("SELECT COUNT(*) FROM words", null).use { c ->
            c.moveToFirst(); c.getInt(0)
        }
        assertEquals(1, words)

        helper.close()
        ctx.deleteDatabase(name)
    }

    private fun tableExists(db: SQLiteDatabase, table: String): Boolean =
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name = ?",
            arrayOf(table),
        ).use { it.moveToFirst() }
}
