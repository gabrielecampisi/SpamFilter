package com.spamfilter.app.data.providers

import com.spamfilter.app.data.OnlineService
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.reputation.ProviderErrorKind
import com.spamfilter.app.data.reputation.ProviderState
import org.json.JSONObject

/** PhoneBlock (comunità tedesca/europea). Token facoltativo. */
class PhoneBlockProvider : SpamProvider {
    override val service = OnlineService.PHONEBLOCK
    override val official = true
    override val minIntervalMs = 400L

    override fun lookup(e164: String, prefs: Prefs): ProviderOutcome {
        val token = prefs.phoneblockToken
        return try {
            val headers = if (token.isNotEmpty()) mapOf("Authorization" to "Bearer $token") else emptyMap()
            val body = ProviderHttp.get(
                "https://phoneblock.net/phoneblock/api/num/" + ProviderHttp.enc(e164) + "?format=json",
                headers
            )
            parse(body)
        } catch (e: Throwable) {
            ProviderHttp.mapException(e)
        }
    }

    companion object {
        fun parse(body: String): ProviderOutcome {
            val o = JSONObject(body)
            if (o.optBoolean("whiteListed", false)) return ProviderOutcome.noReports()
            if (o.has("error") || (o.has("message") && !o.has("rating"))) {
                return ProviderOutcome.error(ProviderErrorKind.HTTP, o.optString("message").take(80))
            }
            val rating = o.optString("rating", "A_LEGITIMATE")
            val votes = o.optInt("votes", 0)
            val votesWildcard = o.optInt("votesWildcard", 0)
            val blackListed = o.optBoolean("blackListed", false)
            val archived = o.optBoolean("archived", false)
            val spam = !archived && (blackListed || rating != "A_LEGITIMATE" || votes >= 2 || votesWildcard >= 4)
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
            return if (spam) {
                ProviderOutcome(
                    state = if (rating == "G_FRAUD" || blackListed) ProviderState.CONFIRMED_SPAM
                    else ProviderState.SUSPECTED,
                    label = label,
                    category = ratingLabel,
                    reports = maxOf(votes, votesWildcard),
                    confidence = if (votes >= 3 || blackListed) 0.85f else 0.6f
                )
            } else ProviderOutcome.noReports()
        }
    }
}
