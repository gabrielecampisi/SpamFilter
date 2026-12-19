package com.spamfilter.app.data
import com.spamfilter.app.domain.PhoneNumberNormalizer

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import com.spamfilter.app.data.reputation.ProviderEvidence
import com.spamfilter.app.data.reputation.ProviderState
import com.spamfilter.app.data.reputation.ReputationCategory
import com.spamfilter.app.data.reputation.ReputationResult
import com.spamfilter.app.data.reputation.ReputationRisk
import kotlin.math.abs

data class CallEntry(
    val id: Long,
    val number: String,
    val name: String,
    val outcome: String,
    val reason: String?,
    val ts: Long,
    val decision: String = "",
    val importId: String? = null,
    val source: String = "",
    val actualOutcome: String? = null,
    val lineKey: String? = null
)

data class DetailedStats(
    val analyzed: Int,
    val blocked: Int,
    val silenced: Int,
    val allowed: Int,
    val answered: Int,
    val missed: Int,
    val outgoing: Int,
    val unknown: Int,
    val imported: Int,
    val service: Int
)

data class NumberDetail(
    val number: String,
    val name: String,
    val calls: Int,
    val blocked: Int,
    val silenced: Int,
    val allowed: Int,
    val firstSeen: Long,
    val lastSeen: Long,
    val lastReason: String?,
    val sources: List<Pair<String, String>>
)

data class Stats(val total: Int, val blocked: Int, val allowed: Int)

data class CachedVerdict(val spam: Boolean, val label: String?, val ts: Long)

data class CachedReputation(
    val result: com.spamfilter.app.data.reputation.ReputationResult,
    val signature: String,
    val expiresAt: Long
)

data class SpamEntry(
    val key: String,
    val sourceId: String,
    val label: String,
    val category: String?,
    val firstSeen: Long,
    val lastSeen: Long,
    val expiresAt: Long?,
    val confidence: Double,
    val reports: Int?,
    val status: String,
    val origin: String
)

data class SourceState(
    val id: String,
    val name: String,
    val lastSuccess: Long,
    val lastError: String,
    val lastCount: Int,
    val etag: String,
    val lastModified: String,
    val url: String
)

