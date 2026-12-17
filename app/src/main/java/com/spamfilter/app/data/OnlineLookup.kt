package com.spamfilter.app.data

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class ServiceTestResult(
    val name: String,
    val ok: Boolean?,
    val detail: String
)

enum class OnlineService(val id: String, val title: String) {
    QUIETTO("quietto", "Quietto"),
    PHONEBLOCK("phoneblock", "PhoneBlock"),
    TELLOWS("tellows", "Tellows"),
    SHOULD_I_ANSWER("shouldianswer", "Should I Answer"),
    IPQUALITYSCORE("ipqs", "IPQualityScore"),
    TWILIO("twilio", "Twilio/Nomorobo"),
    CAPTAINVERIFY("captainverify", "CaptainVerify"),
    NUMEROSICURO("numerosicuro", "NumeroSicuro"),
    CALLFILTER("callfilter", "CallFilter");

    companion object {
        val defaultOrder: List<OnlineService> = listOf(
            QUIETTO, PHONEBLOCK, TELLOWS, SHOULD_I_ANSWER,
            IPQUALITYSCORE, TWILIO, CAPTAINVERIFY, NUMEROSICURO, CALLFILTER
        )

        fun fromId(id: String): OnlineService? =
            values().firstOrNull { it.id == id.trim() }
    }
}

/**
 * Controllo online dei numeri sconosciuti con Quietto (Italia) e PhoneBlock.
 * I risultati vengono salvati in cache (memoria + database) per evitare
 * richieste ripetute e rispettare il limite mensile di Quietto.
 */
object OnlineLookup {
    private const val CACHE_MS = 7L * 24 * 3600 * 1000
    private const val HTTP_TIMEOUT_MS = 1500
    private const val QUIETTO_MONTHLY_LIMIT = 950

    private val memCache = ConcurrentHashMap<String, Pair<Boolean, String?>>()
    // Pool invece di un singolo thread: se una richiesta va in timeout durante una
    // chiamata, il thread bloccato non mette in coda le verifiche successive.
    private val executor = Executors.newCachedThreadPool { r ->
        Thread(r, "online-lookup").apply { isDaemon = true }
    }

    private data class Verdict(val spam: Boolean, val label: String?)

    /** Esegue la ricerca con un tempo massimo, adatta a CallScreeningService. */
    fun lookupBlocking(context: Context, number: String, prefs: Prefs, timeoutMs: Long = 3000): String? {
        val app = context.applicationContext
        val future = executor.submit<String?> { lookup(app, number, prefs) }
        return try {
            future.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: Throwable) {
            future.cancel(true)
            null
        }
    }

    fun lookup(context: Context, number: String, prefs: Prefs): String? {
        if (!prefs.onlineLookup) return null
        val key = Rules.keyFor(number) ?: return null
        val e164 = toE164(number) ?: return null

        val mem = memCache[key]
        if (mem != null) return if (mem.first) mem.second ?: "Spam online" else null

        val db = Db.get(context)
        val cached = db.getCached(key)
        if (cached != null && System.currentTimeMillis() - cached.ts < CACHE_MS) {
            memCache[key] = Pair(cached.spam, cached.label)
            return if (cached.spam) cached.label ?: "Spam online" else null
        }

        for (service in prefs.serviceOrder) {
            if (!prefs.isServiceEnabled(service)) continue
            val spamLabel = when (service) {
                OnlineService.QUIETTO -> {
                    // Solo se c'è la chiave API e il limite mensile non è raggiunto.
                    val qKey = prefs.quiettoKey.trim()
                    if (qKey.isNotEmpty() && quiettoAvailable(prefs)) {
                        val res = quietto(e164, qKey)
                        if (res != null) prefs.quiettoCount = prefs.quiettoCount + 1
                        saveVerdict(db, key, res, "Quietto")
                    } else null
                }
                OnlineService.PHONEBLOCK ->
                    saveVerdict(db, key, phoneblock(e164, prefs.phoneblockToken.trim()), "PhoneBlock")
                OnlineService.TELLOWS ->
                    saveVerdict(db, key, tellows(e164), "Tellows")
                OnlineService.SHOULD_I_ANSWER ->
                    saveVerdict(db, key, chiStaChiamando(e164), "Chi sta chiamando")
                OnlineService.IPQUALITYSCORE -> {
                    val ipqsK = prefs.ipqsKey.trim()
                    if (ipqsK.isNotEmpty()) {
                        saveVerdict(db, key, ipqualityscore(e164, ipqsK), "IPQualityScore")
                    } else null
                }
                OnlineService.TWILIO -> {
                    val twSid = prefs.twilioSid.trim()
                    val twTok = prefs.twilioToken.trim()
                    if (twSid.isNotEmpty() && twTok.isNotEmpty()) {
                        saveVerdict(db, key, twilioNomorobo(e164, twSid, twTok), "Twilio/Nomorobo")
                    } else null
                }
                OnlineService.CAPTAINVERIFY -> {
                    val capK = prefs.captainKey.trim()
                    if (capK.isNotEmpty()) {
                        saveVerdict(db, key, captainverify(e164, capK), "CaptainVerify")
                    } else null
                }
                OnlineService.NUMEROSICURO ->
                    saveVerdict(db, key, shopsicuro(e164), "NumeroSicuro")
                OnlineService.CALLFILTER ->
                    saveVerdict(db, key, callfilter(e164, prefs.callfilterKey), "CallFilter")
            }
            if (spamLabel != null) return spamLabel
        }
        return null
    }

