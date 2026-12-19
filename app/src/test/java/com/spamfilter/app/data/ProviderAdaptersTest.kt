package com.spamfilter.app.data

import com.spamfilter.app.data.providers.CallFilterProvider
import com.spamfilter.app.data.providers.CaptainVerifyProvider
import com.spamfilter.app.data.providers.IpQualityScoreProvider
import com.spamfilter.app.data.providers.NumeroSicuroProvider
import com.spamfilter.app.data.providers.PhoneBlockProvider
import com.spamfilter.app.data.providers.ProviderHttpException
import com.spamfilter.app.data.providers.ProviderOutcome
import com.spamfilter.app.data.providers.QuiettoProvider
import com.spamfilter.app.data.providers.ShouldIAnswerProvider
import com.spamfilter.app.data.providers.TellowsProvider
import com.spamfilter.app.data.providers.TwilioNomoroboProvider
import com.spamfilter.app.data.providers.ProviderHttp
import com.spamfilter.app.data.reputation.ProviderErrorKind
import com.spamfilter.app.data.reputation.ProviderState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderAdaptersTest {
    @Test
    fun quiettoConfirmedAndNoReports() {
        val spam = QuiettoProvider.parse(
            """{"status":"verified","category":"telemarketing","riskLevel":"high","reportCount":12,"description":"Call center"}"""
        )
        assertEquals(ProviderState.CONFIRMED_SPAM, spam.state)
        assertEquals(12, spam.reports)
        assertTrue(spam.label!!.contains("Quietto"))

        val clean = QuiettoProvider.parse("""{"status":"not_found","riskLevel":"low"}""")
        assertEquals(ProviderState.NO_REPORTS, clean.state)

        val error = QuiettoProvider.parse("""{"status":"error","message":"Application not found"}""")
        assertEquals(ProviderState.ERROR, error.state)
        assertEquals(ProviderErrorKind.AUTH, error.error)
    }

    @Test
    fun phoneblockRatingAndWhitelist() {
        val fraud = PhoneBlockProvider.parse(
            """{"rating":"G_FRAUD","votes":4,"votesWildcard":0,"blackListed":true,"archived":false}"""
        )
        assertEquals(ProviderState.CONFIRMED_SPAM, fraud.state)
        assertTrue(fraud.label!!.contains("Truffa"))

        val legit = PhoneBlockProvider.parse(
            """{"rating":"A_LEGITIMATE","votes":0,"votesWildcard":0,"blackListed":false,"archived":false}"""
        )
        assertEquals(ProviderState.NO_REPORTS, legit.state)

        val white = PhoneBlockProvider.parse("""{"whiteListed":true}""")
        assertEquals(ProviderState.NO_REPORTS, white.state)
    }

    @Test
    fun tellowsThresholds() {
        assertEquals(
            ProviderState.CONFIRMED_SPAM,
            TellowsProvider.parse("""{"tellows":{"score":"9","numberDetails":{"name":"Spam"}}}""").state
        )
        assertEquals(
            ProviderState.SUSPECTED,
            TellowsProvider.parse("""{"tellows":{"score":"7"}}""").state
        )
        assertEquals(
            ProviderState.NO_REPORTS,
            TellowsProvider.parse("""{"tellows":{"score":"3"}}""").state
        )
    }

    @Test
    fun shouldIAnswerCounts() {
        val html = """aria-label="2 positive, 1 neutre, 6 negative" più spesso <b>Telemarketing</b>"""
        val out = ShouldIAnswerProvider.parse(html)
        assertEquals(ProviderState.CONFIRMED_SPAM, out.state)
        assertEquals(6, out.reports)

        val few = ShouldIAnswerProvider.parse("""aria-label="5 positive, 0 neutre, 1 negative"""")
        assertEquals(ProviderState.SUSPECTED, few.state)
    }

    @Test
    fun ipqsParsesFraudScoreAndAuth() {
        val spam = IpQualityScoreProvider.parse(
            """{"success":true,"fraud_score":91,"spammer":true,"recent_abuse":true,"risky":true,"total_reports":4}"""
        )
        assertEquals(ProviderState.CONFIRMED_SPAM, spam.state)
        assertEquals(4, spam.reports)

        val auth = IpQualityScoreProvider.parse("""{"success":false,"message":"Invalid API key"}""")
        assertEquals(ProviderErrorKind.AUTH, auth.error)
    }

    @Test
    fun twilioNomoroboResult() {
        val body = """{"add_ons":{"results":{"nomorobo_spamscore":{"status":"successful","result":{"score":1}}}}}"""
        assertEquals(ProviderState.CONFIRMED_SPAM, TwilioNomoroboProvider.parse(body).state)
        val clean = """{"add_ons":{"results":{"nomorobo_spamscore":{"status":"successful","result":{"score":0}}}}}"""
        assertEquals(ProviderState.NO_REPORTS, TwilioNomoroboProvider.parse(clean).state)
    }

    @Test
    fun captainVerifyInvalidNumberIsNotSpam() {
        val invalid = CaptainVerifyProvider.parse("""{"status":true,"result":"invalid"}""")
        assertEquals(ProviderState.UNKNOWN, invalid.state)
        assertNotEquals(ProviderState.CONFIRMED_SPAM, invalid.state)
        val valid = CaptainVerifyProvider.parse("""{"status":true,"result":"valid"}""")
        assertEquals(ProviderState.NO_REPORTS, valid.state)
    }

    @Test
    fun numeroSicuroReportsAndPhishing() {
        assertEquals(
            ProviderState.CONFIRMED_SPAM,
            NumeroSicuroProvider.parse("5 Segnalazioni da account con email verificata").state
        )
        val phishing = NumeroSicuroProvider.parse("Possibile phishing rilevato")
        assertEquals(ProviderState.CONFIRMED_SPAM, phishing.state)
        assertEquals(ProviderState.NO_REPORTS, NumeroSicuroProvider.parse("Nessun dato").state)
    }

    @Test
    fun callFilterApiAndHtml() {
        val api = CallFilterProvider.parseApi("""{"blocked":1,"cat":1,"comments":4}""")
        assertEquals(ProviderState.CONFIRMED_SPAM, api!!.state)
        assertTrue(api.label!!.contains("Truffa"))
        val clean = CallFilterProvider.parseApi("""{"blocked":0}""")
        assertEquals(ProviderState.NO_REPORTS, clean!!.state)
        val html = "3 x negative 1 x positive"
        assertEquals(ProviderState.CONFIRMED_SPAM, CallFilterProvider.parseHtml(html).state)
        assertEquals(ProviderState.NO_REPORTS, CallFilterProvider.parseHtml("nessuna recensione").state)
        val viaAggregator = CallFilterProvider.parseSpamNumbers(
            """{"callfilter":{"status":"success","rating":"negative","reviewCount":9,"dominantRating":"negative","dominantCategory":"pubblicità/telemarketing"}}"""
        )!!
        assertEquals(ProviderState.CONFIRMED_SPAM, viaAggregator.state)
        assertEquals(9, viaAggregator.reports)
        val hiya = CallFilterProvider.parseSpamNumbers(
            """{"callfilter":{"status":"unavailable"},"hiya":{"status":"success","reputationLevel":"SPAM"}}"""
        )!!
        assertEquals(ProviderState.CONFIRMED_SPAM, hiya.state)
        assertEquals(ProviderState.NO_REPORTS, CallFilterProvider.parseSpamNumbers(
            """{"callfilter":{"status":"success","rating":"positive","reviewCount":0,"dominantRating":"positive"}}"""
        )!!.state)
    }

    @Test
    fun httpRejectsNonHttps() {
        var thrown = false
        try {
            ProviderHttp.get("http://example.com")
        } catch (e: IllegalArgumentException) {
            thrown = true
        }
        assertTrue(thrown)
    }

    @Test
    fun httpExceptionMappingIsExplicit() {
        assertEquals(ProviderErrorKind.AUTH, ProviderHttp.mapException(ProviderHttpException(401)).error)
        assertEquals(ProviderErrorKind.RATE_LIMIT, ProviderHttp.mapException(ProviderHttpException(429)).error)
        assertEquals(ProviderErrorKind.NETWORK, ProviderHttp.mapException(java.net.UnknownHostException()).error)
        assertEquals(ProviderState.TIMEOUT, ProviderHttp.mapException(java.net.SocketTimeoutException()).state)
        assertEquals(ProviderErrorKind.NONE, ProviderOutcome.noReports().error)
    }
}
