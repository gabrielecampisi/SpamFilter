package com.spamfilter.app.data.providers

import com.spamfilter.app.data.OnlineService
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.reputation.ProviderErrorKind
import com.spamfilter.app.data.reputation.ProviderState
import org.json.JSONObject

/** Quietto (Italia). API con chiave; quota mensile gestita dall'orchestratore. */
class QuiettoProvider : SpamProvider {
    override val service = OnlineService.QUIETTO
    override val paid = false
    override val official = true
    override val minIntervalMs = 500L

    override fun isConfigured(prefs: Prefs): Boolean = prefs.quiettoKey.isNotBlank()

    override fun lookup(e164: String, prefs: Prefs): ProviderOutcome {
        val key = prefs.quiettoKey
        if (key.isBlank()) return ProviderOutcome.error(ProviderErrorKind.CONFIG, "API key non inserita")
        return try {
            val body = ProviderHttp.get(
                "https://api.quietto.it/v1/public/lookup?number=" + ProviderHttp.enc(e164),
                mapOf("x-api-key" to key)
            )
            parse(body)
        } catch (e: Throwable) {
            ProviderHttp.mapException(e)
        }
    }

    companion object {
        fun parse(body: String): ProviderOutcome {
            val o = JSONObject(body)
            if (o.optString("status").equals("error", true)) {
                val msg = o.optString("message")
                return ProviderOutcome.error(ProviderErrorKind.AUTH, msg.ifBlank { "Errore servizio" }.take(100))
            }
            val status = o.optString("status").lowercase()
            val cat = o.optString("category").lowercase()
            val risk = o.optString("riskLevel").lowercase()
            val reports = o.optInt("reportCount", 0)
            val desc = o.optString("description").trim()
            val label = when {
                desc.isNotEmpty() -> "Quietto: ${desc.take(50)}"
                cat.isNotEmpty() -> "Quietto: $cat"
                else -> "Quietto"
            }
            return when {
                status in listOf("not_found", "clean", "safe", "legitimate") && reports == 0 ->
                    ProviderOutcome.noReports()
                risk == "high" || risk == "medium" || o.optBoolean("spam", false) ->
                    ProviderOutcome(ProviderState.CONFIRMED_SPAM, label, cat.ifBlank { null }, reports, 0.9f)
                risk == "low" ->
                    if (status in listOf("unknown", "not_found") && reports == 0) ProviderOutcome.noReports()
                    else ProviderOutcome(ProviderState.SUSPECTED, label, cat.ifBlank { null }, reports, 0.5f)
                status == "unknown" || status.isEmpty() -> ProviderOutcome.noReports()
                cat in listOf("", "safe", "legitimate", "clean") -> ProviderOutcome.noReports()
                reports > 0 || status == "verified" || status == "spam" ->
                    ProviderOutcome(ProviderState.CONFIRMED_SPAM, label, cat.ifBlank { null }, reports, 0.75f)
                else -> ProviderOutcome(ProviderState.SUSPECTED, label, cat.ifBlank { null }, reports, 0.4f)
            }
        }
    }
}
