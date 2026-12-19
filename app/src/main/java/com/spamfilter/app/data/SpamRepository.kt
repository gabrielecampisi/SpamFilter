package com.spamfilter.app.data

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

data class SyncResult(val count: Int, val date: String, val sources: Int = 0)

/** Definizione di una fonte di sincronizzazione. */
data class FeedSource(
    val id: String,
    val name: String,
    val description: String,
    val completeSnapshot: Boolean = false
)

data class SourceSyncOutcome(
    val id: String,
    val ok: Boolean,
    val imported: Int,
    val retired: Int = 0,
    val notModified: Boolean = false,
    val error: String? = null
)

object SpamRepository {
    private val syncMutex = Mutex()
    private val currentSource = ThreadLocal<String>()
    private val cache = AtomicReference<HashMap<String, String>?>(null)

    const val CUSTOM_SOURCE = "custom"
    private const val FORUM_URL =
        "https://forum.callfilter.app/threads/elenco-numeri-telefonici-di-chiamate-indesiderate-spam.501/"
    private const val WHOSENO_URL = "https://www.whoseno.com/whose-number-is-this-italy?lang=it"
    private val HOCALL_URLS = listOf(
        "https://www.hocall.com/it/it/numeri-piu-segnalati",
        "https://www.hocall.com/it/it/tendenze/nuovi-numeri-spam",
        "https://www.hocall.com/it/it/tendenze/in-crescita",
        "https://www.hocall.com/it/it/tendenze/oggi"
    )
    private const val CMHC_SITEMAP = "https://chi-mi-ha-chiamato.it/sitemaps/numeri-1.xml"
    private const val CMHC_MAX_PAGES = 150
    private val MICHILISTS = listOf(
        "numeri-spam" to "Michiama: spam",
        "numeri-sospetti" to "Michiama: sospetto",
        "telemarketing" to "Michiama: telemarketing"
    )
    private const val MAX_PAGES = 80
    private const val MAX_FEED_BYTES = 6 * 1024 * 1024
    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 13) SpamFilter/1.0"

    /** Elenco delle fonti mostrato nelle impostazioni. */
    fun sources(prefs: Prefs): List<FeedSource> {
        val out = ArrayList<FeedSource>()
        if (prefs.dbUrl.isNotBlank()) {
            out.add(FeedSource(CUSTOM_SOURCE, "Feed aggiuntivo", prefs.dbUrl, completeSnapshot = false))
        }
        out.add(FeedSource("callfilter_forum", "CallFilter forum", "Elenco numeri spam dal forum CallFilter"))
        out.add(FeedSource("michiama", "Michiama", "Numeri spam, sospetti e telemarketing"))
        out.add(FeedSource("whoseno", "WhoseNo", "Elenco numeri segnalati per l'Italia"))
        out.add(FeedSource("hocall", "HoCall", "Pagine pubbliche dei numeri più segnalati"))
        out.add(FeedSource("cmhc", "Chi mi ha chiamato", "Sitemap dei numeri segnalati con più negative che positive"))
        out.add(FeedSource("blocklist_telefonica", "Blocklist Telefonica Italia", "CSV pubblico su GitHub", completeSnapshot = true))
        out.add(FeedSource("shopsicuro", "NumeroSicuro", "Elenco pubblico numeri spam"))
        out.add(FeedSource("oros42", "Oros42 phone-blacklist", "CSV pubblico su GitHub (internazionale)", completeSnapshot = true))
        out.add(FeedSource("dontobi", "dontobi SpamCalllist", "VCF pubblico su GitHub", completeSnapshot = true))
        out.add(FeedSource("pezzaliguard", "PezzaliGuard", "JSON pubblico su GitHub", completeSnapshot = true))
        out.add(FeedSource("teleph0ne", "teleph0ne spam list", "CSV pubblico su GitHub", completeSnapshot = true))
        return out
    }

    fun invalidate() {
        cache.set(null)
    }

    /** Restituisce l'etichetta dello spam se il numero è nel database, altrimenti null. */
    fun lookup(context: Context, number: String): String? {
        val key = Rules.keyFor(number) ?: return null
        var map = cache.get()
        if (map == null) {
            val loaded = HashMap<String, String>()
            Db.get(context).readSpam { k, v -> loaded[k] = v }
            cache.set(loaded)
            map = loaded
        }
        return map[key]
    }

    /**
     * Scarica tutte le fonti attive. Usa WorkManager per l'avvio manuale;
     * questa funzione resta il motore eseguito in background dal worker.
     * Un fallimento parziale non elimina i dati già presenti.
     */
    suspend fun sync(
        context: Context,
        customUrl: String,
        onlySourceId: String? = null,
        onProgress: suspend (String) -> Unit = {},
        onSourceFinished: (SourceSyncOutcome) -> Unit = {}
    ): Result<SyncResult> = syncMutex.withLock { withContext(Dispatchers.IO) {
        runCatching {
            val prefs = Prefs(context)
            val all = sources(prefs)
            val selected = all.filter { src ->
                (onlySourceId == null || src.id == onlySourceId) &&
                    prefs.isSourceEnabled(src.id)
            }
            if (selected.isEmpty()) error("Nessuna fonte attiva")
            val db = Db.get(context)
            var okSources = 0
            var failures = 0
            var totalImported = 0
            val errors = ArrayList<String>()

            selected.forEach { DownloadMonitor.queue("feed:${it.id}", it.name) }
            val slots = Semaphore(4)
            val outcomes = try { coroutineScope {
                selected.map { src ->
                    async {
                        slots.withPermit {
                            currentCoroutineContext().ensureActive()
                            onProgress(src.name)
                            val id = "feed:${src.id}"
                            DownloadMonitor.progress(id)
                            currentSource.set(id)
                            try {
                                syncOne(context, src, customUrl, db).also { result ->
                                    DownloadMonitor.finish(id, result.ok, result.error)
                                    onSourceFinished(result)
                                }
                            } catch (e: CancellationException) {
                                DownloadMonitor.finish(id, false, "Annullato")
                                throw e
                            } finally { currentSource.remove() }
                        }
                    }
                }.map { it.await() }
            }
            } catch (e: Exception) {
                DownloadMonitor.failPending(selected.map { "feed:${it.id}" },
                    if (e is CancellationException) "Annullato" else "Aggiornamento interrotto")
                throw e
            }
            for (outcome in outcomes) {
                if (outcome.ok) {
                    okSources++
                    totalImported += outcome.imported
                } else {
                    failures++
                    errors.add("${outcome.id}: ${outcome.error ?: "errore"}")
                }
            }

            invalidate()
            if (okSources == 0 && failures > 0) error(errors.joinToString("; ").take(300))
            if (okSources == 0) error("Nessun numero scaricato")
            val total = db.spamCount()
            val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
            prefs.dbCount = total
            prefs.dbUpdatedAt = date
            val partialNote = if (failures > 0) " (${failures} fonti non raggiungibili)" else ""
            SyncResult(total, date + partialNote, okSources)
        }.also { it.exceptionOrNull()?.let { e -> if (e is CancellationException) throw e } }
    } }

    suspend fun syncSource(context: Context, sourceId: String): Result<SyncResult> =
        sync(context, Prefs(context).dbUrl, sourceId)

    private suspend fun syncOne(
        context: Context,
        src: FeedSource,
        customUrl: String,
        db: Db
    ): SourceSyncOutcome {
        val prefs = Prefs(context)
        val started = System.currentTimeMillis()
        val entries = LinkedHashMap<String, String>()
        val prev = db.getSourceState(src.id)
        return try {
            var notModified = false
            var etag = ""
            var lastModified = ""
            when (src.id) {
                CUSTOM_SOURCE -> {
                    val url = customUrl.trim().ifEmpty { prefs.dbUrl.trim() }
                    val res = httpGetRaw(
                        url,
                        headers = buildMap {
                            if (prev?.url == url && !prev.etag.isBlank()) put("If-None-Match", prev!!.etag)
                            if (prev?.url == url && !prev.lastModified.isBlank()) put("If-Modified-Since", prev!!.lastModified)
                        }
                    )
                    etag = res.etag
                    lastModified = res.lastModified
                    if (res.code == 304) {
                        notModified = true
                    } else if (res.code !in 200..299) {
                        throw IllegalStateException("HTTP ${res.code}")
                    } else {
                        val bytes = res.body ?: ByteArray(0)
                        if (bytes.size > MAX_FEED_BYTES) throw IllegalStateException("File troppo grande")
                        parseFeedBytes(bytes, "Feed aggiuntivo") { k, v -> if (!entries.containsKey(k)) entries[k] = v }
                    }
                }
                "callfilter_forum" -> fetchCallFilterForum(entries)
                "michiama" -> fetchMichiama(entries)
                "whoseno" -> fetchWhoseno(entries)
                "hocall" -> if (!fetchHoCall(entries)) throw IllegalStateException("Non raggiungibile")
                "cmhc" -> if (!fetchChiMiHaChiamato(entries)) throw IllegalStateException("Non raggiungibile")
                "blocklist_telefonica" -> fetchBlocklistTelefonica(entries)
                "shopsicuro" -> if (!fetchShopsicuro(entries)) throw IllegalStateException("Non raggiungibile")
                "oros42" -> fetchOros42(entries)
                "dontobi" -> fetchDontobi(entries)
                "pezzaliguard" -> fetchPezzaliguard(entries)
                "teleph0ne" -> fetchTeleph0ne(context, entries)
                else -> throw IllegalArgumentException("Fonte sconosciuta")
            }
            currentCoroutineContext().ensureActive()
            if (!notModified && entries.isEmpty()) throw IllegalStateException("Nessun numero valido")
            if (!notModified) {
                db.mergeSpam(
                    entries = entries,
                    source = src.id,
                    origin = "sync",
                    confidence = if (src.completeSnapshot) 0.75 else 0.6,
                    expiresAt = System.currentTimeMillis() + 30L * 24 * 3600 * 1000
                )
                if (src.completeSnapshot) {
                    db.reconcileSource(src.id, entries.keys)
                }
            }
            if (notModified) db.refreshSourceExpiry(src.id, System.currentTimeMillis() + 30L * 24 * 3600 * 1000)
            val countNow = db.sourceEntryCount(src.id)
            db.saveSourceState(
                SourceState(
                    id = src.id,
                    name = src.name,
                    lastSuccess = System.currentTimeMillis(),
                    lastError = "",
                    lastCount = countNow,
                    etag = etag.ifEmpty { prev?.etag ?: "" },
                    lastModified = lastModified.ifEmpty { prev?.lastModified ?: "" },
                    url = if (src.id == CUSTOM_SOURCE) customUrl else ""
                )
            )
            SourceSyncOutcome(src.id, true, entries.size, notModified = notModified)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val msg = (e.message ?: "Errore sconosciuto").take(160)
            db.saveSourceState(
                SourceState(
                    id = src.id,
                    name = src.name,
                    lastSuccess = prev?.lastSuccess ?: 0L,
                    lastError = msg,
                    lastCount = prev?.lastCount ?: db.sourceEntryCount(src.id),
                    etag = prev?.etag ?: "",
                    lastModified = prev?.lastModified ?: "",
                    url = if (src.id == CUSTOM_SOURCE) customUrl else ""
                )
            )
            SourceSyncOutcome(src.id, false, 0, error = msg)
        }
    }

    // ---------- Fonti ----------

    private fun fetchCallFilterForum(out: MutableMap<String, String>) {
        val html = httpGet(FORUM_URL)
        val re = Regex("""(?:\+39|0039)[\s.\-]?\d[\d\s.\-]{7,14}\d""")
        for (m in re.findAll(html)) {
            addItalian(out, m.value, "CallFilter forum")
        }
    }

    private fun fetchMichiama(out: MutableMap<String, String>) {
        val linkRe = Regex("""michiama\.it/phone/(\d{8,13})""")
        var fetched = false
        for ((path, label) in MICHILISTS) {
            var page = 1
            var emptyPages = 0
            while (page <= MAX_PAGES) {
                val url = "https://michiama.it/$path" + if (page > 1) "?page=$page" else ""
                val html = try {
                    httpGet(url, 10000)
                } catch (_: Throwable) {
                    break
                }
                fetched = true
                val numbers = linkRe.findAll(html).map { it.groupValues[1] }.toList()
                if (numbers.isEmpty()) break
                var added = 0
                for (d in numbers) {
                    if (addItalian(out, d, label)) added++
                }
                if (added == 0) {
                    emptyPages++
                    if (emptyPages >= 2) break
                } else {
                    emptyPages = 0
                }
                page++
            }
        }
        if (!fetched) throw IllegalStateException("Non raggiungibile")
    }

    private fun fetchWhoseno(out: MutableMap<String, String>) {
        val html = httpGet(WHOSENO_URL)
        val re = Regex("""/it/(\+?\d{8,13})""")
        for (m in re.findAll(html)) {
            addItalian(out, m.groupValues[1], "WhoseNo")
        }
    }

    /** HoCall (ex ChiTiHaChiamato): pagine pubbliche dei numeri più segnalati/spam. */
    private fun fetchHoCall(out: MutableMap<String, String>): Boolean {
        val re = Regex("""/it/numero/(\d{8,13})""")
        var ok = false
        for (url in HOCALL_URLS) {
            try {
                val html = httpGet(url, 15000)
                ok = true
                for (m in re.findAll(html)) addItalian(out, m.groupValues[1], "HoCall")
            } catch (_: Throwable) {
            }
        }
        return ok
    }

    private fun fetchChiMiHaChiamato(out: MutableMap<String, String>): Boolean {
        val xml = httpGet(CMHC_SITEMAP, 15000)
        val urls = Regex("""<loc>([^<]+/numero/(\d{8,13}))</loc>""").findAll(xml)
            .map { it.groupValues[2] }
            .distinct()
            .take(CMHC_MAX_PAGES)
            .toList()
        if (urls.isEmpty()) return false

        val countsRe = Regex("""(\d+)\s+truffa,\s*(\d+)\s+telemarketing,\s*(\d+)\s+affidabile""")
        val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
        try {
            val futures = urls.map { number ->
                pool.submit<Boolean> {
                    try {
                        val html = httpGet("https://chi-mi-ha-chiamato.it/numero/$number", 10000)
                        val m = countsRe.find(html)
                        if (m != null) {
                            val truffa = m.groupValues[1].toIntOrNull() ?: 0
                            val tele = m.groupValues[2].toIntOrNull() ?: 0
                            val ok = m.groupValues[3].toIntOrNull() ?: 0
                            if (truffa + tele > ok && truffa + tele > 0) {
                                synchronized(out) {
                                    if (!out.containsKey(Rules.keyFor(number))) {
                                        out[Rules.keyFor(number)!!] = "Chi mi ha chiamato"
                                    }
                                }
                            }
                        }
                        true
                    } catch (_: Throwable) {
                        false
                    }
                }
            }
            var ok = false
            for (f in futures) {
                try {
                    if (f.get(15, java.util.concurrent.TimeUnit.SECONDS)) ok = true
                } catch (_: Throwable) {
                }
            }
            return ok
        } finally {
            pool.shutdownNow()
        }
    }

    private fun fetchBlocklistTelefonica(out: MutableMap<String, String>) {
        val url = "https://raw.githubusercontent.com/thesqual87/blocklist-telefonica-italia/main/data/blocklist.csv"
        val rows = CsvParser.parse(httpGet(url, 15000), maxRows = 200_000)
        for (row in rows) {
            val number = row.getOrNull(0)?.trim() ?: continue
            if (number.equals("numero", true)) continue
            val cat = row.getOrNull(1)?.trim()?.ifEmpty { "spam" } ?: "spam"
            if (addEntryToMap(out, number, "Blocklist Telefonica: $cat")) Unit
        }
    }

    private fun fetchShopsicuro(out: MutableMap<String, String>): Boolean {
        var ok = false
        var page = 1
        var emptyPages = 0
        while (page <= 200) {
            val html = try {
                httpGet("https://www.shopsicuro.it/numeri-spam?page=$page", 15000)
            } catch (_: Throwable) {
                break
            }
            val nums = Regex("""/numero/(\d{8,15})""").findAll(html).map { it.groupValues[1] }.distinct().toList()
            if (nums.isEmpty()) break
            var added = 0
            for (n in nums) {
                if (addEntryToMap(out, "+$n", "NumeroSicuro")) added++
            }
            if (added == 0) {
                emptyPages++
                if (emptyPages >= 2) break
            } else {
                emptyPages = 0
            }
            ok = true
            page++
        }
        return ok
    }

    private fun addEntryToMap(out: MutableMap<String, String>, number: String?, label: String?): Boolean {
        val key = Rules.keyFor(number ?: return false) ?: return false
        if (key.length < 5) return false
        if (!out.containsKey(key)) {
            out[key] = label?.trim()?.take(60)?.ifEmpty { null } ?: "Spam"
            return true
        }
        return false
    }

    private fun fetchOros42(out: MutableMap<String, String>) {
        val rows = CsvParser.parse(
            httpGet("https://raw.githubusercontent.com/Oros42/phone-blacklist/master/blacklist.csv", 15000),
            maxRows = 200_000
        )
        for (row in rows) {
            val number = row.getOrNull(0)?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("#") } ?: continue
            val label = row.getOrNull(1)?.trim()?.ifEmpty { null } ?: "Oros42"
            addEntryToMap(out, number, label)
        }
    }

    private fun fetchDontobi(out: MutableMap<String, String>) {
        val text = httpGet("https://raw.githubusercontent.com/dontobi/SpamCalllist/main/export/nextcloud_export.vcf", 30000)
        for (m in Regex("TEL[^:]*:(.+)", RegexOption.IGNORE_CASE).findAll(text)) {
            addEntryToMap(out, m.groupValues[1].trim(), "dontobi SpamCalllist")
        }
    }

    private fun fetchPezzaliguard(out: MutableMap<String, String>) {
        val text = httpGet("https://raw.githubusercontent.com/pezzaliapp/pezzaliguard/main/italia-spam.json", 15000)
        val re = Regex("\"number\"\\s*:\\s*(\\d+)\\s*,\\s*\"label\"\\s*:\\s*\"([^\"]*)\"")
        for (m in re.findAll(text)) {
            val number = m.groupValues[1]
            val label = m.groupValues[2].ifBlank { "PezzaliGuard" }
            addEntryToMap(out, number, "PezzaliGuard: $label")
        }
    }

    private fun fetchTeleph0ne(context: Context, out: MutableMap<String, String>) {
        val rows = CsvParser.parse(
            httpGet("https://raw.githubusercontent.com/rafgomindo/teleph0ne-spam-list/main/spam_list.csv", 30000),
            maxRows = 200_000
        )
        for (row in rows) {
            val number = row.getOrNull(0)?.trim() ?: continue
            if (number.equals("number", true)) continue
            val category = row.getOrNull(2)?.trim()?.ifEmpty { "spam" } ?: "spam"
            // Le regole remote non devono mai sovrascrivere le liste personali.
            if (!number.contains('*')) addEntryToMap(out, number, "teleph0ne: $category")
        }
    }

    private fun addItalian(out: MutableMap<String, String>, raw: String?, label: String): Boolean {
        val d = Rules.digits(raw ?: return false)
        if (d.length < 9 || d.length > 13) return false
        val key = Rules.keyFor(d) ?: return false
        if (key.length < 5) return false
        if (!out.containsKey(key)) {
            out[key] = label
            return true
        }
        return false
    }

    // ---------- Feed generico (testo o JSON) ----------

    private fun parseFeedBytes(bytes: ByteArray, defaultLabel: String, out: (String, String) -> Unit) {
        val bis = BufferedInputStream(ByteArrayInputStream(bytes))
        bis.mark(64)
        var c = bis.read()
        while (c != -1 && c.toChar().isWhitespace()) c = bis.read()
        bis.reset()
        if (c == '{'.code || c == '['.code) {
            parseJson(bis, out)
        } else {
            parseText(bis, defaultLabel, out)
        }
    }

    private data class RawResponse(
        val code: Int,
        val body: ByteArray?,
        val etag: String,
        val lastModified: String
    )

    private fun httpGetRaw(url: String, headers: Map<String, String> = emptyMap()): RawResponse {
        val parsed = URL(url)
        if (!parsed.protocol.equals("https", ignoreCase = true)) error("Solo HTTPS")
        val conn = (parsed.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", USER_AGENT)
            for ((k, v) in headers) setRequestProperty(k, v)
        }
        try {
            conn.connect()
            var code = conn.responseCode
            var redirects = 0
            while (code in 300..399 && redirects < 3) {
                val location = conn.getHeaderField("Location") ?: break
                val next = URL(parsed, location)
                if (!next.protocol.equals("https", ignoreCase = true)) error("Redirect non sicuro")
                conn.disconnect()
                val hop = (next.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 30000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", USER_AGENT)
                    for ((k, v) in headers) setRequestProperty(k, v)
                }
                hop.connect()
                code = hop.responseCode
                redirects++
                if (code in 300..399) continue
                return readRaw(hop, code)
            }
            return readRaw(conn, code)
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun readRaw(conn: HttpURLConnection, code: Int): RawResponse {
        val etag = conn.getHeaderField("ETag") ?: ""
        val lastModified = conn.getHeaderField("Last-Modified") ?: ""
        if (code == 304) return RawResponse(code, null, etag, lastModified)
        if (code !in 200..299) return RawResponse(code, null, etag, lastModified)
        val input = conn.inputStream
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        val expected = conn.contentLengthLong
        currentSource.get()?.let { DownloadMonitor.progress(it, 0, expected) }
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            currentSource.get()?.let { DownloadMonitor.progress(it, total.toLong(), expected) }
            if (total > MAX_FEED_BYTES + 1) error("Risposta troppo grande")
            out.write(buf, 0, n)
        }
        input.close()
        return RawResponse(code, out.toByteArray(), etag, lastModified)
    }

    private fun httpGet(
        url: String,
        timeoutMs: Int = 12000,
        headers: Map<String, String> = emptyMap()
    ): String {
        val parsed = URL(url)
        if (!parsed.protocol.equals("https", ignoreCase = true)) error("Solo HTTPS")
        val conn = (parsed.openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", USER_AGENT)
            for ((k, v) in headers) setRequestProperty(k, v)
        }
        try {
            conn.connect()
            val code = conn.responseCode
            if (code !in 200..299) error("HTTP $code")
            return conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                val expected = conn.contentLengthLong
                currentSource.get()?.let { DownloadMonitor.progress(it, 0, expected) }
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    currentSource.get()?.let { DownloadMonitor.progress(it, total.toLong(), expected) }
                    if (total > MAX_FEED_BYTES) error("Risposta troppo grande")
                    out.write(buf, 0, n)
                }
                out.toString(Charsets.UTF_8.name())
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun addEntry(out: (String, String) -> Unit, number: String?, label: String?) {
        val key = Rules.keyFor(number ?: return) ?: return
        if (key.length < 5) return
        val l = label?.trim()?.take(60)?.ifEmpty { null } ?: "Spam"
        out(key, l)
    }

    private fun parseText(input: InputStream, defaultLabel: String, out: (String, String) -> Unit) {
        val text = BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { it.readText() }
        val rows = CsvParser.parse(text, maxRows = 200_000)
        for (row in rows) {
            val number = row.getOrNull(0)?.trim().orEmpty()
            if (number.isEmpty() || number.startsWith("#") || number.none { it.isDigit() }) continue
            val label = row.drop(1).joinToString(",").trim().ifEmpty { defaultLabel }
            addEntry(out, number, label)
        }
    }

    private fun parseJson(input: InputStream, out: (String, String) -> Unit) {
        JsonReader(InputStreamReader(input, Charsets.UTF_8)).use { r ->
            when (r.peek()) {
                JsonToken.BEGIN_OBJECT -> {
                    r.beginObject()
                    while (r.hasNext()) {
                        when (r.nextName()) {
                            "numbers" -> readNumberArray(r, out)
                            else -> r.skipValue()
                        }
                    }
                    r.endObject()
                }
                JsonToken.BEGIN_ARRAY -> readNumberArray(r, out)
                else -> Unit
            }
        }
    }

    private fun readScalar(r: JsonReader): String? {
        return when (r.peek()) {
            JsonToken.STRING, JsonToken.NUMBER -> r.nextString()
            else -> {
                r.skipValue()
                null
            }
        }
    }

    private fun readNumberArray(r: JsonReader, out: (String, String) -> Unit) {
        if (r.peek() != JsonToken.BEGIN_ARRAY) {
            r.skipValue()
            return
        }
        r.beginArray()
        while (r.hasNext()) {
            when (r.peek()) {
                JsonToken.BEGIN_OBJECT -> {
                    r.beginObject()
                    var number: String? = null
                    var label: String? = null
                    while (r.hasNext()) {
                        when (r.nextName()) {
                            "number" -> number = readScalar(r)
                            "tag" -> if (label == null) label = readScalar(r) else r.skipValue()
                            "type" -> if (label == null) label = readScalar(r) else r.skipValue()
                            "description" -> if (label == null) label = readScalar(r) else r.skipValue()
                            else -> r.skipValue()
                        }
                    }
                    r.endObject()
                    addEntry(out, number, label)
                }
                JsonToken.STRING -> addEntry(out, r.nextString(), null)
                else -> r.skipValue()
            }
        }
        r.endArray()
    }
}