    /** Salva il verdetto in cache e restituisce l'etichetta solo se è spam.
     *  Se un servizio segnala spam, salva anche il numero nel database locale,
     *  così le chiamate successive non richiedono più il controllo online. */
    private fun saveVerdict(db: Db, key: String, res: Verdict?, fallbackLabel: String): String? {
        if (res == null) return null
        db.putCached(key, res.spam, res.label)
        memCache[key] = Pair(res.spam, res.label)
        if (res.spam) {
            val label = res.label ?: fallbackLabel
            db.mergeSpam(mapOf(key to label))
            SpamRepository.invalidate()
        }
        return if (res.spam) res.label ?: fallbackLabel else null
    }

    /**
     * Verifica la raggiungibilità dei servizi online e la validità delle credenziali
     * inserite, usando un numero di prova. Va chiamata da un thread di background.
     */
    fun testServices(
        prefs: Prefs,
        quiettoKey: String,
        phoneblockToken: String,
        ipqsKey: String,
        twilioSid: String,
        twilioToken: String,
        captainKey: String
    ): List<ServiceTestResult> {
        val testNumber = "+393331234567"
        val out = ArrayList<ServiceTestResult>()
        val qKey = Prefs.cleanKey(quiettoKey)
        val pbToken = Prefs.cleanKey(phoneblockToken)
        val ipqs = Prefs.cleanKey(ipqsKey)
        val sid = Prefs.cleanKey(twilioSid)
        val tok = Prefs.cleanKey(twilioToken)
        val cap = Prefs.cleanKey(captainKey)

        for (svc in prefs.serviceOrder) {
            if (!prefs.isServiceEnabled(svc)) {
                out.add(ServiceTestResult(svc.title, null, "Disabilitato"))
                continue
            }
            val result = when (svc) {
                OnlineService.QUIETTO -> {
                    if (qKey.isEmpty()) {
                        ServiceTestResult(svc.title, null, "API key non inserita")
                    } else {
                        val ok = quietto(testNumber, qKey) != null
                        ServiceTestResult(
                            svc.title, ok,
                            if (ok) "Chiave valida, servizio raggiungibile"
                            else "Chiave non valida o servizio non raggiungibile"
                        )
                    }
                }
                OnlineService.PHONEBLOCK -> {
                    val ok = phoneblock(testNumber, pbToken) != null
                    ServiceTestResult(
                        svc.title, ok,
                        when {
                            !ok -> "Servizio non raggiungibile o token non valido"
                            pbToken.isEmpty() -> "Servizio raggiungibile (senza token)"
                            else -> "Token accettato, servizio raggiungibile"
                        }
                    )
                }
                OnlineService.TELLOWS -> {
                    val ok = tellows(testNumber) != null
                    ServiceTestResult(
                        svc.title, ok,
                        if (ok) "Servizio raggiungibile" else "Servizio non raggiungibile"
                    )
                }
                OnlineService.SHOULD_I_ANSWER -> {
                    val ok = chiStaChiamando(testNumber) != null
                    ServiceTestResult(
                        svc.title, ok,
                        if (ok) "Servizio raggiungibile (Chi sta chiamando)"
                        else "Servizio non raggiungibile"
                    )
                }
                OnlineService.IPQUALITYSCORE -> {
                    if (ipqs.isEmpty()) {
                        ServiceTestResult(svc.title, null, "Chiave non inserita")
                    } else {
                        val body = try {
                            httpGet(
                                "https://www.ipqualityscore.com/api/json/phone/" +
                                    URLEncoder.encode(ipqs, "UTF-8") + "/" +
                                    URLEncoder.encode(testNumber, "UTF-8")
                            )
                        } catch (_: Throwable) {
                            null
                        }
                        if (body == null) {
                            ServiceTestResult(svc.title, false, "Servizio non raggiungibile")
                        } else {
                            try {
                                val o = JSONObject(body)
                                if (o.optBoolean("success", false)) {
                                    ServiceTestResult(svc.title, true, "Chiave valida, servizio raggiungibile")
                                } else {
                                    val msg = o.optString("message").ifBlank { "Chiave non valida o non autorizzata" }
                                    ServiceTestResult(svc.title, false, msg.take(140))
                                }
                            } catch (_: Throwable) {
                                ServiceTestResult(svc.title, false, "Risposta non valida dal servizio")
                            }
                        }
                    }
                }
                OnlineService.TWILIO -> {
                    if (sid.isEmpty() || tok.isEmpty()) {
                        ServiceTestResult(svc.title, null, "Account SID o Auth Token non inseriti")
                    } else {
                        val ok = twilioNomorobo(testNumber, sid, tok) != null
                        ServiceTestResult(
                            svc.title, ok,
                            if (ok) "Credenziali valide, servizio raggiungibile"
                            else "Credenziali non valide o add-on Nomorobo non disponibile"
                        )
                    }
                }
                OnlineService.CAPTAINVERIFY -> {
                    if (cap.isEmpty()) {
                        ServiceTestResult(svc.title, null, "Chiave non inserita")
                    } else {
                        val body = try {
                            httpGet(
                                "https://api.captainverify.com/verify?phone=" +
                                    URLEncoder.encode(testNumber, "UTF-8") +
                                    "&apikey=" + URLEncoder.encode(cap, "UTF-8")
                            )
                        } catch (_: Throwable) {
                            null
                        }
                        if (body == null) {
                            ServiceTestResult(svc.title, false, "Servizio non raggiungibile")
                        } else {
                            val trimmed = body.trim()
                            try {
                                val o = JSONObject(trimmed)
                                if (o.optBoolean("status", false)) {
                                    ServiceTestResult(svc.title, true, "Chiave valida, servizio raggiungibile")
                                } else {
                                    val msg = o.optString("message").ifBlank {
                                        o.optString("error").ifBlank { "Chiave non valida o credito esaurito" }
                                    }
                                    ServiceTestResult(svc.title, false, msg.take(140))
                                }
                            } catch (_: Throwable) {
                                val msg = trimmed.ifBlank { "Risposta non valida dal servizio" }
                                ServiceTestResult(svc.title, false, msg.take(140))
                            }
                        }
                    }
                }
                OnlineService.NUMEROSICURO -> {
                    val ok = shopsicuro(testNumber) != null
                    ServiceTestResult(
                        svc.title, ok,
                        if (ok) "Servizio raggiungibile" else "Servizio non raggiungibile"
                    )
                }
                OnlineService.CALLFILTER -> {
                    val ok = callfilter(testNumber, prefs.callfilterKey) != null
                    ServiceTestResult(
                        svc.title, ok,
                        if (ok) "Servizio raggiungibile" else "Servizio non raggiungibile"
                    )
                }
            }
            out.add(result)
        }
        return out
    }

