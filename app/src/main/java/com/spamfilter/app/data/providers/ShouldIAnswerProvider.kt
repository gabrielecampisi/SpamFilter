package com.spamfilter.app.data.providers

import com.spamfilter.app.data.OnlineService
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.Rules
import com.spamfilter.app.data.reputation.ProviderState

/** Should I Answer / Chi sta chiamando (edizione italiana, pagina pubblica HTML). */
class ShouldIAnswerProvider : SpamProvider {
    override val service = OnlineService.SHOULD_I_ANSWER
    override val minIntervalMs = 800L

    override fun lookup(e164: String, prefs: Prefs): ProviderOutcome {
        return try {
            val d = Rules.digits(e164)
            val html = ProviderHttp.get(
                "https://www.chistachiamando.it/search?q=" + ProviderHttp.enc("+$d"),
                timeoutMs = 2500
            )
            parse(html)
        } catch (e: Throwable) {
            ProviderHttp.mapException(e)
        }
    }

    companion object {
        fun parse(html: String): ProviderOutcome {
            val counts = Regex(
                """aria-label="(\d+)\s+positive,\s*(\d+)\s+neutre,\s*(\d+)\s+negative""""
            ).find(html) ?: return ProviderOutcome.noReports()
            val positive = counts.groupValues[1].toIntOrNull() ?: 0
            val negative = counts.groupValues[3].toIntOrNull() ?: 0
            if (negative <= 0) return ProviderOutcome.noReports()
            if (negative < 3 || negative <= positive) {
                return ProviderOutcome(ProviderState.SUSPECTED, null, null, negative, 0.35f)
            }
            val category = Regex("""più spesso\s*<b>([^<]+)</b>""")
                .find(html)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
            val label = if (category != null) {
                "Chi sta chiamando: ${category.take(35)} ($negative negative)"
            } else {
                "Chi sta chiamando: $negative valutazioni negative"
            }
            return ProviderOutcome(
                ProviderState.CONFIRMED_SPAM,
                label.take(60),
                category,
                negative,
                if (negative >= 5) 0.8f else 0.65f
            )
        }
    }
}