class Db private constructor(context: Context, databaseName: String = "spamfilter.db") :
    SQLiteOpenHelper(context.applicationContext, databaseName, null, 10) {

    private val appContext = context.applicationContext

    init {
        // WAL migliora le letture durante le scritture; nessun dato viene eliminato.
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE calls(id INTEGER PRIMARY KEY AUTOINCREMENT, number TEXT, name TEXT, " +
                "outcome TEXT, reason TEXT, ts INTEGER, decision TEXT, import_id TEXT, source TEXT, actual_outcome TEXT, line_key TEXT)"
        )
        createHistoryTables(db)
        createTemporaryRules(db)
        db.execSQL("CREATE TABLE rules(id INTEGER PRIMARY KEY AUTOINCREMENT, number TEXT UNIQUE, label TEXT, list TEXT)")
        db.execSQL("CREATE TABLE spam(key TEXT PRIMARY KEY, label TEXT)")
        db.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT)")
        db.execSQL("CREATE TABLE lookup_cache(key TEXT PRIMARY KEY, spam INTEGER, label TEXT, ts INTEGER, expires_at INTEGER, source_id TEXT, category TEXT, confidence REAL, reports INTEGER, config TEXT, status TEXT)")
        createSmsTable(db)
        createSpamSourceTables(db)
        createIndexes(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("CREATE TABLE IF NOT EXISTS lookup_cache(key TEXT PRIMARY KEY, spam INTEGER, label TEXT, ts INTEGER)")
        }
        if (oldVersion < 3) {
            createIndexes(db)
        }
        if (oldVersion < 4) {
            createSmsTable(db)
            createIndexes(db)
        }
        if (oldVersion < 6) {
            addColumnIfMissing(db, "calls", "decision", "TEXT")
            addColumnIfMissing(db, "calls", "import_id", "TEXT")
            addColumnIfMissing(db, "calls", "source", "TEXT")
            createHistoryTables(db)
        }
        if (oldVersion < 10) addColumnIfMissing(db, "calls", "line_key", "TEXT")
        if (oldVersion < 9) createTemporaryRules(db)
        if (oldVersion < 8) {
            addColumnIfMissing(db, "calls", "actual_outcome", "TEXT")
            createHistoryTables(db)
        }
        if (oldVersion < 7) {
            addColumnIfMissing(db, "lookup_cache", "expires_at", "INTEGER")
            addColumnIfMissing(db, "lookup_cache", "source_id", "TEXT")
            addColumnIfMissing(db, "lookup_cache", "category", "TEXT")
            addColumnIfMissing(db, "lookup_cache", "confidence", "REAL")
            addColumnIfMissing(db, "lookup_cache", "reports", "INTEGER")
            addColumnIfMissing(db, "lookup_cache", "config", "TEXT")
            addColumnIfMissing(db, "lookup_cache", "status", "TEXT")
            createSpamSourceTables(db)
            // Copia non distruttiva del vecchio database spam nel nuovo schema fonti.
            val now = System.currentTimeMillis()
            if (oldVersion < 5) db.execSQL(
                "INSERT OR IGNORE INTO spam_entries(key, source_id, label, category, first_seen, " +
                    "last_seen, expires_at, confidence, reports, status, origin) " +
                    "SELECT key, 'legacy_import', label, NULL, ?, ?, NULL, 0.6, NULL, 'active', 'legacy' FROM spam",
                arrayOf(now, now)
            )
            createIndexes(db)
        }
    }

    private fun addColumnIfMissing(db: SQLiteDatabase, table: String, column: String, type: String) {
        var exists = false
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            val nameIdx = c.getColumnIndex("name")
            while (c.moveToNext()) {
                if (nameIdx >= 0 && c.getString(nameIdx) == column) {
                    exists = true
                    break
                }
            }
        }
        if (!exists) db.execSQL("ALTER TABLE $table ADD COLUMN $column $type")
    }

    private fun createHistoryTables(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS call_tombstones(import_id TEXT PRIMARY KEY, ts INTEGER)"
        )
        db.execSQL("CREATE TABLE IF NOT EXISTS deleted_events(number TEXT NOT NULL, ts INTEGER NOT NULL, PRIMARY KEY(number,ts))")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS idx_calls_import_id ON calls(import_id) WHERE import_id IS NOT NULL"
        )
    }

    private fun createSpamSourceTables(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS spam_entries(key TEXT NOT NULL, source_id TEXT NOT NULL, " +
                "label TEXT, category TEXT, first_seen INTEGER, last_seen INTEGER, expires_at INTEGER, " +
                "confidence REAL, reports INTEGER, status TEXT, origin TEXT, PRIMARY KEY(key, source_id))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS spam_history(id INTEGER PRIMARY KEY AUTOINCREMENT, key TEXT, " +
                "source_id TEXT, label TEXT, category TEXT, first_seen INTEGER, last_seen INTEGER, " +
                "retired_at INTEGER, reason TEXT)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS source_state(id TEXT PRIMARY KEY, name TEXT, last_success INTEGER, " +
                "last_error TEXT, last_count INTEGER, etag TEXT, last_modified TEXT, url TEXT)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_spam_entries_key ON spam_entries(key, status)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_spam_entries_source ON spam_entries(source_id, status)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_spam_entries_exp ON spam_entries(expires_at)")
    }

    private fun createSmsTable(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS sms_events(id INTEGER PRIMARY KEY AUTOINCREMENT, sender TEXT, " +
                "name TEXT, reason TEXT, ts INTEGER)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_sms_ts ON sms_events(ts)")
    }

    private fun createIndexes(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_calls_ts ON calls(ts)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_calls_number ON calls(number)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_calls_outcome ON calls(outcome)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_rules_list ON rules(list)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_calls_number_ts ON calls(number, ts)")
    }

    fun insertCall(
        number: String,
        name: String,
        outcome: String,
        reason: String?,
        ts: Long,
        decision: String = defaultDecision(outcome),
        source: String = "service",
        lineKey: String? = null
    ) {
        val storedNumber = PhoneNumberNormalizer.canonicalKey(number) ?: number.trim()
        val cv = ContentValues().apply {
            put("number", storedNumber)
            put("name", name)
            put("outcome", outcome)
            put("reason", reason)
            put("ts", ts)
            put("decision", decision)
            put("source", source)
            put("line_key", lineKey)
        }
        writableDatabase.insert("calls", null, cv)
    }

    private fun defaultDecision(outcome: String): String = when (outcome) {
        "blocked" -> "BLOCK"
        "silenced" -> "SILENCE"
        else -> "ALLOW"
    }

    fun getCalls(limit: Int, offset: Int = 0): List<CallEntry> {
        val out = ArrayList<CallEntry>()
        readableDatabase.rawQuery(
            "SELECT id, number, name, outcome, reason, ts, decision, import_id, source, actual_outcome, line_key " +
                "FROM calls ORDER BY ts DESC LIMIT ? OFFSET ?",
            arrayOf(limit.toString(), offset.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val outcome = c.getString(3) ?: ""
                val decision = if (c.isNull(6)) defaultDecision(outcome) else c.getString(6) ?: ""
                out.add(
                    CallEntry(
                        c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "",
                        outcome, if (c.isNull(4)) null else c.getString(4), c.getLong(5),
                        decision, if (c.isNull(7)) null else c.getString(7), c.getString(8) ?: "", if (c.isNull(9)) null else c.getString(9), if (c.isNull(10)) null else c.getString(10)
                    )
                )
            }
        }
        return out
    }

    /** Elimina una chiamata; se importata, lascia un tombstone per non farla ricomparire. */
    fun deleteCall(id: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            var importId: String? = null
            db.rawQuery("SELECT import_id FROM calls WHERE id=?", arrayOf(id.toString())).use { c ->
                if (c.moveToFirst() && !c.isNull(0)) importId = c.getString(0)
            }
            if (importId != null) {
                val cv = ContentValues().apply {
                    put("import_id", importId)
                    put("ts", System.currentTimeMillis())
                }
                db.insertWithOnConflict("call_tombstones", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.execSQL("INSERT OR IGNORE INTO deleted_events(number,ts) SELECT number,ts FROM calls WHERE id=? AND import_id IS NULL", arrayOf(id))
            db.delete("calls", "id=?", arrayOf(id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun deleteCallsByIds(ids: List<Long>) {
        for (id in ids) deleteCall(id)
    }

    fun numberDetail(number: String): NumberDetail? {
        val key = PhoneNumberNormalizer.canonicalKey(number) ?: number.trim()
        if (key.isBlank()) return null
        var name = ""
        var calls = 0
        var blocked = 0
        var silenced = 0
        var allowed = 0
        var first = 0L
        var last = 0L
        var lastReason: String? = null
        readableDatabase.rawQuery(
            "SELECT COUNT(*), SUM(CASE WHEN outcome IN ('blocked','silenced') THEN 1 ELSE 0 END), " +
                "SUM(CASE WHEN outcome='silenced' THEN 1 ELSE 0 END), " +
                "SUM(CASE WHEN outcome NOT IN ('blocked','silenced') THEN 1 ELSE 0 END), " +
                "MIN(ts), MAX(ts) FROM calls WHERE number=?",
            arrayOf(key)
        ).use { c ->
            if (c.moveToFirst() && c.getInt(0) > 0) {
                calls = c.getInt(0)
                blocked = if (c.isNull(1)) 0 else c.getInt(1)
                silenced = if (c.isNull(2)) 0 else c.getInt(2)
                allowed = if (c.isNull(3)) 0 else c.getInt(3)
                first = c.getLong(4)
                last = c.getLong(5)
            }
        }
        if (calls == 0) {
            // Numero non in cronologia: restituisci comunque le fonti se presenti.
            var has = false
            val sources = ArrayList<Pair<String, String>>()
            readableDatabase.rawQuery(
                "SELECT source_id, label FROM spam_entries WHERE key=? AND status='active' ORDER BY confidence DESC",
                arrayOf(key)
            ).use { c -> while (c.moveToNext()) { has = true; sources.add((c.getString(0) ?: "") to (c.getString(1) ?: "")) } }
            if (!has) return null
            return NumberDetail(key, "", 0, 0, 0, 0, 0, 0, null, sources)
        }
        readableDatabase.rawQuery(
            "SELECT name, reason FROM calls WHERE number=? AND ts=? ORDER BY id DESC LIMIT 1",
            arrayOf(key, last.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                name = c.getString(0) ?: ""
                lastReason = if (c.isNull(1)) null else c.getString(1)
            }
        }
        val sources = ArrayList<Pair<String, String>>()
        readableDatabase.rawQuery(
            "SELECT source_id, label FROM spam_entries WHERE key=? AND status='active' ORDER BY confidence DESC",
            arrayOf(key)
        ).use { c -> while (c.moveToNext()) sources.add((c.getString(0) ?: "") to (c.getString(1) ?: "")) }
        return NumberDetail(key, name, calls, blocked, silenced, allowed, first, last, lastReason, sources)
    }

    /** Statistiche che separano analizzate dal servizio, importate e SMS. */
    fun detailedStats(sinceTs: Long): DetailedStats {
        val db = readableDatabase
        fun count(where: String): Int {
            db.rawQuery("SELECT COUNT(*) FROM calls WHERE ts >= ? AND $where", arrayOf(sinceTs.toString())).use { c ->
                return if (c.moveToFirst()) c.getInt(0) else 0
            }
        }
        val analyzed = count("source='service'")
        val service = analyzed
        val imported = count("source='import'")
        return DetailedStats(
            analyzed = analyzed,
            blocked = count("source='service' AND decision='BLOCK'"),
            silenced = count("source='service' AND decision='SILENCE'"),
            allowed = count("source='service' AND decision='ALLOW'"),
            answered = count("COALESCE(actual_outcome,outcome)='answered'"),
            missed = count("COALESCE(actual_outcome,outcome)='missed'"),
            outgoing = count("outcome='outgoing'"),
            unknown = count("outcome='unknown'"),
            imported = imported,
            service = service
        )
    }

    /**
     * Corrispondenza esatta delle sole fonti attive. I dati legacy sono consultabili separatamente.
     */
    fun lookupSpam(number: String): String? {
        val key = PhoneNumberNormalizer.canonicalKey(number) ?: return null
        lookupByKey(key)?.let { return it }
        return null
    }

    fun lookupByKey(key: String): String? {
        if (key.length < 5) return null
        val now = System.currentTimeMillis()
        val prefs = Prefs(appContext)
        readableDatabase.rawQuery(
            "SELECT label, source_id FROM spam_entries WHERE key=? AND status='active' " +
                "AND (expires_at IS NULL OR expires_at > ?) ORDER BY confidence DESC",
            arrayOf(key, now.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val source = c.getString(1)
                if (source.startsWith("online:")) {
                    val service = OnlineService.fromId(source.removePrefix("online:"))
                    if (service != null && !prefs.isServiceEnabled(service)) continue
                } else if (!prefs.isSourceEnabled(source)) continue
                return c.getString(0) ?: "Spam"
            }
        }
        return null
    }

    /**
     * Ricerca conservativa dei dati legacy a 9 cifre. Restituisce l'etichetta
     * con prefisso "Legacy" per distinguerla da una corrispondenza esatta.
     */
    fun lookupLegacySpam(number: String): String? {
        val legacy = PhoneNumberNormalizer.legacyNineDigitKey(number) ?: return null
        val label = lookupByKey(legacy) ?: return null
        return "Legacy: $label"
    }

    fun hasRecentGreylist(number: String, since: Long, now: Long): Boolean {
        val key = PhoneNumberNormalizer.canonicalKey(number) ?: return false
        readableDatabase.rawQuery("SELECT 1 FROM calls WHERE number=? AND source='service' AND outcome='silenced' AND reason='Greylist: sospetto' AND ts>=? AND ts<=? LIMIT 1",
            arrayOf(key, since.toString(), now.toString())).use { return it.moveToFirst() }
    }

    fun lineStats(since: Long): List<Triple<String, Int, Int>> =
        readableDatabase.rawQuery("SELECT COALESCE(line_key,''), COUNT(*), SUM(CASE WHEN decision IN ('BLOCK','SILENCE') THEN 1 ELSE 0 END) FROM calls WHERE source='service' AND ts>=? GROUP BY line_key ORDER BY COUNT(*) DESC",
            arrayOf(since.toString())).use { c ->
            buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getInt(1), c.getInt(2))) }
        }

    fun hasRecentAnswered(number: String, sinceTs: Long): Boolean {
        val key = PhoneNumberNormalizer.canonicalKey(number) ?: number.trim()
        readableDatabase.rawQuery(
            "SELECT 1 FROM calls WHERE number=? AND COALESCE(actual_outcome,outcome)='answered' AND ts>=? LIMIT 1",
            arrayOf(key, sinceTs.toString())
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
            "SELECT COUNT(*), SUM(CASE WHEN outcome IN ('blocked','silenced') THEN 1 ELSE 0 END) " +
                "FROM calls WHERE ts >= ?",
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
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            // Tombstone per tutte le chiamate importate: non devono ricomparire.
            db.execSQL(
                "INSERT OR REPLACE INTO call_tombstones(import_id, ts) " +
                    "SELECT import_id, ? FROM calls WHERE import_id IS NOT NULL",
                arrayOf(now.toString())
            )
            db.execSQL("INSERT OR REPLACE INTO meta(k,v) VALUES(?,?)", arrayOf("call_import_cutoff", now.toString()))
            db.delete("calls", null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun deleteCallsOlderThan(days: Int) {
        if (days <= 0) return
        val cutoff = System.currentTimeMillis() - days.toLong() * 24 * 3600 * 1000
        writableDatabase.beginTransaction()
        try {
            writableDatabase.execSQL("INSERT OR REPLACE INTO call_tombstones(import_id, ts) SELECT import_id, ? FROM calls WHERE ts < ? AND import_id IS NOT NULL", arrayOf(System.currentTimeMillis(), cutoff))
            writableDatabase.delete("calls", "ts < ?", arrayOf(cutoff.toString()))
            writableDatabase.setTransactionSuccessful()
        } finally { writableDatabase.endTransaction() }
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
            if (RuleEngine.detectType(cleanNumber) == RuleType.EXACT) PhoneNumberNormalizer.toE164(cleanNumber)?.let { db.delete("temporary_rules", "number=?", arrayOf(it)) }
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

    private fun createTemporaryRules(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS temporary_rules(id INTEGER PRIMARY KEY AUTOINCREMENT, number TEXT UNIQUE NOT NULL, label TEXT NOT NULL, list TEXT NOT NULL, expires_at INTEGER NOT NULL)")
    }

    fun addTemporaryRule(number: String, list: String, expiresAt: Long) {
        require(list == "black" || list == "white")
        val key = PhoneNumberNormalizer.toE164(number) ?: return
        require(expiresAt > System.currentTimeMillis())
        val values = ContentValues().apply {
            put("number", key)
            put("list", list)
            put("label", "Temporanea fino al " + SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(expiresAt)))
            put("expires_at", expiresAt)
        }
        writableDatabase.insertWithOnConflict("temporary_rules", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun removeRule(id: Long) {
        if (id < 0) writableDatabase.delete("temporary_rules", "id=?", arrayOf((-id).toString()))
        else writableDatabase.delete("rules", "id=?", arrayOf(id.toString()))
    }

    /** Rimuove tutte le regole personali che corrispondono esattamente a questo numero. */
    fun removePersonalRulesByNumber(number: String): Int {
        val key = PhoneNumberNormalizer.canonicalKey(number) ?: number.trim()
        val candidates = listOf(number.trim(), key).distinct()
        var removed = 0
        for (c in candidates) {
            removed += writableDatabase.delete("rules", "number=?", arrayOf(c))
            removed += writableDatabase.delete("temporary_rules", "number=?", arrayOf(c))
        }
        return removed
    }

    fun getRules(list: String): List<RuleEntry> {
        val out = ArrayList<RuleEntry>()
        val temporaryKeys = HashSet<String>()
        readableDatabase.rawQuery("SELECT number FROM temporary_rules WHERE expires_at>?", arrayOf(System.currentTimeMillis().toString())).use { c ->
            while (c.moveToNext()) temporaryKeys.add(c.getString(0))
        }
        readableDatabase.rawQuery(
            "SELECT id, number, label FROM rules WHERE list=? ORDER BY id DESC",
            arrayOf(list)
        ).use { c ->
            while (c.moveToNext()) {
                val number = c.getString(1)
                if (RuleEngine.detectType(number) != RuleType.EXACT || PhoneNumberNormalizer.toE164(number) !in temporaryKeys)
                    out.add(RuleEntry(c.getLong(0), number, c.getString(2) ?: ""))
            }
        }
        readableDatabase.rawQuery("SELECT id,number,label FROM temporary_rules WHERE list=? AND expires_at>? ORDER BY id DESC",
            arrayOf(list, System.currentTimeMillis().toString())).use { c ->
            while (c.moveToNext()) out.add(RuleEntry(-c.getLong(0), c.getString(1), c.getString(2)))
        }
        return out
    }

    /** Aggiunge i numeri senza rimuovere quelli già presenti (mai cancellare). */
    fun replaceSpam(entries: Map<String, String>) {
        mergeSpam(entries)
    }

    /**
     * Aggiunge o aggiorna numeri nel database spam senza rimuovere quelli esistenti.
     * Ogni voce conserva fonte, origine, prima/ultima rilevazione, scadenza e affidabilità.
     * Le regole personali vivono nella tabella rules e non vengono toccate.
     */
    fun mergeSpam(
        entries: Map<String, String>,
        source: String = "import",
        origin: String = "import",
        confidence: Double = 0.7,
        reports: Int? = null,
        expiresAt: Long? = null
    ) {
        if (entries.isEmpty()) return
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            insertSpamRows(db, entries, source, origin, confidence, reports, expiresAt, now)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun insertSpamRows(
        db: SQLiteDatabase,
        entries: Map<String, String>,
        source: String,
        origin: String,
        confidence: Double,
        reports: Int?,
        expiresAt: Long?,
        now: Long
    ) {
        val st = db.compileStatement(
            "INSERT OR IGNORE INTO spam_entries(key, source_id, label, category, first_seen, " +
                "last_seen, expires_at, confidence, reports, status, origin) VALUES(?, ?, ?, NULL, ?, ?, ?, ?, ?, 'active', ?)"
        )
        val update = db.compileStatement("UPDATE spam_entries SET label=?, last_seen=?, expires_at=?, confidence=?, reports=?, status='active', origin=? WHERE key=? AND source_id=?")
        try {
            for ((k, v) in entries) {
                st.clearBindings()
                st.bindString(1, k)
                st.bindString(2, source)
                st.bindString(3, v)
                st.bindLong(4, now)
                st.bindLong(5, now)
                if (expiresAt != null) st.bindLong(6, expiresAt) else st.bindNull(6)
                st.bindDouble(7, confidence)
                if (reports != null) st.bindLong(8, reports.toLong()) else st.bindNull(8)
                st.bindString(9, origin)
                if (st.executeInsert() == -1L) {
                    update.clearBindings()
                    update.bindString(1, v)
                    update.bindLong(2, now)
                    if (expiresAt != null) update.bindLong(3, expiresAt) else update.bindNull(3)
                    update.bindDouble(4, confidence)
                    if (reports != null) update.bindLong(5, reports.toLong()) else update.bindNull(5)
                    update.bindString(6, origin)
                    update.bindString(7, k)
                    update.bindString(8, source)
                    update.executeUpdateDelete()
                }
            }
        } finally { st.close(); update.close() }

    }

    fun readSpam(add: (String, String) -> Unit) {
        val now = System.currentTimeMillis()
        readableDatabase.rawQuery(
            "SELECT key, label FROM spam_entries WHERE status='active' " +
                "AND (expires_at IS NULL OR expires_at > ?) GROUP BY key",
            arrayOf(now.toString())
        ).use { c ->
            while (c.moveToNext()) add(c.getString(0), c.getString(1) ?: "Spam")
        }
    }

    fun spamCount(): Int {
        val now = System.currentTimeMillis()
        readableDatabase.rawQuery(
            "SELECT COUNT(DISTINCT key) FROM spam_entries WHERE status='active' " +
                "AND (expires_at IS NULL OR expires_at > ?)",
            arrayOf(now.toString())
        ).use { c ->
            if (c.moveToFirst()) return c.getInt(0)
        }
        return 0
    }

    /** Elenco paginato delle voci di una fonte (per la UI fonti). */
    fun getSourceEntries(sourceId: String, limit: Int = 50, offset: Int = 0): List<SpamEntry> {
        val out = ArrayList<SpamEntry>()
        readableDatabase.rawQuery(
            "SELECT key, source_id, label, category, first_seen, last_seen, expires_at, confidence, " +
                "reports, status, origin FROM spam_entries WHERE source_id=? " +
                "ORDER BY last_seen DESC LIMIT ? OFFSET ?",
            arrayOf(sourceId, limit.toString(), offset.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    SpamEntry(
                        c.getString(0), c.getString(1), c.getString(2) ?: "",
                        if (c.isNull(3)) null else c.getString(3),
                        c.getLong(4), c.getLong(5),
                        if (c.isNull(6)) null else c.getLong(6),
                        c.getDouble(7),
                        if (c.isNull(8)) null else c.getInt(8),
                        c.getString(9) ?: "active", c.getString(10) ?: ""
                    )
                )
            }
        }
        return out
    }

    /** Ritira i numeri non più segnalati da una fonte, conservando lo storico. */
    fun retireSource(sourceId: String, reason: String = "Non più segnalato") {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            val keys = ArrayList<String>()
            db.rawQuery(
                "SELECT key FROM spam_entries WHERE source_id=? AND status='active'",
                arrayOf(sourceId)
            ).use { c -> while (c.moveToNext()) keys.add(c.getString(0)) }
            db.execSQL(
                "INSERT INTO spam_history(key, source_id, label, category, first_seen, last_seen, retired_at, reason) " +
                    "SELECT key, source_id, label, category, first_seen, last_seen, ?, ? " +
                    "FROM spam_entries WHERE source_id=? AND status='active'",
                arrayOf(now, reason, sourceId)
            )
            db.execSQL(
                "UPDATE spam_entries SET status='retired' WHERE source_id=? AND status='active'",
                arrayOf(sourceId)
            )
            removeOrphanLegacyKeys(db, keys, now)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Elimina solo i dati di una fonte, preservando le altre fonti e lo storico. */
    fun deleteSourceData(sourceId: String) {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            val keys = ArrayList<String>()
            db.rawQuery("SELECT key FROM spam_entries WHERE source_id=?", arrayOf(sourceId)).use { c ->
                while (c.moveToNext()) keys.add(c.getString(0))
            }
            db.execSQL(
                "INSERT INTO spam_history(key, source_id, label, category, first_seen, last_seen, retired_at, reason) " +
                    "SELECT key, source_id, label, category, first_seen, last_seen, ?, 'Eliminato dall\'utente' " +
                    "FROM spam_entries WHERE source_id=?",
                arrayOf(now, sourceId)
            )
            db.delete("spam_entries", "source_id=?", arrayOf(sourceId))
            removeOrphanLegacyKeys(db, keys, now)
            db.delete("source_state", "id=?", arrayOf(sourceId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun removeOrphanLegacyKeys(db: SQLiteDatabase, keys: List<String>, now: Long) {
        for (key in keys.distinct()) {
            var stillActive = false
            db.rawQuery(
                "SELECT 1 FROM spam_entries WHERE key=? AND status='active' " +
                    "AND (expires_at IS NULL OR expires_at > ?) LIMIT 1",
                arrayOf(key, now.toString())
            ).use { c -> if (c.moveToFirst()) stillActive = true }
            if (!stillActive) db.delete("spam", "key=?", arrayOf(key))
        }
    }

    /**
     * Retira le voci di una fonte non più presenti nell'ultimo elenco completo valido.
     * Restituisce il numero di voci ritirate. Preserva lo storico.
     */
    fun reconcileSource(sourceId: String, activeKeys: Set<String>, reason: String = "Non più segnalato") : Int {
        if (activeKeys.isEmpty()) return 0
        val keys = ArrayList<String>()
        readableDatabase.rawQuery(
            "SELECT key FROM spam_entries WHERE source_id=? AND status='active'",
            arrayOf(sourceId)
        ).use { c -> while (c.moveToNext()) keys.add(c.getString(0)) }
        val missing = keys.filter { it !in activeKeys }
        if (missing.isEmpty()) return 0
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            for (key in missing) {
                db.execSQL(
                    "INSERT INTO spam_history(key, source_id, label, category, first_seen, last_seen, retired_at, reason) " +
                        "SELECT key, source_id, label, category, first_seen, last_seen, ?, ? " +
                        "FROM spam_entries WHERE key=? AND source_id=?",
                    arrayOf(now.toString(), reason, key, sourceId)
                )
                db.execSQL(
                    "UPDATE spam_entries SET status='retired' WHERE key=? AND source_id=?",
                    arrayOf(key, sourceId)
                )
            }
            removeOrphanLegacyKeys(db, missing, now)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return missing.size
    }

    fun refreshSourceExpiry(sourceId: String, expiresAt: Long) {
        writableDatabase.execSQL("UPDATE spam_entries SET expires_at=?, last_seen=? WHERE source_id=? AND status='active'",
            arrayOf(expiresAt, System.currentTimeMillis(), sourceId))
    }

    fun getSourceState(id: String): SourceState? {
        readableDatabase.rawQuery(
            "SELECT name, last_success, last_error, last_count, etag, last_modified, url " +
                "FROM source_state WHERE id=?",
            arrayOf(id)
        ).use { c ->
            if (c.moveToFirst()) {
                return SourceState(
                    id, c.getString(0) ?: id, c.getLong(1), c.getString(2) ?: "",
                    c.getInt(3), c.getString(4) ?: "", c.getString(5) ?: "", c.getString(6) ?: ""
                )
            }
        }
        return null
    }

    fun saveSourceState(state: SourceState) {
        val cv = ContentValues().apply {
            put("id", state.id)
            put("name", state.name)
            put("last_success", state.lastSuccess)
            put("last_error", state.lastError)
            put("last_count", state.lastCount)
            put("etag", state.etag)
            put("last_modified", state.lastModified)
            put("url", state.url)
        }
        writableDatabase.insertWithOnConflict("source_state", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun sourceEntryCount(sourceId: String): Int {
        val now = System.currentTimeMillis()
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM spam_entries WHERE source_id=? AND status='active' " +
                "AND (expires_at IS NULL OR expires_at > ?)",
            arrayOf(sourceId, now.toString())
        ).use { c ->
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

    fun getCachedReputation(key: String): CachedReputation? {
        readableDatabase.rawQuery(
            "SELECT ts, expires_at, source_id, category, confidence, reports, config, status, label " +
                "FROM lookup_cache WHERE key=?",
            arrayOf(key)
        ).use { c ->
            if (!c.moveToFirst()) return null
            val ts = c.getLong(0)
            val expiresAt = if (c.isNull(1)) ts + 24L * 3600 * 1000 else c.getLong(1)
            val sourceId = if (c.isNull(2)) "cache" else c.getString(2) ?: "cache"
            val categoryName = if (c.isNull(3)) null else c.getString(3)
            val confidence = if (c.isNull(4)) 0.5f else c.getDouble(4).toFloat()
            val reports = if (c.isNull(5)) null else c.getInt(5)
            val config = if (c.isNull(6)) "" else c.getString(6) ?: ""
            val riskName = if (c.isNull(7)) null else c.getString(7)
            val label = if (c.isNull(8)) null else c.getString(8)
            val category = ReputationCategory.values().firstOrNull { it.name == categoryName }
                ?: ReputationCategory.UNKNOWN_NUMBER
            val risk = ReputationRisk.values().firstOrNull { it.name == riskName }
                ?: if (category == ReputationCategory.CONFIRMED_SPAM || category == ReputationCategory.SUSPECTED) {
                    ReputationRisk.PROBABLE_SPAM
                } else ReputationRisk.UNKNOWN
            val state = when {
                risk.order >= ReputationRisk.PROBABLE_SPAM.order -> ProviderState.CONFIRMED_SPAM
                risk == ReputationRisk.SUSPECTED -> ProviderState.SUSPECTED
                category == ReputationCategory.NO_REPORTS -> ProviderState.NO_REPORTS
                else -> ProviderState.UNKNOWN
            }
            val evidence = ProviderEvidence(
                sourceId = sourceId,
                sourceName = sourceId,
                state = state,
                label = label,
                category = category.title,
                reports = reports,
                confidence = confidence,
                timestamp = ts,
                expiresAt = expiresAt
            )
            val result = ReputationResult(
                number = key,
                category = category,
                risk = risk,
                sources = listOf(evidence),
                evidenceLabels = listOfNotNull(label),
                reports = reports,
                lastCheck = ts,
                confidence = confidence,
                fromCache = true
            )
            return CachedReputation(result, config, expiresAt)
        }
    }

    fun putReputationCache(
        key: String,
        result: com.spamfilter.app.data.reputation.ReputationResult,
        signature: String,
        expiresAt: Long
    ) {
        val cv = ContentValues().apply {
            put("key", key)
            put("spam", if (result.isSpam) 1 else 0)
            put("label", result.primaryReason)
            put("ts", result.lastCheck)
            put("expires_at", expiresAt)
            put("source_id", result.sources.firstOrNull()?.sourceId ?: "cache")
            put("category", result.category.name)
            put("confidence", result.confidence.toDouble())
            if (result.reports != null) put("reports", result.reports) else putNull("reports")
            put("config", signature)
            put("status", result.risk.name)
        }
        writableDatabase.insertWithOnConflict("lookup_cache", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun clearCache() {
        writableDatabase.delete("lookup_cache", null, null)
        OnlineLookup.clearMemoryCache()
    }

    fun insertSms(sender: String, name: String, reason: String?, ts: Long) {
        val stored = PhoneNumberNormalizer.canonicalKey(sender) ?: sender.trim()
        val cv = ContentValues().apply {
            put("sender", stored)
            put("name", name)
            put("reason", reason)
            put("ts", ts)
        }
        writableDatabase.insert("sms_events", null, cv)
    }

    fun smsStats(sinceTs: Long): Int {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM sms_events WHERE ts >= ?",
            arrayOf(sinceTs.toString())
        ).use { c -> return if (c.moveToFirst()) c.getInt(0) else 0 }
        return 0
    }

    fun clearSms() {
        writableDatabase.delete("sms_events", null, null)
    }

    fun clearCached(key: String) {
        writableDatabase.delete("lookup_cache", "key=?", arrayOf(key))
    }

    /**
     * Importa gli eventi degli ultimi 30 giorni dalla cronologia di sistema.
     * Normalizza i numeri e distingue risposta, persa, in uscita e rifiutata.
     * Evita duplicati entro 2 minuti per stesso numero e stesso esito.
     */
    fun importFromCallLog(context: Context) {
        if (context.checkSelfPermission(android.Manifest.permission.READ_CALL_LOG) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        val now = System.currentTimeMillis()
        val cutoff = readableDatabase.rawQuery("SELECT v FROM meta WHERE k='call_import_cutoff'", null).use {
            if (it.moveToFirst()) it.getString(0).toLongOrNull() ?: 0L else 0L
        }
        val retention = Prefs(context).autoCleanupDays
        val since = maxOf(now - 30L * 24 * 3600 * 1000, cutoff + 1,
            if (retention > 0) now - retention.toLong() * 24 * 3600 * 1000 else 0L)
        val dedupeWindowMs = 120_000L
        data class ExistingKey(val number: String, val outcome: String)
        val existing = HashMap<ExistingKey, MutableList<Long>>()
        readableDatabase.rawQuery(
            "SELECT number, outcome, ts FROM calls WHERE ts >= ?",
            arrayOf((since - dedupeWindowMs).toString())
        ).use { c ->
            while (c.moveToNext()) {
                val num = c.getString(0) ?: ""
                val outcome = c.getString(1) ?: ""
                existing.getOrPut(ExistingKey(num, outcome)) { ArrayList() }.add(c.getLong(2))
            }
        }
        val tombstones = HashSet<String>()
        readableDatabase.rawQuery("SELECT import_id FROM call_tombstones", null).use { c ->
            while (c.moveToNext()) c.getString(0)?.let { tombstones.add(it) }
        }
        val projection = arrayOf(
            android.provider.CallLog.Calls._ID,
            android.provider.CallLog.Calls.NUMBER,
            android.provider.CallLog.Calls.TYPE,
            android.provider.CallLog.Calls.DATE,
            android.provider.CallLog.Calls.CACHED_NAME
        )
        val uri = android.provider.CallLog.Calls.CONTENT_URI
        val sel = "${android.provider.CallLog.Calls.DATE}>=?"
        val selArgs = arrayOf(since.toString())
        val sort = "${android.provider.CallLog.Calls.DATE} DESC"
        val cursor = context.contentResolver.query(uri, projection, sel, selArgs, sort) ?: return
        cursor.use { c ->
            val idxId = c.getColumnIndexOrThrow(android.provider.CallLog.Calls._ID)
            val idxNum = c.getColumnIndexOrThrow(android.provider.CallLog.Calls.NUMBER)
            val idxType = c.getColumnIndexOrThrow(android.provider.CallLog.Calls.TYPE)
            val idxDate = c.getColumnIndexOrThrow(android.provider.CallLog.Calls.DATE)
            val idxName = c.getColumnIndexOrThrow(android.provider.CallLog.Calls.CACHED_NAME)
            data class Pending(
                val importId: String,
                val number: String,
                val name: String,
                val date: Long,
                val outcome: String
            )
            val toInsert = ArrayList<Pending>()
            val existingIds = HashSet<String>()
            readableDatabase.rawQuery(
                "SELECT import_id FROM calls WHERE import_id IS NOT NULL", null
            ).use { ec -> while (ec.moveToNext()) ec.getString(0)?.let { existingIds.add(it) } }
            while (c.moveToNext()) {
                val callId = c.getLong(idxId)
                val importId = "cal:$callId"
                if (importId in tombstones || importId in existingIds) continue
                val rawNumber = c.getString(idxNum) ?: continue
                if (rawNumber.isBlank()) continue
                val number = PhoneNumberNormalizer.canonicalKey(rawNumber) ?: rawNumber.trim()
                val date = c.getLong(idxDate)
                if (date < since) continue
                val outcome = when (c.getInt(idxType)) {
                    android.provider.CallLog.Calls.INCOMING_TYPE -> "answered"
                    android.provider.CallLog.Calls.MISSED_TYPE -> "missed"
                    android.provider.CallLog.Calls.OUTGOING_TYPE -> "outgoing"
                    android.provider.CallLog.Calls.REJECTED_TYPE,
                    android.provider.CallLog.Calls.BLOCKED_TYPE -> "blocked"
                    else -> "unknown"
                }
                // Reconcile one unlinked screening event with its corresponding system call.
                // Match only incoming events and avoid collapsing distinct calls.
                val deleted = readableDatabase.rawQuery(
                    "SELECT 1 FROM deleted_events WHERE number=? AND ts BETWEEN ? AND ? LIMIT 1",
                    arrayOf(number, (date - 10_000).toString(), (date + 10_000).toString())
                ).use { it.moveToFirst() }
                if (deleted) continue
                val key = ExistingKey(number, outcome)
                val name = c.getString(idxName) ?: ""
                toInsert.add(Pending(importId, number, name, date, outcome))
                existingIds.add(importId)
                existing.getOrPut(key) { ArrayList() }.add(date)
            }
            if (toInsert.isNotEmpty()) {
                val db = writableDatabase
                db.beginTransaction()
                try {
                    for (item in toInsert) {
                        if (item.outcome != "outgoing") {
                            val matchId = db.rawQuery(
                                "SELECT id FROM calls WHERE source='service' AND import_id IS NULL AND number=? AND ts BETWEEN ? AND ? ORDER BY ABS(ts-?), id LIMIT 1",
                                arrayOf(item.number, (item.date - 10_000).toString(), (item.date + 10_000).toString(), item.date.toString())
                            ).use { if (it.moveToFirst()) it.getLong(0) else null }
                            if (matchId != null) {
                                val linkage = ContentValues().apply {
                                    put("import_id", item.importId)
                                    put("actual_outcome", item.outcome)
                                }
                                db.updateWithOnConflict("calls", linkage, "id=? AND import_id IS NULL", arrayOf(matchId.toString()), SQLiteDatabase.CONFLICT_IGNORE)
                                continue
                            }
                        }
                        val cv = ContentValues().apply {
                            put("number", item.number)
                            put("name", item.name)
                            put("outcome", item.outcome)
                            put("reason", null as String?)
                            put("ts", item.date)
                            put("decision", defaultDecision(item.outcome))
                            put("import_id", item.importId)
                            put("source", "import")
                        }
                        db.insertWithOnConflict("calls", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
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
            "SELECT reason, COUNT(*) FROM calls WHERE ts >= ? AND outcome IN ('blocked','silenced') " +
                "AND reason IS NOT NULL GROUP BY reason ORDER BY COUNT(*) DESC",
            arrayOf(sinceTs.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(c.getString(0) to c.getInt(1))
        }
        return out
    }

    fun topBlockedNumbers(limit: Int, since: Long = 0): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        readableDatabase.rawQuery(
            "SELECT number, COUNT(*) FROM calls WHERE outcome IN ('blocked','silenced') " +
                "AND number != '' AND ts>=? AND source='service' GROUP BY number ORDER BY COUNT(*) DESC LIMIT ?",
            arrayOf(since.toString(), limit.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(c.getString(0) to c.getInt(1))
        }
        return out
    }

    fun hourlyBlockedCounts(since: Long): List<Pair<String, Int>> {
        val counts = IntArray(6)
        readableDatabase.rawQuery("SELECT CAST(strftime('%H',ts/1000,'unixepoch','localtime') AS INTEGER)/4, COUNT(*) FROM calls WHERE source='service' AND decision IN ('BLOCK','SILENCE') AND ts>=? GROUP BY 1",
            arrayOf(since.toString())).use { c -> while (c.moveToNext()) {
                val bucket = c.getInt(0)
                if (bucket in counts.indices) counts[bucket] = c.getInt(1)
            } }
        return counts.indices.map { "%02d–%02d".format(it * 4, (it + 1) * 4) to counts[it] }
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
            "SELECT ts FROM calls WHERE outcome IN ('blocked','silenced') AND ts >= ? AND ts < ?",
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
