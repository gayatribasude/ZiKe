package com.zike.app.core.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Owns the schema. The DDL lives in `assets/schema/` as numbered SQL files
 * so the same files can be inspected, diffed and reused by tests — they are
 * the source of truth, not a Kotlin string that drifts from them.
 *
 * Migrations are append-only: index `n` upgrades a database from version `n`
 * to `n + 1`. A fresh install runs every file in order.
 */
class ZiKeDb(
    context: Context,
    name: String? = DB_NAME,
) : SQLiteOpenHelper(context.applicationContext, name, null, VERSION) {

    companion object {
        const val DB_NAME = "zike.db"
        const val VERSION = 2
        val MIGRATIONS = listOf(
            "schema/001_init.sql",
            "schema/002_pending_rows.sql",
        )
        const val SCHEMA_ASSET = "schema/001_init.sql"
    }

    private val appContext = context.applicationContext

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        MIGRATIONS.forEach { runAsset(db, it) }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 1 || newVersion > MIGRATIONS.size) {
            error("no migration path from $oldVersion to $newVersion")
        }
        for (index in oldVersion until newVersion) {
            runAsset(db, MIGRATIONS[index])
        }
    }

    private fun runAsset(db: SQLiteDatabase, asset: String) {
        val script = appContext.assets.open(asset)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }

        for (statement in splitStatements(script)) {
            db.execSQL(statement)
        }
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
