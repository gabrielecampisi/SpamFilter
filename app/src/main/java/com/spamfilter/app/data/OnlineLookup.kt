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
    private val executor = Executors.newSingleThreadExecutor()

    private data class Verdict(val spam: Boolean, val label: String?)

    /** Esegue la ricerca con un tempo massimo, adatta a CallScreeningService. */
    fun lookupBlocking(context: Context, number: String, prefs: Prefs, timeoutMs: Long = 3000): String? {
        val app = context.applicationContext
        return try {
            val future = executor.submit<String?> { lookup(app, number, prefs) }
            future.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: Throwable) {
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

        // 1. Quietto (solo se c'è la chiave API e il limite mensile non è raggiunto)
        val qKey = prefs.quiettoKey.trim()
        if (qKey.isNotEmpty() && quiettoAvailable(prefs)) {
            val res = quietto(e164, qKey)
            prefs.quiettoCount = prefs.quiettoCount + 1
            if (res != null) {
                db.putCached(key, res.spam, res.label)
                memCache[key] = Pair(res.spam, res.label)
                if (res.spam) return res.label ?: "Quietto"
            }
        }

        // 2. PhoneBlock (funziona anche senza token)
        val res = phoneblock(e164, prefs.phoneblockToken.trim())
        if (res != null) {
            db.putCached(key, res.spam, res.label)
            memCache[key] = Pair(res.spam, res.label)
            if (res.spam) return res.label ?: "PhoneBlock"
        }

        // 3. Tellows (Italia, endpoint pubblico in JSON)
        val tell = tellows(e164)
        if (tell != null) {
            db.putCached(key, tell.spam, tell.label)
            memCache[key] = Pair(tell.spam, tell.label)
            if (tell.spam) return tell.label ?: "Tellows"
        }

        // 4. IPQualityScore (richiede chiave API)
        val ipqsK = prefs.ipqsKey.trim()
        if (ipqsK.isNotEmpty()) {
            val ipqs = ipqualityscore(e164, ipqsK)
            if (ipqs != null) {
                db.putCached(key, ipqs.spam, ipqs.label)
                memCache[key] = Pair(ipqs.spam, ipqs.label)
                if (ipqs.spam) return ipqs.label ?: "IPQualityScore"
            }
        }

        // 5. Twilio Lookup + Nomorobo (richiede Account SID e Auth Token)
        val twSid = prefs.twilioSid.trim()
        val twTok = prefs.twilioToken.trim()
        if (twSid.isNotEmpty() && twTok.isNotEmpty()) {
            val tw = twilioNomorobo(e164, twSid, twTok)
            if (tw != null) {
                db.putCached(key, tw.spam, tw.label)
                memCache[key] = Pair(tw.spam, tw.label)
                if (tw.spam) return tw.label ?: "Twilio/Nomorobo"
            }
        }

        // 6. CaptainVerify HLR (richiede chiave API)
        val capK = prefs.captainKey.trim()
        if (capK.isNotEmpty()) {
            val cap = captainverify(e164, capK)
            if (cap != null) {
                db.putCached(key, cap.spam, cap.label)
                memCache[key] = Pair(cap.spam, cap.label)
                if (cap.spam) return cap.label ?: "CaptainVerify"
            }
        }

        // 7. NumeroSicuro / ShopSicuro (scraping pagina pubblica)
        val ns = shopsicuro(e164)
        if (ns != null) {
            db.putCached(key, ns.spam, ns.label)
            memCache[key] = Pair(ns.spam, ns.label)
            if (ns.spam) return ns.label ?: "NumeroSicuro"
        }
        return null
    }

    fun toE164(number: String): String? {
        val d = Rules.digits(number)
        if (d.length < 6) return null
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

    private fun ipqualityscore(e164: String, apiKey: String): Verdict? {
        return try {
            val num = URLEncoder.encode(e164, "UTF-8")
            val url = "https://ipqualityscore.com/api/json/phone/$apiKey/$num"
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

    private fun httpGet(url: String, headers: Map<String, String> = emptyMap()): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = HTTP_TIMEOUT_MS
            readTimeout = HTTP_TIMEOUT_MS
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
