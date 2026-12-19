package com.spamfilter.app.data.providers

import com.spamfilter.app.data.OnlineService
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.Rules
import com.spamfilter.app.data.reputation.ProviderErrorKind
import com.spamfilter.app.data.reputation.ProviderState
import org.json.JSONObject

/**
 * CallFilter.app: API ufficiale v2 (query.callfilter.app) se è presente la chiave;
 * le vecchie chiavi v1 (api.callfilter.app) restano supportate fino al 1 marzo 2027.
 *
 * Senza chiave si usa il database offline (iidata6-ww.zip), scaricato e aggiornato
 * in background: nessuna richiesta di rete per il singolo numero.
 * Se il database offline non è disponibile si legge la scheda pubblica HTML;
 * se callfilter.app rifiuta la richiesta (Cloudflare 403, frequente in mobilità),
 * i dati CallFilter vengono letti dall'archivio gratuito di spam-numbers.com.
 * Non viene usato il controllo diretto dell'aggregatore, che ha un limite
 * giornaliero per rete (9 richieste).
 */
class CallFilterProvider : SpamProvider {
    override val service = OnlineService.CALLFILTER
    override val paid = false // la scheda HTML è gratuita; l'API a chiave resta opt-in
    override val minIntervalMs = 800L

    override fun lookup(e164: String, prefs: Prefs): ProviderOutcome {
        return try {
            val d = Rules.digits(e164)
            if (d.length < 6) return ProviderOutcome.error(ProviderErrorKind.CONFIG, "Numero non valido")
            val key = prefs.callfilterKey
            if (key.isNotBlank()) {
                apiLookup(d, key)?.let { return it }
            }
            when (val offline = CallFilterOfflineDb.lookup(prefs.appContext, e164)) {
                is CallFilterOfflineDb.Lookup.Found -> {
                    if (!offline.blocked) return ProviderOutcome.noReports()
                    val catLabel = categoryLabel(offline.category ?: 0)
                    return ProviderOutcome(
                        state = ProviderState.CONFIRMED_SPAM,
                        label = "CallFilter: $catLabel (offline)",
                        category = catLabel,
                        reports = null,
                        confidence = 0.7f
                    )
                }
                CallFilterOfflineDb.Lookup.NotFound -> return ProviderOutcome.noReports()
                CallFilterOfflineDb.Lookup.NotReady -> Unit
            }
            if (System.currentTimeMillis() < directBlockedUntil) {
                return fallback(e164)
            }
            try {
                val html = ProviderHttp.get("https://callfilter.app/$d", timeoutMs = 1500)
                parseHtml(html)
            } catch (_: Throwable) {
                // Pagina diretta non utilizzabile (403 Cloudflare, timeout o rete):
                // per 30 minuti si usa subito la via alternativa.
                directBlockedUntil = System.currentTimeMillis() + DIRECT_BLOCK_MS
                fallback(e164)
            }
        } catch (e: Throwable) {
            ProviderHttp.mapException(e)
        }
    }

    /**
     * Interroga l'API ufficiale: prima la v2, poi la v1 (vecchie chiavi).
     * Restituisce null se la chiave non è valida per nessuna delle due.
     */
    private fun apiLookup(digits: String, key: String): ProviderOutcome? {
        val v2 = try {
            ProviderHttp.get(
                "https://query.callfilter.app/v2/numbers/" + ProviderHttp.enc(digits),
                mapOf("Authorization" to "Bearer $key"),
                timeoutMs = 1500
            )
        } catch (e: ProviderHttpException) {
            if (e.code == 401 || e.code == 403 || e.code == 404) null else throw e
        }
        if (v2 != null) {
            return parseApi(v2) ?: ProviderOutcome.error(ProviderErrorKind.PARSING, "Risposta non valida")
        }
        val v1 = try {
            ProviderHttp.get(
                "https://api.callfilter.app/apis/" + ProviderHttp.enc(key) + "/1/" + ProviderHttp.enc(digits),
                timeoutMs = 1500
            )
        } catch (e: ProviderHttpException) {
            if (e.code == 401 || e.code == 403 || e.code == 404) return null
            throw e
        }
        return parseApi(v1) ?: ProviderOutcome.error(ProviderErrorKind.PARSING, "Risposta non valida")
    }

