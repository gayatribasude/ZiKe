package com.zike.app.core.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.zike.app.core.db.Db
import com.zike.app.core.db.ZiKeDb
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * Full snapshot backup/restore of the app database via streams (SAF-friendly).
 *
 * Export produces a consistent copy of `zike.db` (WAL checkpointed). Import
 * validates the file and replaces the local database; the caller must restart
 * the app before any further database access.
 */
class BackupManager(private val context: Context) {

    sealed class ImportResult {
        /** Database replaced on disk. Caller must restart the process. */
        data object Restored : ImportResult()

        data class Invalid(val reason: String) : ImportResult()
    }

    /** Writes a consistent database snapshot and returns the number of bytes. */
    fun export(out: OutputStream): Long {
        val db = Db.get(context)
        checkpoint(db)
        val file = context.getDatabasePath(ZiKeDb.DB_NAME)
        require(file.isFile) { "Database file not found at ${file.path}" }
        return file.inputStream().use { input -> input.copyTo(out) }
    }

    /**
     * Validates and restores [input] as the app database. On success the current
     * database handle is closed and the file is replaced; no repository may be
     * used afterwards until the process restarts.
     */
    fun restore(input: InputStream): ImportResult {
        val temp = File(context.cacheDir, RESTORE_TEMP)
        try {
            FileOutputStream(temp).use { output -> input.copyTo(output) }
            val validation = validate(temp)
            if (validation != null) {
                temp.delete()
                return ImportResult.Invalid(validation)
            }

            Db.close()
            replaceDatabase(temp)
            return ImportResult.Restored
        } catch (e: Exception) {
            temp.delete()
            return ImportResult.Invalid(e.message ?: "Could not read the backup file.")
        }
    }

    internal fun checkpoint(db: SQLiteDatabase) {
        db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { cursor ->
            cursor.moveToFirst()
        }
    }

    /** Returns a human-readable reason when [file] is not an acceptable backup. */
    internal fun validate(file: File): String? {
        if (!file.isFile || file.length() <= 0L) {
            return "The selected file is empty."
        }

        val db = try {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
        } catch (_: Exception) {
            return "The selected file is not a ZiKe backup database."
        }

        return db.use { opened ->
            try {
                if (!integrityOk(opened)) {
                    return@use "The backup file is damaged (integrity check failed)."
                }

                val version = userVersion(opened)
                if (version < 1) {
                    return@use "The backup file is not a ZiKe database."
                }
                if (version > ZiKeDb.VERSION) {
                    return@use "This backup was created by a newer version of ZiKe " +
                        "(version $version, this app supports up to ${ZiKeDb.VERSION}). " +
                        "Update the app before restoring."
                }

                if (!hasCoreTables(opened)) {
                    return@use "The backup file is not a ZiKe database."
                }

                null
            } catch (_: Exception) {
                "The selected file is not a ZiKe backup database."
            }
        }
    }

    private fun integrityOk(db: SQLiteDatabase): Boolean =
        db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
            cursor.moveToFirst() && cursor.getString(0) == "ok"
        }

    private fun userVersion(db: SQLiteDatabase): Int =
        db.rawQuery("PRAGMA user_version", null).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }

    private fun hasCoreTables(db: SQLiteDatabase): Boolean {
        val required = listOf("words", "cards", "sources", "reviews")
        val placeholders = required.joinToString(",") { "?" }
        val count = db.rawQuery(
            "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name IN ($placeholders)",
            required.toTypedArray(),
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
        return count == required.size
    }

    private fun replaceDatabase(from: File) {
        val target = context.getDatabasePath(ZiKeDb.DB_NAME)
        target.parentFile?.mkdirs()
        listOf(target, walOf(target), shmOf(target)).forEach { it.delete() }
        if (!from.renameTo(target)) {
            from.copyTo(target, overwrite = true)
            from.delete()
        }
    }

    private fun walOf(dbFile: File): File = File(dbFile.path + "-wal")
    private fun shmOf(dbFile: File): File = File(dbFile.path + "-shm")

    companion object {
        private const val RESTORE_TEMP = "restore-zike.db"
    }
}
