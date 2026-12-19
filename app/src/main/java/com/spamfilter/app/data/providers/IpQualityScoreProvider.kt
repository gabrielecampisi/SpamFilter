package com.spamfilter.app.data.providers

import com.spamfilter.app.data.OnlineService
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.reputation.ProviderErrorKind
import com.spamfilter.app.data.reputation.ProviderState
import org.json.JSONObject

/** IPQualityScore: servizio a pagamento/crediti. Disattivato di default. */
class IpQualityScoreProvider : SpamProvider {
    override val service = OnlineService.IPQUALITYSCORE
    override val paid = true
    override val minIntervalMs = 1000L

    override fun isConfigured(prefs: Prefs): Boolean = prefs.ipqsKey.isNotBlank()

    override fun lookup(e164: String, prefs: Prefs): ProviderOutcome {
        val key = prefs.ipqsKey
        if (key.isBlank()) return ProviderOutcome.error(ProviderErrorKind.CONFIG, "Chiave non inserita")
        return try {
            val body = ProviderHttp.get(
                "https://www.ipqualityscore.com/api/json/phone/" +
                    ProviderHttp.enc(key) + "/" + ProviderHttp.enc(e164)
            )
            parse(body)
        } catch (e: Throwable) {
            ProviderHttp.mapException(e)
        }
    }

    companion object {
        fun parse(body: String): ProviderOutcome {
            val o = JSONObject(body)
            if (!o.optBoolean("success", true)) {
                val msg = o.optString("message", "")
                val kind = if (msg.contains("key", true) || msg.contains("auth", true)) {
                    ProviderErrorKind.AUTH
                } else ProviderErrorKind.HTTP
                return ProviderOutcome.error(kind, msg.ifBlank { "Errore servizio" }.take(100))
            }
            val fraud = o.optInt("fraud_score", 0)
            val recentAbuse = o.optBoolean("recent_abuse", false)
            val spammer = o.optBoolean("spammer", false)
            val risky = o.optBoolean("risky", false)
            val label = when {
                spammer -> "IPQS: spammer"
                recentAbuse -> "IPQS: abuso recente"
                risky -> "IPQS: rischio $fraud"
                else -> "IPQS: punteggio $fraud"
            }
            return when {
                fraud >= 85 || spammer || recentAbuse ->
                    ProviderOutcome(ProviderState.CONFIRMED_SPAM, label, null, o.optInt("total_reports", 0), 0.85f)
                risky || fraud >= 60 ->
                    ProviderOutcome(ProviderState.SUSPECTED, label, null, o.optInt("total_reports", 0), 0.5f)
                else -> ProviderOutcome.noReports()
            }
        }
    }
}
