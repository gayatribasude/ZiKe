package com.zike.app.core.backup

import android.app.Application
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zike.app.core.db.Db
import com.zike.app.core.db.ZiKeDb
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BackupManagerTest {

    private lateinit var app: Application
    private lateinit var manager: BackupManager

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        Db.close()
        app.deleteDatabase(ZiKeDb.DB_NAME)
        manager = BackupManager(app)
    }

    @After
    fun tearDown() {
        Db.close()
        app.deleteDatabase(ZiKeDb.DB_NAME)
    }

    @Test
    fun `export writes a readable snapshot of the current database`() {
        val db = Db.get(app)
        insertWord(db, "学生", "xue2 sheng5")

        val bytes = ByteArrayOutputStream().use { out ->
            manager.export(out)
            out.toByteArray()
        }

        assertTrue(bytes.isNotEmpty())
        val temp = tempCopy(bytes)
        try {
            assertNull(manager.validate(temp))
            SQLiteDatabase.openDatabase(temp.path, null, SQLiteDatabase.OPEN_READONLY).use { copy ->
                assertEquals(1, count(copy, "words"))
                assertEquals("学生", firstHanzi(copy))
            }
        } finally {
            temp.delete()
        }
    }

    @Test
    fun `restore replaces the live database with the backup contents`() {
        val db = Db.get(app)
        insertWord(db, "学生", "xue2 sheng5")
        val backup = exportBytes()

        // Change local state after the backup was taken.
        insertWord(Db.get(app), "银行", "yin2 hang2")
        assertEquals(2, count(Db.get(app), "words"))

        val result = manager.restore(ByteArrayInputStream(backup))

        assertTrue(result is BackupManager.ImportResult.Restored)
        // The singleton was closed; reopening must show the restored snapshot.
        val reopened = Db.get(app)
        assertEquals(1, count(reopened, "words"))
        assertEquals("学生", firstHanzi(reopened))
    }

    @Test
    fun `restore rejects an empty file`() {
        val result = manager.restore(ByteArrayInputStream(ByteArray(0)))

        assertInvalid(result, "empty")
    }

    @Test
    fun `restore rejects a non-sqlite file`() {
        val result = manager.restore(ByteArrayInputStream("this is not a database".toByteArray()))

        assertInvalid(result, "not a ZiKe backup")
    }

    @Test
    fun `restore rejects a database with a newer schema version`() {
        val file = createDbFile("newer.db") { db ->
            db.version = ZiKeDb.VERSION + 1
            db.execSQL("CREATE TABLE words(id INTEGER PRIMARY KEY)")
            db.execSQL("CREATE TABLE cards(id INTEGER PRIMARY KEY)")
            db.execSQL("CREATE TABLE sources(id INTEGER PRIMARY KEY)")
            db.execSQL("CREATE TABLE reviews(id INTEGER PRIMARY KEY)")
        }
        try {
            val result = manager.restore(file.inputStream())
            assertTrue(result is BackupManager.ImportResult.Invalid)
            val reason = (result as BackupManager.ImportResult.Invalid).reason
            assertTrue(reason, reason.contains("newer version"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun `restore rejects a sqlite file that is not a ZiKe database`() {
        val file = createDbFile("other.db") { db ->
            db.version = 1
            db.execSQL("CREATE TABLE notes(id INTEGER PRIMARY KEY, body TEXT)")
        }
        try {
            val result = manager.restore(file.inputStream())
            assertInvalid(result, "not a ZiKe database")
        } finally {
            file.delete()
        }
    }

    @Test
    fun `an older backup is accepted for restore and can be migrated on open`() {
        val file = createDbFile("v1.db") { db ->
            // A minimal version-1-shaped database: core tables + version 1.
            db.execSQL("CREATE TABLE sources(id INTEGER PRIMARY KEY, hash TEXT)")
            db.execSQL("CREATE TABLE words(id INTEGER PRIMARY KEY, hanzi TEXT, pinyin_num TEXT)")
            db.execSQL("CREATE TABLE cards(id INTEGER PRIMARY KEY, word_id INTEGER, skill TEXT)")
            db.execSQL("CREATE TABLE reviews(id INTEGER PRIMARY KEY)")
            db.execSQL("INSERT INTO words(hanzi, pinyin_num) VALUES ('学生','xue2 sheng5')")
            db.version = 1
        }
        try {
            assertNull(manager.validate(file))
            val result = manager.restore(file.inputStream())
            assertTrue(result is BackupManager.ImportResult.Restored)

            val reopened = Db.get(app)
            assertEquals(ZiKeDb.VERSION, reopened.version)
            assertEquals(1, count(reopened, "words"))
            // Migration to v2 adds the pending_rows shelf.
            assertTrue(tableExists(reopened, "pending_rows"))
        } finally {
            file.delete()
        }
    }

    private fun exportBytes(): ByteArray = ByteArrayOutputStream().use { out ->
        manager.export(out)
        out.toByteArray()
    }

    private fun tempCopy(bytes: ByteArray): File {
        val file = File(app.cacheDir, "backup-copy.db")
        file.outputStream().use { it.write(bytes) }
        return file
    }

    private fun createDbFile(name: String, build: (SQLiteDatabase) -> Unit): File {
        val file = File(app.cacheDir, name)
        file.delete()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { build(it) }
        return file
    }

    private fun insertWord(db: SQLiteDatabase, hanzi: String, pinyinNum: String) {
        val plain = pinyinNum.filter { it.isLetter() }
        val values = ContentValues().apply {
            put("hanzi", hanzi)
            put("pinyin", pinyinNum)
            put("pinyin_plain", plain)
            put("pinyin_num", pinyinNum)
            put("status", "ok")
        }
        val id = db.insert("words", null, values)
        assertTrue("insert failed for $hanzi", id > 0)
    }

    private fun count(db: SQLiteDatabase, table: String): Int =
        db.rawQuery("SELECT COUNT(*) FROM $table", null).use { c ->
            c.moveToFirst()
            c.getInt(0)
        }

    private fun firstHanzi(db: SQLiteDatabase): String =
        db.rawQuery("SELECT hanzi FROM words LIMIT 1", null).use { c ->
            c.moveToFirst()
            c.getString(0)
        }

    private fun tableExists(db: SQLiteDatabase, name: String): Boolean =
        db.rawQuery(
            "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
            arrayOf(name),
        ).use { it.moveToFirst() }

    private fun assertInvalid(result: BackupManager.ImportResult, contains: String) {
        assertTrue(result is BackupManager.ImportResult.Invalid)
        val reason = (result as BackupManager.ImportResult.Invalid).reason
        assertTrue(reason, reason.contains(contains, ignoreCase = true))
    }
}
