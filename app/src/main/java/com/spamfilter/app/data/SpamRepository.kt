package com.spamfilter.app.data

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

data class SyncResult(val count: Int, val date: String, val sources: Int = 0)

object SpamRepository {
    private val cache = AtomicReference<HashMap<String, String>?>(null)

    // Fonti italiane gratuite e accessibili.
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
    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 13) SpamFilter/1.0"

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
     * Scarica il database italiano: feed aggiuntivo (se impostato),
     * forum CallFilter, Michiama (spam, sospetti, telemarketing) e WhoseNo.
     */
    suspend fun sync(context: Context, customUrl: String): Result<SyncResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val entries = LinkedHashMap<String, String>()
                var okSources = 0

                // Le fonti vengono scaricate in parallelo; il merge resta nell'ordine
                // di priorità originale, così le etichette più specifiche vincono.
                coroutineScope {
                    val customTask: Deferred<Pair<Boolean, Map<String, String>>> =
                        async(Dispatchers.IO) {
                            val m = LinkedHashMap<String, String>()
                            if (customUrl.isNotBlank()) {
                                try {
                                    fetchFeed(customUrl) { k, v -> if (!m.containsKey(k)) m[k] = v }
                                    true to m
                                } catch (_: Throwable) {
                                    false to m
                                }
                            } else {
                                false to m
                            }
                        }

                    val tasks = listOf(
                        async(Dispatchers.IO) { runSource { m -> fetchCallFilterForum(m); m.isNotEmpty() } },
                        async(Dispatchers.IO) { runSource { m -> fetchMichiama(m); m.isNotEmpty() } },
                        async(Dispatchers.IO) { runSource { m -> fetchWhoseno(m); m.isNotEmpty() } },
                        async(Dispatchers.IO) { runSource { m -> fetchHoCall(m) } },
                        async(Dispatchers.IO) { runSource { m -> fetchChiMiHaChiamato(m) } },
                        async(Dispatchers.IO) { runSource { m -> fetchBlocklistTelefonica(m) } },
                        async(Dispatchers.IO) { runSource { m -> fetchShopsicuro(m) } },
                        async(Dispatchers.IO) { runSource { m -> fetchOros42(m) } },
                        async(Dispatchers.IO) { runSource { m -> fetchDontobi(m) } },
                        async(Dispatchers.IO) { runSource { m -> fetchPezzaliguard(m) } },
                        async(Dispatchers.IO) { runSource { m -> fetchTeleph0ne(context, m) } }
                    )

                    val results = ArrayList<Pair<Boolean, Map<String, String>>>(tasks.size + 1)
                    results.add(customTask.await())
                    for (t in tasks) results.add(t.await())

                    for ((ok, sourceEntries) in results) {
                        if (ok) okSources++
                        for ((k, v) in sourceEntries) {
                            if (!entries.containsKey(k)) entries[k] = v
                        }
                    }
                }

                if (okSources == 0) error("Nessuna fonte raggiungibile")
                if (entries.isEmpty()) error("Nessun numero scaricato")

                Db.get(context).mergeSpam(entries)
                invalidate()
                val total = Db.get(context).spamCount()
                val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
                SyncResult(total, date, okSources)
            }
        }

    private inline fun runSource(
        block: (MutableMap<String, String>) -> Boolean
    ): Pair<Boolean, Map<String, String>> {
        val m = LinkedHashMap<String, String>()
        return try {
            val ok = block(m)
            ok to m
        } catch (_: Throwable) {
            false to m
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

    /**
     * Chi mi ha chiamato (chi-mi-ha-chiamato.it): sitemap dei numeri segnalati.
     * Per ogni numero legge i conteggi e aggiunge solo quelli con più segnalazioni negative.
     */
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

    /** Blocklist telefonica Italia (GitHub, CSV). */
    private fun fetchBlocklistTelefonica(out: MutableMap<String, String>): Boolean {
        val url = "https://raw.githubusercontent.com/thesqual87/blocklist-telefonica-italia/main/data/blocklist.csv"
        val text = httpGet(url, 15000)
        var ok = false
        for (line in text.lineSequence()) {
            val t = line.trim()
            if (t.isEmpty() || t.startsWith("numero,")) continue
            val parts = t.split(',')
            val number = parts.getOrNull(0)?.trim()?.trim('"') ?: continue
            val cat = parts.getOrNull(1)?.trim()?.trim('"') ?: "spam"
            if (addEntryToMap(out, number, "Blocklist Telefonica: $cat")) ok = true
        }
        return ok
    }

    /** NumeroSicuro / ShopSicuro: elenco pubblico dei numeri segnalati. */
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
            val nums = Regex("/numero/(\\d{8,15})").findAll(html).map { it.groupValues[1] }.distinct().toList()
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

    /** Oros42 phone-blacklist (internazionale), CSV number,label. */
    private fun fetchOros42(out: MutableMap<String, String>): Boolean {
        val text = httpGet("https://raw.githubusercontent.com/Oros42/phone-blacklist/master/blacklist.csv", 15000)
        var ok = false
        for (line in text.lineSequence()) {
            val t = line.trim()
            if (t.isEmpty() || t.startsWith('#')) continue
            val parts = t.split(',')
            val number = parts.getOrNull(0)?.trim() ?: continue
            val label = parts.getOrNull(1)?.trim() ?: "Oros42"
            if (addEntryToMap(out, number, "Oros42: $label")) ok = true
        }
        return ok
    }

    /** dontobi/SpamCalllist (export VCF). */
    private fun fetchDontobi(out: MutableMap<String, String>): Boolean {
        val text = httpGet("https://raw.githubusercontent.com/dontobi/SpamCalllist/main/export/nextcloud_export.vcf", 30000)
        var ok = false
        for (m in Regex("TEL[^:]*:(.+)", RegexOption.IGNORE_CASE).findAll(text)) {
            val number = m.groupValues[1].trim()
            if (addEntryToMap(out, number, "dontobi SpamCalllist")) ok = true
        }
        return ok
    }

    /** pezzaliapp/pezzaliguard (italia-spam.json). */
    private fun fetchPezzaliguard(out: MutableMap<String, String>): Boolean {
        val text = httpGet("https://raw.githubusercontent.com/pezzaliapp/pezzaliguard/main/italia-spam.json", 15000)
        // parse "number" and "label" pairs simply
        val re = Regex("\"number\"\\s*:\\s*(\\d+)\\s*,\\s*\"label\"\\s*:\\s*\"([^\"]*)\"")
        var ok = false
        for (m in re.findAll(text)) {
            val number = m.groupValues[1]
            val label = m.groupValues[2].ifBlank { "PezzaliGuard" }
            if (addEntryToMap(out, number, "PezzaliGuard: $label")) ok = true
        }
        return ok
    }

    /** rafgomindo/teleph0ne-spam-list (CSV number,severity,category). */
    private fun fetchTeleph0ne(context: Context, out: MutableMap<String, String>): Boolean {
        val text = httpGet("https://raw.githubusercontent.com/rafgomindo/teleph0ne-spam-list/main/spam_list.csv", 30000)
        var ok = false
        for (line in text.lineSequence()) {
            val t = line.trim()
            if (t.isEmpty() || t.startsWith("number,")) continue
            val parts = t.split(',')
            val number = parts.getOrNull(0)?.trim() ?: continue
            val category = parts.getOrNull(2)?.trim() ?: "spam"
            if (number.contains('*')) {
                try {
                    Db.get(context).addRule(number, "teleph0ne: $category", "black")
                } catch (_: Throwable) {
                }
                ok = true
            } else {
                if (addEntryToMap(out, number, "teleph0ne: $category")) ok = true
            }
        }
        return ok
    }

    /** Aggiunge un numero italiano valido (9-13 cifre) se non è già presente. */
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

    private fun fetchFeed(url: String, out: (String, String) -> Unit) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            conn.connect()
            val code = conn.responseCode
            if (code !in 200..299) error("HTTP $code")
            conn.inputStream.use { raw ->
                val bis = BufferedInputStream(raw)
                bis.mark(64)
                var c = bis.read()
                while (c != -1 && c.toChar().isWhitespace()) c = bis.read()
                bis.reset()
                if (c == '{'.code || c == '['.code) {
                    parseJson(bis, out)
                } else {
                    parseText(bis, out)
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun httpGet(
        url: String,
        timeoutMs: Int = 12000,
        headers: Map<String, String> = emptyMap()
    ): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            for ((k, v) in headers) setRequestProperty(k, v)
        }
        try {
            conn.connect()
            val code = conn.responseCode
            if (code !in 200..299) error("HTTP $code")
            return conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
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

    private fun parseText(input: InputStream, out: (String, String) -> Unit) {
        BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { r ->
            var line = r.readLine()
            while (line != null) {
                val t = line.trim()
                if (t.isNotEmpty() && !t.startsWith("#")) {
                    val number = t.substringBefore(',').trim()
                    val label = if (t.contains(',')) t.substringAfter(',').trim() else null
                    addEntry(out, number, label)
                }
                line = r.readLine()
            }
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