    /** Rimuove il verdetto in cache per un numero, per forzare un nuovo controllo. */
    fun clearCached(context: Context, number: String) {
        val key = Rules.keyFor(number) ?: return
        memCache.remove(key)
        Db.get(context).clearCached(key)
    }

    fun toE164(number: String): String? {
        val trimmed = number.trim()
        val d = Rules.digits(trimmed)
        if (d.length < 6) return null
        // Numero già in formato internazionale: mantieni il prefisso originale
        // (prima +33... veniva trasformato erroneamente in +3933...).
        if (trimmed.startsWith("+")) return "+$d"
        if (d.startsWith("00")) {
            val rest = d.drop(2)
            return if (rest.length >= 6) "+$rest" else null
        }
        return if (d.startsWith("39") && d.length >= 11) "+$d" else "+39$d"
    }

    private fun monthKey(): String = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())

    private fun quiettoAvailable(prefs: Prefs): Boolean {
        val m = monthKey()
        if (prefs.quiettoMonth != m) {
            prefs.quiettoMonth = m
            prefs.quiettoCount = 0
        }
        return prefs.quiettoCount < QUIETTO_MONTHLY_LIMIT
    }

    private fun quietto(e164: String, apiKey: String): Verdict? {
        return try {
            val url = "https://api.quietto.it/v1/public/lookup?number=" +
                URLEncoder.encode(e164, "UTF-8")
            val body = httpGet(url, mapOf("x-api-key" to apiKey)) ?: return null
            val o = JSONObject(body)
            if (o.optString("status").equals("error", true)) return null
            val status = o.optString("status").lowercase()
            val cat = o.optString("category").lowercase()
            val risk = o.optString("riskLevel").lowercase()
            val reports = o.optInt("reportCount", 0)
            val spam = when {
                risk == "high" || risk == "medium" -> true
                risk == "low" -> false
                status.isEmpty() -> false
                status in listOf("unknown", "not_found", "clean", "safe", "legitimate") -> false
                cat in listOf("", "safe", "legitimate", "clean") -> false
                else -> reports > 0 || status == "verified"
            }
            val desc = o.optString("description").trim()
            val label = when {
                desc.isNotEmpty() -> "Quietto: ${desc.take(50)}"
                cat.isNotEmpty() -> "Quietto: $cat"
                else -> "Quietto"
            }
            Verdict(spam, if (spam) label else null)
        } catch (_: Throwable) {
            null
        }
    }

    private fun phoneblock(e164: String, token: String): Verdict? {
        return try {
            val enc = URLEncoder.encode(e164, "UTF-8")
            val headers = if (token.isNotEmpty()) mapOf("Authorization" to "Bearer $token") else emptyMap()
            val url = "https://phoneblock.net/phoneblock/api/num/$enc?format=json"
            val body = httpGet(url, headers) ?: return null
            val o = JSONObject(body)
            if (o.optBoolean("whiteListed", false)) return Verdict(false, null)
            if (o.has("error") || o.has("message") && !o.has("rating")) return null
            val rating = o.optString("rating", "A_LEGITIMATE")
            val votes = o.optInt("votes", 0)
            val votesWildcard = o.optInt("votesWildcard", 0)
            val blackListed = o.optBoolean("blackListed", false)
            val archived = o.optBoolean("archived", false)
            val spam = !archived && (
                blackListed ||
                    rating != "A_LEGITIMATE" ||
                    votes >= 2 ||
                    votesWildcard >= 4
                )
            val ratingLabel = when (rating) {
                "B_MISSED" -> "Chiamata persa"
                "C_PING" -> "Ping"
                "D_POLL" -> "Sondaggio"
                "E_ADVERTISING" -> "Pubblicità"
                "F_GAMBLE" -> "Gioco d'azzardo"
                "G_FRAUD" -> "Truffa"
                else -> null
            }
            val label = if (ratingLabel != null) "PhoneBlock: $ratingLabel" else "PhoneBlock"
            Verdict(spam, if (spam) label else null)
        } catch (_: Throwable) {
            null
        }
    }

    private fun tellows(e164: String): Verdict? {
        return try {
            val d = Rules.digits(e164)
            val national = if (d.startsWith("39") && d.length > 9) d.substring(2) else d
            val url = "https://tellows.it/basic/num/" + URLEncoder.encode(national, "UTF-8") + "?json=1"
            val body = httpGet(url) ?: return null
            val end = body.lastIndexOf('}')
            if (end < 0) return null
            val o = JSONObject(body.substring(0, end + 1)).optJSONObject("tellows") ?: return null
            val score = o.optString("score").toIntOrNull() ?: return null
            val spam = score >= 7
            val details = o.optJSONObject("numberDetails")
            val name = details?.optString("name")?.trim()?.ifEmpty { null }
            val label = if (name != null) "Tellows: ${name.take(40)}" else "Tellows: punteggio $score"
            Verdict(spam, if (spam) label else null)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Should I Answer (edizione italiana "Chi sta chiamando"): interroga la pagina
     * pubblica del numero e usa il verdetto della comunità. Vengono considerati spam
     * solo i numeri con almeno 3 valutazioni negative e più negative che positive.
     */
    private fun chiStaChiamando(e164: String): Verdict? {
        return try {
            val d = Rules.digits(e164)
            val url = "https://www.chistachiamando.it/search?q=" +
                URLEncoder.encode("+$d", "UTF-8")
            val html = httpGet(url, timeoutMs = 2500) ?: return null
            val counts = Regex(
                """aria-label="(\d+)\s+positive,\s*(\d+)\s+neutre,\s*(\d+)\s+negative""""
            ).find(html) ?: return null
            val positive = counts.groupValues[1].toIntOrNull() ?: 0
            val negative = counts.groupValues[3].toIntOrNull() ?: 0
            if (negative < 3 || negative <= positive) return Verdict(false, null)
            val category = Regex("""più spesso\s*<b>([^<]+)</b>""")
                .find(html)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
            val label = if (category != null) {
                "Chi sta chiamando: ${category.take(35)} ($negative negative)"
            } else {
                "Chi sta chiamando: $negative valutazioni negative"
            }
            Verdict(true, label.take(60))
        } catch (_: Throwable) {
            null
        }
    }

    private fun ipqualityscore(e164: String, apiKey: String): Verdict? {
        return try {
            val num = URLEncoder.encode(e164, "UTF-8")
            val url = "https://www.ipqualityscore.com/api/json/phone/$apiKey/$num"
            val body = httpGet(url) ?: return null
            val o = JSONObject(body)
            if (!o.optBoolean("success", true)) return null
            val fraud = o.optInt("fraud_score", 0)
            val recentAbuse = o.optBoolean("recent_abuse", false)
            val spammer = o.optBoolean("spammer", false)
            val risky = o.optBoolean("risky", false)
            val voip = o.optBoolean("VOIP", false)
            val spam = fraud >= 85 || recentAbuse || spammer || risky
            val label = when {
                spammer -> "IPQS: spammer"
                recentAbuse -> "IPQS: abuso recente"
                risky -> "IPQS: rischio $fraud"
                else -> "IPQS: punteggio $fraud"
            }
            Verdict(spam, if (spam) label else null)
        } catch (_: Throwable) {
            null
        }
    }

    private fun twilioNomorobo(e164: String, sid: String, token: String): Verdict? {
        return try {
            val enc = URLEncoder.encode(e164, "UTF-8")
            val url = "https://lookups.twilio.com/v1/PhoneNumbers/$enc?AddOns=nomorobo_spamscore"
            val creds = android.util.Base64.encodeToString(
                "$sid:$token".toByteArray(Charsets.UTF_8),
                android.util.Base64.NO_WRAP
            )
            val body = httpGet(url, mapOf("Authorization" to "Basic $creds")) ?: return null
            val o = JSONObject(body)
            val addOns = o.optJSONObject("add_ons") ?: return null
            val results = addOns.optJSONObject("results") ?: return null
            val nomo = results.optJSONObject("nomorobo_spamscore") ?: return null
            if (nomo.optString("status") != "successful") return null
            val score = nomo.optJSONObject("result")?.optInt("score", 0) ?: 0
            val spam = score == 1
            Verdict(spam, if (spam) "Twilio/Nomorobo" else null)
        } catch (_: Throwable) {
            null
        }
    }

    private fun captainverify(e164: String, apiKey: String): Verdict? {
        return try {
            val enc = URLEncoder.encode(e164, "UTF-8")
            val url = "https://api.captainverify.com/verify?phone=$enc&apikey=${URLEncoder.encode(apiKey, "UTF-8")}"
            val body = httpGet(url) ?: return null
            val o = JSONObject(body)
            if (!o.optBoolean("status", false)) return null
            val result = o.optString("result", "").lowercase()
            val spam = result == "invalid"
            Verdict(spam, if (spam) "CaptainVerify: non valido" else null)
        } catch (_: Throwable) {
            null
        }
    }

    private fun shopsicuro(e164: String): Verdict? {
        return try {
            val d = Rules.digits(e164)
            val url = "https://www.shopsicuro.it/numero/$d"
            val body = httpGet(url) ?: return null
            val re = Regex("(\\d+)\\s*Segnalazioni da account con email verificata", RegexOption.IGNORE_CASE)
            val m = re.find(body)
            val count = m?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val spam = count > 0 || body.contains("Possibile phishing", true)
            Verdict(spam, if (spam) "NumeroSicuro: $count segnalazioni" else null)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * CallFilter.app: legge la scheda pubblica del numero e considera spam i numeri
     * con almeno 3 valutazioni negative e più negative che positive.
     */
    private fun callfilter(e164: String, apiKey: String = ""): Verdict? {
        return try {
            val d = Rules.digits(e164)
            if (d.length < 6) return null
            val key = apiKey.trim()
            if (key.isNotEmpty()) {
                // API ufficiale CallFilter (v1): restituisce blocked, categoria e numero di recensioni.
                val url = "https://api.callfilter.app/apis/" +
                    URLEncoder.encode(key, "UTF-8") + "/1/" + URLEncoder.encode(d, "UTF-8")
                val body = httpGet(url)
                if (body != null) {
                    val o = JSONObject(body)
                    if (o.has("blocked")) {
                        val blocked = o.optInt("blocked", 0)
                        if (blocked != 1) return Verdict(false, null)
                        val cat = o.optInt("cat", 0)
                        val comments = o.optInt("comments", 0)
                        val catLabel = when (cat) {
                            1 -> "Truffa"
                            2 -> "Pubblicita"
                            3 -> "Servizi finanziari"
                            4 -> "Sondaggi"
                            5 -> "Recupero crediti"
                            6 -> "Azienda"
                            7 -> "Negozio"
                            else -> "Altro"
                        }
                        return Verdict(true, "CallFilter: $catLabel ($comments recensioni)")
                    }
                }
            }
            // Fallback: lettura della scheda pubblica HTML.
            val html = httpGet("https://callfilter.app/$d", timeoutMs = 2500) ?: return null
            val neg = Regex("(\\d+)\\s*x\\s*(negative|negativ)", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val pos = Regex("(\\d+)\\s*x\\s*(positive|positiv)", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val mostlyNegative = html.contains("per lo più recensioni negative", true) ||
                html.contains("per lo più valutazioni negative", true) ||
                html.contains("mostly negative reviews", true) ||
                html.contains("mostly negative ratings", true) ||
                html.contains("has mostly negative", true)
            val spam = (neg >= 3 && neg > pos) || (neg >= 1 && mostlyNegative)
            if (!spam) return Verdict(false, null)
            Verdict(true, "CallFilter: $neg negative")
        } catch (_: Throwable) {
            null
        }
    }

    private fun httpGet(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Int = HTTP_TIMEOUT_MS
    ): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "SpamFilter/1.0")
            for ((k, v) in headers) setRequestProperty(k, v)
        }
        try {
            conn.connect()
            val code = conn.responseCode
            if (code !in 200..299) return null
            return conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            conn.disconnect()
        }
    }
}
