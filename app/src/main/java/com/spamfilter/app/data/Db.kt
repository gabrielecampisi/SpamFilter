package com.spamfilter.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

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
    SQLiteOpenHelper(context.applicationContext, "spamfilter.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE calls(id INTEGER PRIMARY KEY AUTOINCREMENT, number TEXT, name TEXT, " +
                "outcome TEXT, reason TEXT, ts INTEGER)"
        )
        db.execSQL("CREATE TABLE rules(id INTEGER PRIMARY KEY AUTOINCREMENT, number TEXT UNIQUE, label TEXT, list TEXT)")
        db.execSQL("CREATE TABLE spam(key TEXT PRIMARY KEY, label TEXT)")
        db.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT)")
        db.execSQL("CREATE TABLE lookup_cache(key TEXT PRIMARY KEY, spam INTEGER, label TEXT, ts INTEGER)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("CREATE TABLE IF NOT EXISTS lookup_cache(key TEXT PRIMARY KEY, spam INTEGER, label TEXT, ts INTEGER)")
        }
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
                        c.getLong(0), c.getString(1), c.getString(2) ?: "",
                        c.getString(3), if (c.isNull(4)) null else c.getString(4), c.getLong(5)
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

    fun addRule(number: String, label: String, list: String) {
        val cv = ContentValues().apply {
            put("number", number)
            put("label", label)
            put("list", list)
        }
        writableDatabase.insertWithOnConflict("rules", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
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

    fun replaceSpam(entries: Map<String, String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("spam", null, null)
            val st = db.compileStatement("INSERT OR REPLACE INTO spam(key, label) VALUES(?, ?)")
            for ((k, v) in entries) {
                st.bindString(1, k)
                st.bindString(2, v)
                st.executeInsert()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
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

    fun importFromCallLog(context: Context) {
        if (context.checkSelfPermission(android.Manifest.permission.READ_CALL_LOG) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        val existing = mutableSetOf<Pair<String, Long>>()
        readableDatabase.rawQuery("SELECT number, ts FROM calls", null).use { c ->
            while (c.moveToNext()) existing.add(c.getString(0) to c.getLong(1))
        }
        val projection = arrayOf(
            android.provider.CallLog.Calls.NUMBER,
            android.provider.CallLog.Calls.TYPE,
            android.provider.CallLog.Calls.DATE,
            android.provider.CallLog.Calls.CACHED_NAME
        )
        val uri = android.provider.CallLog.Calls.CONTENT_URI
        val sel = "${android.provider.CallLog.Calls.TYPE}=?"
        val selArgs = arrayOf(android.provider.CallLog.Calls.INCOMING_TYPE.toString())
        val sort = "${android.provider.CallLog.Calls.DATE} DESC"
        val cursor = context.contentResolver.query(uri, projection, sel, selArgs, sort) ?: return
        cursor.use { c ->
            val idxNum = c.getColumnIndexOrThrow(android.provider.CallLog.Calls.NUMBER)
            val idxDate = c.getColumnIndexOrThrow(android.provider.CallLog.Calls.DATE)
            val idxName = c.getColumnIndexOrThrow(android.provider.CallLog.Calls.CACHED_NAME)
            val since = System.currentTimeMillis() - 30L * 24 * 3600 * 1000
            while (c.moveToNext()) {
                val number = c.getString(idxNum) ?: continue
                val date = c.getLong(idxDate)
                if (date < since) continue
                if (existing.contains(number to date)) continue
                val name = c.getString(idxName) ?: ""
                // incoming only; outcome assumed incoming for this import
                insertCall(number, name, "incoming", null, date)
                existing.add(number to date)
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
            "SELECT number, COUNT(*) FROM calls WHERE outcome='blocked' GROUP BY number ORDER BY COUNT(*) DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(c.getString(0) to c.getInt(1))
        }
        return out
    }

    fun dailyBlockedCounts(days: Int): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        val now = System.currentTimeMillis()
        for (i in days - 1 downTo 0) {
            val start = now - (i + 1) * 24L * 3600 * 1000
            val end = now - i * 24L * 3600 * 1000
            readableDatabase.rawQuery(
                "SELECT COUNT(*) FROM calls WHERE outcome='blocked' AND ts >= ? AND ts < ?",
                arrayOf(start.toString(), end.toString())
            ).use { c ->
                val count = if (c.moveToFirst()) c.getInt(0) else 0
                val label = java.text.SimpleDateFormat("dd/MM", java.util.Locale.ITALIAN)
                    .format(java.util.Date(end))
                out.add(label to count)
            }
        }
        return out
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
