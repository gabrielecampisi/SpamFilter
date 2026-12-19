package com.spamfilter.app.data.providers

import com.spamfilter.app.data.OnlineService
import com.spamfilter.app.data.Prefs

/** Registro unico degli adapter. Ogni servizio ha il proprio file. */
object ProviderRegistry {
    private val providers: Map<OnlineService, SpamProvider> = listOf(
        QuiettoProvider(),
        PhoneBlockProvider(),
        TellowsProvider(),
        ShouldIAnswerProvider(),
        IpQualityScoreProvider(),
        TwilioNomoroboProvider(),
        CaptainVerifyProvider(),
        NumeroSicuroProvider(),
        CallFilterProvider()
    ).associateBy { it.service }

    fun provider(service: OnlineService): SpamProvider =
        providers[service] ?: error("Provider mancante: ${service.id}")

    fun all(): List<SpamProvider> =
        OnlineService.defaultOrder.mapNotNull { providers[it] }

    /** Provider attivi, configurati e non a pagamento senza consenso esplicito. */
    fun defaultEnabled(service: OnlineService): Boolean =
        provider(service).defaultEnabled
}
