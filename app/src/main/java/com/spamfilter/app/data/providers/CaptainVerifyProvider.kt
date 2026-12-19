package com.spamfilter.app.data.providers

import com.spamfilter.app.data.OnlineService
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.reputation.ProviderErrorKind
import com.spamfilter.app.data.reputation.ProviderState
import org.json.JSONObject

/**
 * CaptainVerify: verifica la validità formale del numero, non la reputazione spam.
 * Un numero non valido NON viene classificato come truffa. Servizio a crediti.
 */
class CaptainVerifyProvider : SpamProvider {
    override val service = OnlineService.CAPTAINVERIFY
    override val paid = true
    override val minIntervalMs = 1000L

    override fun isConfigured(prefs: Prefs): Boolean = prefs.captainKey.isNotBlank()

    override fun lookup(e164: String, prefs: Prefs): ProviderOutcome {
        val key = prefs.captainKey
        if (key.isBlank()) return ProviderOutcome.error(ProviderErrorKind.CONFIG, "Chiave non inserita")
        return try {
            val body = ProviderHttp.get(
                "https://api.captainverify.com/verify?phone=" +
                    ProviderHttp.enc(e164) + "&apikey=" + ProviderHttp.enc(key)
            )
            parse(body)
        } catch (e: Throwable) {
            ProviderHttp.mapException(e)
        }
    }

    companion object {
        fun parse(body: String): ProviderOutcome {
            val trimmed = body.trim()
            val o = try {
                JSONObject(trimmed)
            } catch (_: Throwable) {
                return ProviderOutcome.error(ProviderErrorKind.PARSING, trimmed.ifBlank { "Risposta non valida" }.take(100))
            }
            if (!o.optBoolean("status", false)) {
                val msg = o.optString("message").ifBlank {
                    o.optString("error").ifBlank { "Chiave non valida o credito esaurito" }
                }
                val kind = if (msg.contains("credit", true) || msg.contains("credito", true)) {
                    ProviderErrorKind.RATE_LIMIT
                } else ProviderErrorKind.AUTH
                return ProviderOutcome.error(kind, msg.take(100))
            }
            val valid = !o.optString("result", "").lowercase().let { it == "invalid" }
            // La validità formale non è reputazione: nessuno stato spam.
            return if (valid) {
                ProviderOutcome(ProviderState.NO_REPORTS, detail = "Numero valido", confidence = 0.5f)
            } else {
                ProviderOutcome(ProviderState.UNKNOWN, detail = "Numero non valido", confidence = 0.1f)
            }
        }
    }
}
