package com.spamfilter.app.data.providers

import com.spamfilter.app.data.OnlineService
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.Rules
import com.spamfilter.app.data.reputation.ProviderErrorKind
import com.spamfilter.app.data.reputation.ProviderState
import org.json.JSONObject

/** Tellows: endpoint JSON pubblico di base (scraping documentato non ufficiale). */
class TellowsProvider : SpamProvider {
    override val service = OnlineService.TELLOWS
    override val minIntervalMs = 500L

    override fun lookup(e164: String, prefs: Prefs): ProviderOutcome {
        return try {
            val d = Rules.digits(e164)
            val national = if (d.startsWith("39") && d.length > 9) d.substring(2) else d
            val body = ProviderHttp.get(
                "https://www.tellows.it/basic/num/" + ProviderHttp.enc(national) + "?json=1",
                timeoutMs = 1800
            )
            parse(body)
        } catch (e: Throwable) {
            ProviderHttp.mapException(e)
        }
    }

    companion object {
        fun parse(body: String): ProviderOutcome {
            val end = body.lastIndexOf('}')
            if (end < 0) return ProviderOutcome.error(ProviderErrorKind.PARSING, "Risposta non valida")
            val o = JSONObject(body.substring(0, end + 1)).optJSONObject("tellows")
                ?: return ProviderOutcome.error(ProviderErrorKind.PARSING, "Risposta non valida")
            val score = o.optString("score").toIntOrNull() ?: return ProviderOutcome.noReports()
            val name = o.optJSONObject("numberDetails")?.optString("name")?.trim()?.ifEmpty { null }
            val label = if (name != null) "Tellows: ${name.take(40)}" else "Tellows: punteggio $score"
            return when {
                score >= 8 -> ProviderOutcome(ProviderState.CONFIRMED_SPAM, label, null, null, 0.8f)
                score >= 7 -> ProviderOutcome(ProviderState.SUSPECTED, label, null, null, 0.55f)
                score <= 0 -> ProviderOutcome.unknown()
                else -> ProviderOutcome.noReports()
            }
        }
    }
}
