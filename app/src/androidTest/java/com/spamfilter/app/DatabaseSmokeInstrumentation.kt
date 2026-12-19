package com.spamfilter.app

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.PortableBackup
import java.io.File
import android.database.sqlite.SQLiteDatabase
import android.os.Bundle
import com.spamfilter.app.data.Db
import java.util.UUID

/** Device-only tests, with unique isolated SQLite files; never opens or deletes production DB. */
class DatabaseSmokeInstrumentation : Instrumentation() {
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); start() }

    override fun onStart() {
        val result = Bundle()
        val status = Bundle().apply {
            putString("id", "SpamFilterSmoke")
            putString("class", DatabaseSmokeInstrumentation::class.java.name)
            putString("test", "databaseAndBackupSmoke")
            putInt("numtests", 1)
            putInt("current", 1)
        }
        sendStatus(1, status)
        val checks = mutableListOf<String>()
        try {
            withDatabase { db ->
                val sql = db.writableDatabase
                check(sql.version == 10)
                check("line_key" in columns(sql, "calls"))
                check("expires_at" in columns(sql, "lookup_cache"))
                db.insertCall("+393331234567", "", "blocked", "test", 100, lineKey = "test-line")
                check(db.getCalls(1).single().lineKey == "test-line")
                db.addRule("+393331234567", "permanente", "black")
                db.addTemporaryRule("+393331234567", "white", System.currentTimeMillis() + 60_000)
                check(db.getRules("white").single().id < 0)
                check(db.getRules("black").isEmpty())
                db.removeRule(db.getRules("white").single().id)
                check(db.getRules("black").single().label == "permanente")
                db.mergeSpam(mapOf("+393331234567" to "expired"), source = "test", expiresAt = System.currentTimeMillis() - 1000)
                check(db.lookupSpam("+393331234567") == null)
            }
            checks += "fresh schema, line history, temporary precedence, expiry"
            withDatabase { db ->
                // Recreate the historical v6 fresh-install cache bug and old call schema.
                val sql = db.writableDatabase
                sql.execSQL("DROP TABLE lookup_cache")
                sql.execSQL("CREATE TABLE lookup_cache(key TEXT PRIMARY KEY,spam INTEGER,label TEXT,ts INTEGER)")
                sql.execSQL("DROP TABLE temporary_rules")
                sql.execSQL("DROP TABLE deleted_events")
                sql.execSQL("DROP INDEX idx_calls_import_id")
                sql.execSQL("ALTER TABLE calls RENAME TO calls_original")
                sql.execSQL("CREATE TABLE calls(id INTEGER PRIMARY KEY AUTOINCREMENT,number TEXT,name TEXT,outcome TEXT,reason TEXT,ts INTEGER,decision TEXT,import_id TEXT,source TEXT)")
                sql.execSQL("INSERT INTO calls(number,outcome,ts) VALUES('+393331234567','allowed',1)")
                sql.execSQL("DROP TABLE calls_original")
                sql.version = 6
                db.close()
                val upgraded = db.writableDatabase
                check(upgraded.version == 10)
                check("expires_at" in columns(upgraded, "lookup_cache"))
                check("actual_outcome" in columns(upgraded, "calls"))
                check("line_key" in columns(upgraded, "calls"))
                check(db.getCalls(1).single().number == "+393331234567")
            }
            checks += "v6 to v10 migration and preservation"
            withBackupContext { isolated ->
                withDatabase(isolated) { db ->
                    val prefs = Prefs(isolated)
                    prefs.greylistEnabled = true
                    db.addRule("+393331234567", "backup", "black")
                    db.insertCall("+393331234567", "", "blocked", "test", 100)
                    val file = File(isolated.filesDir, "test.sfbackup")
                    val uri = Uri.fromFile(file)
                    val secret = "test-backup-password".toCharArray()
                    PortableBackup.export(isolated, uri, secret, db)
                    prefs.greylistEnabled = false
                    db.removeRule(db.getRules("black").single().id)
                    db.clearCalls()
                    check(runCatching { PortableBackup.restore(isolated, uri, "wrong-password-123".toCharArray(), db, false) }.isFailure)
                    check(db.getRules("black").isEmpty())
                    check(!prefs.greylistEnabled)
                    check(runCatching { PortableBackup.restore(isolated, uri, secret, db, false) }.isSuccess)
                    check(db.getRules("black").single().label == "backup")
                    check(db.getCalls(1).single().outcome == "blocked")
                    check(prefs.greylistEnabled)
                    secret.fill(' ')
                }
            }
            checks += "encrypted backup restore and wrong-password rollback (isolated)"
            result.putString("stream", "\nPASS: " + checks.joinToString("\nPASS: ") + "\n")
            sendStatus(0, status)
            finish(Activity.RESULT_OK, result)
        } catch (e: Throwable) {
            result.putString("stream", "\nFAIL: " + e.stackTraceToString())
            status.putString("stack", e.stackTraceToString())
            sendStatus(-2, status)
            finish(Activity.RESULT_CANCELED, result)
        }
    }

    private fun columns(db: SQLiteDatabase, table: String): Set<String> =
        db.rawQuery("PRAGMA table_info($table)", null).use { c -> buildSet { while (c.moveToNext()) add(c.getString(1)) } }

    private fun withBackupContext(block: (Context) -> Unit) {
        val id = "smoke-${UUID.randomUUID()}"
        val root = File(targetContext.cacheDir, id).apply { mkdirs() }
        val isolated = object : ContextWrapper(targetContext) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = root
            override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences("$id-$name", mode)
        }
        try { block(isolated) } finally {
            targetContext.deleteSharedPreferences("$id-settings")
            root.deleteRecursively()
        }
    }

    private fun withDatabase(ctx: Context = targetContext, block: (Db) -> Unit) {
        val name = "smoke-${UUID.randomUUID()}.db"
        val ctor = Db::class.java.getDeclaredConstructor(Context::class.java, String::class.java).apply { isAccessible = true }
        val db = ctor.newInstance(ctx, name)
        try { block(db) } finally { db.close(); ctx.deleteDatabase(name) }
    }
}