    /**
     * Legge i dati CallFilter dall'archivio di spam-numbers.com (senza quota).
     * In mancanza usa la reputazione Hiya. Se il numero non è in archivio
     * restituisce UNKNOWN, senza consumare il limite giornaliero del sito.
     */
    private fun fallback(e164: String): ProviderOutcome {
        val headers = mapOf(
            "Accept" to "application/json",
            "Origin" to "https://spam-numbers.com",
            "Referer" to "https://spam-numbers.com/",
            "User-Agent" to BROWSER_UA
        )
        return try {
            val cached = ProviderHttp.get(
                "https://spam-numbers.com/api/number/" + ProviderHttp.enc(e164),
                headers,
                timeoutMs = 1200
            )
            parseSpamNumbers(cached) ?: ProviderOutcome.unknown()
        } catch (e: Exception) {
            ProviderHttp.mapException(e)
        }
    }

    companion object {
        private const val DIRECT_BLOCK_MS = 30L * 60_000
        private const val BROWSER_UA =
            "Mozilla/5.0 (Linux; Android 16; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36"

        /** Dopo un 403/401 diretto si usa subito la via alternativa per 30 minuti. */
        @Volatile
        private var directBlockedUntil = 0L

        fun parseApi(body: String): ProviderOutcome? {
            val o = JSONObject(body)
            if (!o.has("blocked")) return null
            val blocked = o.optInt("blocked", 0)
            if (blocked != 1) return ProviderOutcome.noReports()
            val cat = o.optInt("cat", 0)
            val comments = o.optInt("comments", 0)
            val catLabel = categoryLabel(cat)
            return ProviderOutcome(
                ProviderState.CONFIRMED_SPAM,
                "CallFilter: $catLabel ($comments recensioni)",
                catLabel,
                comments,
                if (comments >= 3) 0.85f else 0.65f
            )
        }

        fun categoryLabel(cat: Int): String = when (cat) {
            1 -> "Truffa"
            2 -> "Pubblicità"
            3 -> "Servizi finanziari"
            4 -> "Sondaggi"
            5 -> "Recupero crediti"
            6 -> "Azienda"
            7 -> "Negozio"
            8 -> "Altro"
            else -> "Altro"
        }

        fun parseHtml(html: String): ProviderOutcome {
            val neg = Regex("""(\d+)\s*x\s*(negative|negativ)""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val pos = Regex("""(\d+)\s*x\s*(positive|positiv)""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val mostlyNegative = html.contains("per lo più recensioni negative", true) ||
                html.contains("per lo più valutazioni negative", true) ||
                html.contains("mostly negative reviews", true) ||
                html.contains("mostly negative ratings", true) ||
                html.contains("has mostly negative", true)
            val spam = (neg >= 3 && neg > pos) || (neg >= 1 && mostlyNegative)
            if (!spam) return ProviderOutcome.noReports()
            return ProviderOutcome(
                state = if (neg >= 3 || mostlyNegative) ProviderState.CONFIRMED_SPAM else ProviderState.SUSPECTED,
                label = "CallFilter: $neg negative",
                reports = neg,
                confidence = if (neg >= 3) 0.75f else 0.45f
            )
        }

        /** Interpreta la risposta di spam-numbers.com/api/check (dati CallFilter e Hiya). */
        fun parseSpamNumbers(body: String): ProviderOutcome? {
            val o = JSONObject(body)
            val cf = o.optJSONObject("callfilter")
            if (cf != null && cf.optString("status").equals("success", true)) {
                val rating = cf.optString("rating").lowercase()
                val dominant = cf.optString("dominantRating").lowercase()
                val negative = rating.contains("negativ") || dominant.contains("negativ")
                val count = cf.optInt("reviewCount", 0)
                if (!negative || count <= 0) return ProviderOutcome.noReports()
                val category = cf.optString("dominantCategory").trim().takeIf { it.isNotEmpty() }
                val label = if (category != null) {
                    "CallFilter: $count negative (${category.take(30)})"
                } else {
                    "CallFilter: $count negative"
                }
                return ProviderOutcome(
                    state = if (count >= 3 || dominant.contains("negativ")) ProviderState.CONFIRMED_SPAM
                    else ProviderState.SUSPECTED,
                    label = label.take(60),
                    category = category,
                    reports = count,
                    confidence = if (count >= 3) 0.75f else 0.5f
                )
            }
            val hiya = o.optJSONObject("hiya")
            if (hiya != null && hiya.optString("status").equals("success", true) &&
                hiya.optString("reputationLevel").equals("SPAM", true)
            ) {
                return ProviderOutcome(ProviderState.CONFIRMED_SPAM, "Hiya: spam", null, null, 0.6f)
            }
            return null
        }
    }
}
