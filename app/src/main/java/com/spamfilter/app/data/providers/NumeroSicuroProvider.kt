package com.spamfilter.app.data.providers

import com.spamfilter.app.data.OnlineService
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.Rules
import com.spamfilter.app.data.reputation.ProviderState

/** NumeroSicuro / ShopSicuro: lettura della scheda pubblica HTML. */
class NumeroSicuroProvider : SpamProvider {
    override val service = OnlineService.NUMEROSICURO
    override val minIntervalMs = 800L

    override fun lookup(e164: String, prefs: Prefs): ProviderOutcome {
        return try {
            val d = Rules.digits(e164)
            val body = ProviderHttp.get("https://www.shopsicuro.it/numero/$d", timeoutMs = 2000)
            parse(body)
        } catch (e: Throwable) {
            ProviderHttp.mapException(e)
        }
    }

    companion object {
        fun parse(body: String): ProviderOutcome {
            val re = Regex("""(\d+)\s*Segnalazioni da account con email verificata""", RegexOption.IGNORE_CASE)
            val count = re.find(body)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val phishing = body.contains("Possibile phishing", true)
            return when {
                phishing -> ProviderOutcome(ProviderState.CONFIRMED_SPAM, "NumeroSicuro: possibile phishing", "phishing", count, 0.8f)
                count >= 2 -> ProviderOutcome(ProviderState.CONFIRMED_SPAM, "NumeroSicuro: $count segnalazioni", null, count, 0.7f)
                count == 1 -> ProviderOutcome(ProviderState.SUSPECTED, "NumeroSicuro: 1 segnalazione", null, 1, 0.45f)
                else -> ProviderOutcome.noReports()
            }
        }
    }
}
