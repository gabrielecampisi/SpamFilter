package com.spamfilter.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import com.spamfilter.app.data.providers.CallFilterOfflineDb

/** No plaintext personal-data temporary files, no raw SQLite replacement, no externally supplied SQL. */
object PortableBackup {
    private val tables = listOf("rules", "temporary_rules", "calls", "sms_events", "call_tombstones",
        "deleted_events", "meta", "spam", "spam_entries", "spam_history", "source_state", "lookup_cache")
    private const val FORMAT = 2
    private const val MAX_STRING = 1024 * 1024
    private const val MAX_ROWS = 5_000_000

    private fun DataOutputStream.string(value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_STRING) { "Campo backup troppo grande" }
        writeInt(bytes.size); write(bytes)
    }
    private fun DataInputStream.string(): String {
        val size = readInt()
        require(size in 0..MAX_STRING) { "Campo backup non valido" }
        return ByteArray(size).also(::readFully).toString(Charsets.UTF_8)
    }

    private fun columns(db: SQLiteDatabase, table: String): List<String> =
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(1)) }
        }

    @Synchronized
    fun export(context: Context, uri: Uri, password: CharArray, database: Db = Db.get(context)) {
        val prefs = Prefs(context).backupValues()
        val db = database.readableDatabase
        context.contentResolver.openOutputStream(uri, "wt")?.use { file ->
            BackupCipher.encrypt(file, password) { out ->
                out.writeInt(FORMAT); out.writeInt(db.version)
                out.writeInt(prefs.size)
                for ((key, value) in prefs) {
                    out.string(key)
                    when (value) {
                        is Boolean -> { out.writeByte(1); out.writeBoolean(value) }
                        is Int -> { out.writeByte(2); out.writeInt(value) }
                        is String -> { out.writeByte(3); out.string(value) }
                        else -> error("Tipo impostazione non supportato")
                    }
                }
                db.beginTransactionNonExclusive()
                try {
                    out.writeInt(tables.size)
                    for (table in tables) {
                        val cols = columns(db, table)
                        out.string(table); out.writeInt(cols.size); cols.forEach { out.string(it) }
                        db.rawQuery("SELECT * FROM $table", null).use { c ->
                            var rows = 0
                            while (c.moveToNext()) {
                                require(++rows <= MAX_ROWS) { "Troppe righe nel backup" }
                                out.writeBoolean(true)
                                for (i in cols.indices) when (c.getType(i)) {
                                    Cursor.FIELD_TYPE_NULL -> out.writeByte(0)
                                    Cursor.FIELD_TYPE_INTEGER -> { out.writeByte(1); out.writeLong(c.getLong(i)) }
                                    Cursor.FIELD_TYPE_FLOAT -> { out.writeByte(2); out.writeDouble(c.getDouble(i)) }
                                    Cursor.FIELD_TYPE_STRING -> { out.writeByte(3); out.string(c.getString(i)) }
                                    else -> error("Tipo database non supportato")
                                }
                            }
                            out.writeBoolean(false)
                        }
                    }
                    db.setTransactionSuccessful()
                } finally { db.endTransaction() }
                val snapshots = CallFilterOfflineDb.snapshot(context)
                try {
                    for (snapshot in snapshots) {
                        out.writeBoolean(snapshot != null)
                        if (snapshot != null) {
                            out.writeLong(snapshot.size); out.writeLong(snapshot.modified)
                            val buffer = ByteArray(64 * 1024)
                            var remaining = snapshot.size
                            while (remaining > 0) {
                                val n = snapshot.stream.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
                                check(n > 0) { "Archivio modificato durante il backup" }
                                out.write(buffer, 0, n); remaining -= n
                            }
                        }
                    }
                } finally { snapshots.forEach { it?.stream?.close() } }
            }
        } ?: error("Impossibile creare il file")
    }

    @Synchronized
    fun restore(context: Context, uri: Uri, password: CharArray, database: Db = Db.get(context), reschedule: Boolean = true): String? {
        val db = database.writableDatabase
        val prefs = Prefs(context)
        val staged = arrayOfNulls<File>(2)
        var rollbackPrefs: (() -> Unit)? = null
        try {
            try {
            context.contentResolver.openInputStream(uri)?.use { file ->
                db.beginTransactionNonExclusive()
                try {
                    val prepared = BackupCipher.decrypt(file, password) { input ->
                        require(input.readInt() == FORMAT) { "Versione backup non supportata" }
                        val version = input.readInt()
                        require(version in 9..db.version) { "Versione database non compatibile" }
                        val count = input.readInt()
                        require(count in 0..512) { "Numero di impostazioni non valido" }
                        val values = mutableMapOf<String, Any>()
                        repeat(count) {
                            val key = input.string()
                            require(key !in values)
                            values[key] = when(input.readUnsignedByte()) {
                                1 -> input.readBoolean()
                                2 -> input.readInt()
                                3 -> input.string()
                                else -> error("Tipo impostazione non valido")
                            }
                        }
                        val encryptedPrefs = prefs.prepareBackupValues(values)
                        require(input.readInt() == tables.size) { "Tabelle backup incomplete" }
                        for (table in tables) {
                            require(input.string() == table) { "Tabella non valida" }
                            val n = input.readInt()
                            require(n in 1..64)
                            val cols = List(n) { input.string() }
                            val current = columns(db, table)
                            require(cols.distinct().size == n && cols.all { it in current })
                            require(cols.toSet() == current.toSet() || version == 9 && table == "calls" &&
                                cols.toSet() == current.toSet() - "line_key") { "Schema non compatibile" }
                            db.delete(table, null, null)
                            var rows = 0
                            while (input.readBoolean()) {
                                require(++rows <= MAX_ROWS)
                                val row = ContentValues()
                                for (col in cols) when(input.readUnsignedByte()) {
                                    0 -> row.putNull(col)
                                    1 -> row.put(col, input.readLong())
                                    2 -> row.put(col, input.readDouble())
                                    3 -> row.put(col, input.string())
                                    else -> error("Tipo database non valido")
                                }
                                db.insertOrThrow(table, null, row)
                            }
                        }
                        repeat(2) { index ->
                            if (input.readBoolean()) {
                                val size = input.readLong()
                                val modified = input.readLong()
                                require(size in 1..(if (index == 0) 120L else 10L) * 1024 * 1024)
                                require(modified >= 0)
                                val tmp = File.createTempFile("restore-callfilter-", ".tmp", context.filesDir)
                                staged[index] = tmp
                                tmp.outputStream().use { out ->
                                    var remaining = size
                                    val buffer = ByteArray(64 * 1024)
                                    while (remaining > 0) {
                                        val n = minOf(buffer.size.toLong(), remaining).toInt()
                                        input.readFully(buffer, 0, n); out.write(buffer, 0, n); remaining -= n
                                    }
                                    out.fd.sync()
                                }
                                require(CallFilterOfflineDb.validateArchive(tmp, index == 1)) { "Archivio offline non valido" }
                                tmp.setLastModified(modified)
                            }
                        }
                        require(staged[1] == null || staged[0] != null)
                        encryptedPrefs
                    }
                    // The authenticated EOF was verified before applying preferences or committing tables.
                    rollbackPrefs = prefs.backupRestoreRollback()
                    prefs.restoreBackupValues(prepared)
                    db.setTransactionSuccessful()
                } finally { db.endTransaction() }
            } ?: error("Impossibile leggere il file")
            } catch (e: Exception) {
                rollbackPrefs?.invoke()
                throw e
            }
            prefs.dbCount = database.spamCount()
            val archiveWarning = CallFilterOfflineDb.restoreSnapshot(context, staged[0], staged[1])
            if (reschedule) {
                SpamRepository.invalidate()
                OnlineLookup.clearMemoryCache()
                runCatching { com.spamfilter.app.worker.SyncScheduler.schedule(context, prefs.syncHours) }
                runCatching { com.spamfilter.app.worker.CallFilterOfflineScheduler.schedule(context) }
            }
            return archiveWarning
        } finally { staged.forEach { it?.delete() } }
    }
}
