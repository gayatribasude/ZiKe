package com.zike.app.core.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Owns the schema. The DDL lives in `assets/schema/001_init.sql` so the same
 * file can be inspected, diffed and reused by tests — it is the source of
 * truth, not a Kotlin string that drifts from it.
 */
class ZiKeDb(
    context: Context,
    name: String? = DB_NAME,
) : SQLiteOpenHelper(context.applicationContext, name, null, VERSION) {

    companion object {
        const val DB_NAME = "zike.db"
        const val VERSION = 1
        const val SCHEMA_ASSET = "schema/001_init.sql"
    }

    private val appContext = context.applicationContext

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        val script = appContext.assets.open(SCHEMA_ASSET)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }

        for (statement in splitStatements(script)) {
            db.execSQL(statement)
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // No released schema yet; migrations will be appended here.
        error("no migration path from $oldVersion to $newVersion")
    }

    /** Strips `--` comments and splits the script into executable statements. */
    private fun splitStatements(script: String): List<String> =
        script.lineSequence()
            .map { line ->
                val comment = line.indexOf("--")
                if (comment >= 0) line.substring(0, comment) else line
            }
            .joinToString("\n")
            .split(';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    /** Test/script helper: open an in-memory database with the same schema. */
    fun inMemory(): SQLiteDatabase = SQLiteDatabase.create(null).also { db ->
        db.setForeignKeyConstraintsEnabled(true)
        onCreate(db)
    }
}

/** Process-wide handle. One writer, WAL, no surprises. */
object Db {

    @Volatile
    private var helper: ZiKeDb? = null

    fun get(context: Context): SQLiteDatabase {
        val existing = helper ?: synchronized(this) {
            helper ?: ZiKeDb(context).also { helper = it }
        }
        return existing.writableDatabase
    }

    fun close() {
        synchronized(this) {
            helper?.close()
            helper = null
        }
    }
}
