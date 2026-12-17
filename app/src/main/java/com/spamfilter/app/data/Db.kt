package com.spamfilter.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

data class CallEntry(
    val id: Long,
    val number: String,
    val name: String,
    val outcome: String,
    val reason: String?,
    val ts: Long
)

data class RuleEntry(val id: Long, val number: String, val label: String)

data class Stats(val total: Int, val blocked: Int, val allowed: Int)

data class CachedVerdict(val spam: Boolean, val label: String?, val ts: Long)

class Db private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "spamfilter.db", null, 3) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE calls(id INTEGER PRIMARY KEY AUTOINCREMENT, number TEXT, name TEXT, " +
                "outcome TEXT, reason TEXT, ts INTEGER)"
        )
        db.execSQL("CREATE TABLE rules(id INTEGER PRIMARY KEY AUTOINCREMENT, number TEXT UNIQUE, label TEXT, list TEXT)")
        db.execSQL("CREATE TABLE spam(key TEXT PRIMARY KEY, label TEXT)")
        db.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT)")
        db.execSQL("CREATE TABLE lookup_cache(key TEXT PRIMARY KEY, spam INTEGER, label TEXT, ts INTEGER)")
        createIndexes(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("CREATE TABLE IF NOT EXISTS lookup_cache(key TEXT PRIMARY KEY, spam INTEGER, label TEXT, ts INTEGER)")
        }
        if (oldVersion < 3) {
            createIndexes(db)
        }
    }

    private fun createIndexes(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_calls_ts ON calls(ts)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_calls_number ON calls(number)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_calls_outcome ON calls(outcome)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_rules_list ON rules(list)")
    }

    fun insertCall(number: String, name: String, outcome: String, reason: String?, ts: Long) {
        val cv = ContentValues().apply {
            put("number", number)
            put("name", name)
            put("outcome", outcome)
            put("reason", reason)
            put("ts", ts)
        }
        writableDatabase.insert("calls", null, cv)
    }

    fun getCalls(limit: Int): List<CallEntry> {
        val out = ArrayList<CallEntry>()
        readableDatabase.rawQuery(
            "SELECT id, number, name, outcome, reason, ts FROM calls ORDER BY ts DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    CallEntry(
                        c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "",
                        c.getString(3) ?: "", if (c.isNull(4)) null else c.getString(4), c.getLong(5)
                    )
                )
            }
        }
        return out
    }

    fun lookupSpam(number: String): String? {
        val key = Rules.keyFor(number) ?: return null
        if (key.length < 5) return null
        readableDatabase.rawQuery(
            "SELECT label FROM spam WHERE key=?",
            arrayOf(key)
        ).use { c ->
            if (c.moveToFirst()) return c.getString(0) ?: "Spam"
        }
        return null
    }

    fun lookupByKey(key: String): String? {
        if (key.length < 5) return null
        readableDatabase.rawQuery(
            "SELECT label FROM spam WHERE key=?",
            arrayOf(key)
        ).use { c ->
            if (c.moveToFirst()) return c.getString(0) ?: "Spam"
        }
        return null
    }

    fun hasRecentAnswered(number: String, sinceTs: Long): Boolean {
        readableDatabase.rawQuery(
            "SELECT 1 FROM calls WHERE number=? AND outcome='answered' AND ts>=? LIMIT 1",
            arrayOf(number, sinceTs.toString())
        ).use { c -> return c.moveToFirst() }
    }

    fun isKnownContact(number: String): Boolean {
        val key = Rules.keyFor(number) ?: return false
        if (key.length < 5) return false
        readableDatabase.rawQuery(
            "SELECT 1 FROM calls WHERE number=? LIMIT 1",
            arrayOf(number)
        ).use { c ->
            return c.moveToFirst()
        }
    }

    fun stats(sinceTs: Long): Stats {
        readableDatabase.rawQuery(
            "SELECT COUNT(*), SUM(CASE WHEN outcome='blocked' THEN 1 ELSE 0 END) FROM calls WHERE ts >= ?",
            arrayOf(sinceTs.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                val total = c.getInt(0)
                val blocked = if (c.isNull(1)) 0 else c.getInt(1)
                return Stats(total, blocked, total - blocked)
            }
        }
        return Stats(0, 0, 0)
    }

    fun clearCalls() {
        writableDatabase.delete("calls", null, null)
    }

    fun deleteCallsOlderThan(days: Int) {
        if (days <= 0) return
        val cutoff = System.currentTimeMillis() - days.toLong() * 24 * 3600 * 1000
        writableDatabase.delete("calls", "ts < ?", arrayOf(cutoff.toString()))
    }

    /**
     * Aggiunge o aggiorna una regola. Se la nuova etichetta è vuota mantiene
     * quella esistente. La stessa regex viene spostata nella lista indicata.
     */
    fun addRule(number: String, label: String, list: String) {
        val db = writableDatabase
        val cleanNumber = number.trim()
        if (cleanNumber.isEmpty()) return
        val cleanLabel = label.trim()
        synchronized(this) {
            var existingId: Long? = null
            var existingLabel = ""
            db.rawQuery("SELECT id, label FROM rules WHERE number=? LIMIT 1", arrayOf(cleanNumber)).use { c ->
                if (c.moveToFirst()) {
                    existingId = c.getLong(0)
                    existingLabel = c.getString(1) ?: ""
                }
            }
            val cv = ContentValues().apply {
                put("number", cleanNumber)
                put("label", cleanLabel.ifEmpty { existingLabel })
                put("list", list)
            }
            val id = existingId
            if (id != null) {
                db.update("rules", cv, "id=?", arrayOf(id.toString()))
            } else {
                db.insert("rules", null, cv)
            }
        }
    }

    fun removeRule(id: Long) {
        writableDatabase.delete("rules", "id=?", arrayOf(id.toString()))
    }

    fun getRules(list: String): List<RuleEntry> {
        val out = ArrayList<RuleEntry>()
        readableDatabase.rawQuery(
            "SELECT id, number, label FROM rules WHERE list=? ORDER BY id DESC",
            arrayOf(list)
        ).use { c ->
            while (c.moveToNext()) {
                out.add(RuleEntry(c.getLong(0), c.getString(1), c.getString(2) ?: ""))
            }
        }
        return out
    }

    /** Aggiunge i numeri senza rimuovere quelli già presenti (mai cancellare). */
    fun replaceSpam(entries: Map<String, String>) {
        mergeSpam(entries)
    }

    /** Aggiunge o aggiorna numeri nel database spam senza rimuovere quelli esistenti. */
    fun mergeSpam(entries: Map<String, String>) {
        if (entries.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            insertSpamRows(db, entries)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun insertSpamRows(db: SQLiteDatabase, entries: Map<String, String>) {
        val st = db.compileStatement("INSERT OR REPLACE INTO spam(key, label) VALUES(?, ?)")
        for ((k, v) in entries) {
            st.clearBindings()
            st.bindString(1, k)
            st.bindString(2, v)
            st.executeInsert()
        }
        st.close()
    }

    fun readSpam(add: (String, String) -> Unit) {
        readableDatabase.rawQuery("SELECT key, label FROM spam", null).use { c ->
            while (c.moveToNext()) add(c.getString(0), c.getString(1) ?: "Spam")
        }
    }

    fun spamCount(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM spam", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun getCached(key: String): CachedVerdict? {
        readableDatabase.rawQuery(
            "SELECT spam, label, ts FROM lookup_cache WHERE key=?",
            arrayOf(key)
        ).use { c ->
            if (c.moveToFirst()) {
                return CachedVerdict(
                    c.getInt(0) != 0,
                    if (c.isNull(1)) null else c.getString(1),
                    c.getLong(2)
                )
            }
        }
        return null
    }

    fun putCached(key: String, spam: Boolean, label: String?) {
        val cv = ContentValues().apply {
            put("key", key)
            put("spam", if (spam) 1 else 0)
            put("label", label)
            put("ts", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("lookup_cache", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun clearCache() {
        writableDatabase.delete("lookup_cache", null, null)
    }

    fun clearCached(key: String) {
        writableDatabase.delete("lookup_cache", "key=?", arrayOf(key))
    }

    /**
     * Importa le chiamate in entrata degli ultimi 30 giorni dalla cronologia di sistema.
     * Evita duplicati già registrati dal filtro chiamate (stesso numero entro 2 minuti).
     */
    fun importFromCallLog(context: Context) {
        if (context.checkSelfPermission(android.Manifest.permission.READ_CALL_LOG) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        val now = System.currentTimeMillis()
        val since = now - 30L * 24 * 3600 * 1000
        val dedupeWindowMs = 120_000L
        val existing = HashMap<String, MutableList<Long>>()
        readableDatabase.rawQuery(
            "SELECT number, ts FROM calls WHERE ts >= ?",
            arrayOf((since - dedupeWindowMs).toString())
        ).use { c ->
            while (c.moveToNext()) {
                val num = c.getString(0) ?: ""
                existing.getOrPut(num) { ArrayList() }.add(c.getLong(1))
            }
        }
        val projection = arrayOf(
            android.provider.CallLog.Calls.NUMBER,
            android.provider.CallLog.Calls.TYPE,
            android.provider.CallLog.Calls.DATE,
            android.provider.CallLog.Calls.CACHED_NAME
        )
        val uri = android.provider.CallLog.Calls.CONTENT_URI
        val sel = "${android.provider.CallLog.Calls.TYPE}=? AND ${android.provider.CallLog.Calls.DATE}>=?"
        val selArgs = arrayOf(
            android.provider.CallLog.Calls.INCOMING_TYPE.toString(),
            since.toString()
        )
        val sort = "${android.provider.CallLog.Calls.DATE} DESC"
        val cursor = context.contentResolver.query(uri, projection, sel, selArgs, sort) ?: return
        cursor.use { c ->
            val idxNum = c.getColumnIndexOrThrow(android.provider.CallLog.Calls.NUMBER)
            val idxDate = c.getColumnIndexOrThrow(android.provider.CallLog.Calls.DATE)
            val idxName = c.getColumnIndexOrThrow(android.provider.CallLog.Calls.CACHED_NAME)
            val toInsert = ArrayList<Triple<String, String, Long>>()
            while (c.moveToNext()) {
                val number = c.getString(idxNum) ?: continue
                val date = c.getLong(idxDate)
                if (date < since) continue
                val times = existing[number]
                if (times != null && times.any { abs(it - date) <= dedupeWindowMs }) continue
                val name = c.getString(idxName) ?: ""
                toInsert.add(Triple(number, name, date))
                existing.getOrPut(number) { ArrayList() }.add(date)
            }
            if (toInsert.isNotEmpty()) {
                val db = writableDatabase
                db.beginTransaction()
                try {
                    for ((number, name, date) in toInsert) {
                        val cv = ContentValues().apply {
                            put("number", number)
                            put("name", name)
                            put("outcome", "incoming")
                            put("reason", null as String?)
                            put("ts", date)
                        }
                        db.insert("calls", null, cv)
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
    }

    fun statsByReason(sinceTs: Long): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        readableDatabase.rawQuery(
            "SELECT reason, COUNT(*) FROM calls WHERE ts >= ? AND outcome='blocked' AND reason IS NOT NULL GROUP BY reason ORDER BY COUNT(*) DESC",
            arrayOf(sinceTs.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(c.getString(0) to c.getInt(1))
        }
        return out
    }

    fun topBlockedNumbers(limit: Int): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        readableDatabase.rawQuery(
            "SELECT number, COUNT(*) FROM calls WHERE outcome='blocked' AND number != '' GROUP BY number ORDER BY COUNT(*) DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(c.getString(0) to c.getInt(1))
        }
        return out
    }

    /** Conteggio dei blocchi per giorno di calendario locale, dal meno recente a oggi. */
    fun dailyBlockedCounts(days: Int): List<Pair<String, Int>> {
        if (days <= 0) return emptyList()
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -(days - 1))
        }
        val starts = LongArray(days + 1)
        for (i in 0..days) {
            starts[i] = cal.timeInMillis
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        val counts = IntArray(days)
        readableDatabase.rawQuery(
            "SELECT ts FROM calls WHERE outcome='blocked' AND ts >= ? AND ts < ?",
            arrayOf(starts[0].toString(), starts[days].toString())
        ).use { c ->
            while (c.moveToNext()) {
                val ts = c.getLong(0)
                for (i in 0 until days) {
                    if (ts >= starts[i] && ts < starts[i + 1]) {
                        counts[i]++
                        break
                    }
                }
            }
        }
        val fmt = SimpleDateFormat("dd/MM", Locale.ITALIAN)
        return (0 until days).map { i -> fmt.format(Date(starts[i])) to counts[i] }
    }

    companion object {
        @Volatile
        private var instance: Db? = null

        fun get(context: Context): Db =
            instance ?: synchronized(this) {
                instance ?: Db(context).also { instance = it }
            }
    }
}
