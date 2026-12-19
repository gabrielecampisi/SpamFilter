package com.spamfilter.app.data.providers

import com.spamfilter.app.data.OnlineService
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.reputation.ProviderErrorKind
import com.spamfilter.app.data.reputation.ProviderState
import org.json.JSONObject

/** Twilio Lookup + add-on Nomorobo: a pagamento. Disattivato di default. */
class TwilioNomoroboProvider : SpamProvider {
    override val service = OnlineService.TWILIO
    override val paid = true
    override val minIntervalMs = 1000L

    override fun isConfigured(prefs: Prefs): Boolean =
        prefs.twilioSid.isNotBlank() && prefs.twilioToken.isNotBlank()

    override fun lookup(e164: String, prefs: Prefs): ProviderOutcome {
        val sid = prefs.twilioSid
        val token = prefs.twilioToken
        if (sid.isBlank() || token.isBlank()) {
            return ProviderOutcome.error(ProviderErrorKind.CONFIG, "Credenziali non inserite")
        }
        return try {
            val creds = android.util.Base64.encodeToString(
                "$sid:$token".toByteArray(Charsets.UTF_8),
                android.util.Base64.NO_WRAP
            )
            val body = ProviderHttp.get(
                "https://lookups.twilio.com/v1/PhoneNumbers/" +
                    ProviderHttp.enc(e164) + "?AddOns=nomorobo_spamscore",
                mapOf("Authorization" to "Basic $creds")
            )
            parse(body)
        } catch (e: Throwable) {
            ProviderHttp.mapException(e)
        }
    }

    companion object {
        fun parse(body: String): ProviderOutcome {
            val o = JSONObject(body)
            val results = o.optJSONObject("add_ons")?.optJSONObject("results")
                ?: return ProviderOutcome.error(ProviderErrorKind.PARSING, "Add-on assente")
            val nomo = results.optJSONObject("nomorobo_spamscore")
                ?: return ProviderOutcome.error(ProviderErrorKind.PARSING, "Add-on assente")
            if (nomo.optString("status") != "successful") {
                return ProviderOutcome.incomplete("Add-on non disponibile")
            }
            val score = nomo.optJSONObject("result")?.optInt("score", 0) ?: 0
            return if (score == 1) {
                ProviderOutcome(ProviderState.CONFIRMED_SPAM, "Twilio/Nomorobo", null, null, 0.85f)
            } else ProviderOutcome.noReports()
        }
    }
}
