package com.spamfilter.app.data
import com.spamfilter.app.domain.PhoneNumberNormalizer

import android.content.Context
import com.spamfilter.app.data.providers.ProviderHttp
import com.spamfilter.app.data.providers.ProviderRegistry
import com.spamfilter.app.data.providers.ProviderRuntime
import com.spamfilter.app.data.providers.ProviderRuntimeSupport
import com.spamfilter.app.data.providers.SpamProvider
import com.spamfilter.app.data.providers.ProviderOutcome
import com.spamfilter.app.data.providers.toEvidence
import com.spamfilter.app.data.reputation.ProviderErrorKind
import com.spamfilter.app.data.reputation.ProviderState
import com.spamfilter.app.data.reputation.ReputationCategory
import com.spamfilter.app.data.reputation.ReputationEngine
import com.spamfilter.app.data.reputation.ReputationResult
import com.spamfilter.app.data.reputation.ReputationRisk
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

data class ServiceTestResult(
    val name: String,
    val ok: Boolean?,
    val detail: String,
    val errorKind: String? = null
)

enum class OnlineService(val id: String, val title: String) {
    QUIETTO("quietto", "Quietto"),
    PHONEBLOCK("phoneblock", "PhoneBlock"),
    TELLOWS("tellows", "Tellows"),
    SHOULD_I_ANSWER("shouldianswer", "Should I Answer"),
    IPQUALITYSCORE("ipqs", "IPQualityScore"),
    TWILIO("twilio", "Twilio/Nomorobo"),
    CAPTAINVERIFY("captainverify", "CaptainVerify"),
    NUMEROSICURO("numerosicuro", "NumeroSicuro"),
    CALLFILTER("callfilter", "CallFilter");

    companion object {
        val defaultOrder: List<OnlineService> = listOf(
            QUIETTO, PHONEBLOCK, TELLOWS, SHOULD_I_ANSWER,
            IPQUALITYSCORE, TWILIO, CAPTAINVERIFY, NUMEROSICURO, CALLFILTER
        )

        fun fromId(id: String): OnlineService? =
            values().firstOrNull { it.id == id.trim() }
    }
}

/**
 * Orchestratore del controllo online.
 *
 * - Cache centralizzata in memoria (scadenza, configurazione provider, limite elementi)
 *   e SQLite (stesso contenuto, scadenza esplicita).
 * - Deduplicazione delle richieste simultanee per lo stesso numero.
 * - Timeout complessivo, concorrenza limitata (pool fisso), cancellazione.
 * - Timeout/errori non vengono mai salvati come risultato negativo definitivo.
 * - I risultati positivi confermati vengono salvati nel database spam con fonte e scadenza.
 */
object OnlineLookup {
    private const val MEMORY_MAX_ENTRIES = 200
    private const val TTL_CONFIRMED_MS = 7L * 24 * 3600 * 1000
    private const val TTL_SUSPECTED_MS = 24L * 3600 * 1000
    private const val TTL_NO_REPORTS_MS = 12L * 3600 * 1000
    private const val TTL_UNKNOWN_MS = 6L * 3600 * 1000
    private const val SPAM_DB_TTL_MS = 30L * 24 * 3600 * 1000
    private const val HTTP_TIMEOUT_MS = 1500

    private data class MemEntry(
        val result: ReputationResult,
        val signature: String,
        val expiresAt: Long
    )

    private val memCache = object : LinkedHashMap<String, MemEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MemEntry>?): Boolean =
            size > MEMORY_MAX_ENTRIES
    }

    // Pool limitato: evitare thread senza limite.
    private val executor = Executors.newFixedThreadPool(4) { r ->
        Thread(r, "online-lookup").apply { isDaemon = true }
    }

    private val providerPool = Executors.newFixedThreadPool(6) { r ->
        Thread(r, "online-provider").apply { isDaemon = true }
    }

    private val inFlight = ConcurrentHashMap<String, FutureTask<ReputationResult>>()

    private fun cacheable(result: ReputationResult): Boolean =
        result.category != ReputationCategory.TIMEOUT &&
            result.category != ReputationCategory.SERVICE_ERROR &&
            !result.incomplete

    private fun ttlFor(result: ReputationResult): Long = when {
        result.risk.order >= ReputationRisk.PROBABLE_SPAM.order -> TTL_CONFIRMED_MS
        result.risk == ReputationRisk.SUSPECTED -> TTL_SUSPECTED_MS
        result.category == ReputationCategory.NO_REPORTS -> TTL_NO_REPORTS_MS
        else -> TTL_UNKNOWN_MS
    }

    private fun activeProviders(prefs: Prefs): List<SpamProvider> =
        prefs.serviceOrder
            .filter { prefs.isServiceEnabled(it) }
            .map { ProviderRegistry.provider(it) }
            .filter { it.isConfigured(prefs) }

    private fun signature(prefs: Prefs): String =
        ReputationEngine.cacheSignature(activeProviders(prefs).map { it.id })

    private fun memGet(key: String, signature: String, now: Long): ReputationResult? {
        synchronized(memCache) {
            val entry = memCache[key] ?: return null
            if (entry.expiresAt <= now || entry.signature != signature) {
                memCache.remove(key)
                return null
            }
            return entry.result.copy(fromCache = true)
        }
    }

    private fun memPut(key: String, signature: String, expiresAt: Long, result: ReputationResult) {
        synchronized(memCache) {
            memCache[key] = MemEntry(result.copy(fromCache = false), signature, expiresAt)
        }
    }

    /**
     * Esegue la ricerca con un tempo massimo, adatta a CallScreeningService.
     * Restituisce il risultato strutturato oppure null in caso di timeout totale.
     */
    fun lookupBlocking(
        context: Context,
        number: String,
        prefs: Prefs,
        timeoutMs: Long = 2500,
        forceRefresh: Boolean = false
    ): ReputationResult? {
        val app = context.applicationContext
        val deadline = System.currentTimeMillis() + timeoutMs.coerceAtLeast(1)
        val task = startOrJoin(app, number, prefs, forceRefresh, deadline) ?: return null
        return try {
            val wait = (deadline - System.currentTimeMillis()).coerceAtLeast(1)
            task.get(wait, TimeUnit.MILLISECONDS)
        } catch (_: Throwable) {
            // Una scadenza del chiamante non annulla la richiesta condivisa.
            null
        }
    }

    /** Compatibilità: restituisce l'etichetta solo se il risultato è spam. */
    fun lookup(context: Context, number: String, prefs: Prefs): String? {
        if (!prefs.onlineLookup || !prefs.onlineConsent) return null
        val res = lookupBlocking(context, number, prefs, timeoutMs = 2800) ?: return null
        return if (res.isSpam) res.primaryReason ?: "Spam online" else null
    }

    /** Avvia la richiesta o si unisce a una richiesta identica già in corso. */
    private fun startOrJoin(
        app: Context,
        number: String,
        prefs: Prefs,
        forceRefresh: Boolean,
        deadline: Long
    ): FutureTask<ReputationResult>? {
        if (!prefs.onlineLookup || !prefs.onlineConsent) return null
        if (Thread.currentThread().isInterrupted) return null
        val key = PhoneNumberNormalizer.canonicalKey(number) ?: return null
        val e164 = toE164(number) ?: return null
        val sig = signature(prefs)
        val now = System.currentTimeMillis()

        if (!forceRefresh) {
            memGet(key, sig, now)?.let { return completed(it) }
            val db = Db.get(app)
            val cached = db.getCachedReputation(key)
            if (cached != null && cached.signature == sig && cached.expiresAt > now &&
                loadedFromCacheIsValid(cached.result) && cacheable(cached.result)
            ) {
                memPut(key, sig, cached.expiresAt, cached.result)
                return completed(cached.result.copy(fromCache = true))
            }
        }

        val flightKey = "$key|$sig"
        var created = false
        val task = inFlight.computeIfAbsent(flightKey) {
            created = true
            FutureTask<ReputationResult> { compute(app, key, e164, number, prefs, sig, deadline) }
        }
        if (created) {
            executor.execute {
                try {
                    task.run()
                } finally {
                    inFlight.remove(flightKey, task)
                }
            }
        }
        return task
    }

    private fun loadedFromCacheIsValid(result: ReputationResult): Boolean =
        result.category != ReputationCategory.TIMEOUT &&
            result.category != ReputationCategory.SERVICE_ERROR &&
            !result.incomplete

    private fun completed(result: ReputationResult): FutureTask<ReputationResult> {
        val task = FutureTask<ReputationResult> { result }
        task.run()
        return task
    }

    private fun compute(
        app: Context,
        key: String,
        e164: String,
        rawNumber: String,
        prefs: Prefs,
        sig: String,
        deadline: Long
    ): ReputationResult {
        val providers = activeProviders(prefs)
        val evidences = ArrayList<com.spamfilter.app.data.reputation.ProviderEvidence>()
        var confirmedBy: SpamProvider? = null
        val service = java.util.concurrent.ExecutorCompletionService<Pair<SpamProvider, ProviderOutcome>>(
            providerPool
        )
        val tasks = ArrayList<java.util.concurrent.Future<Pair<SpamProvider, ProviderOutcome>>>()
        for (provider in providers) {
            if (provider.service == OnlineService.QUIETTO &&
                !prefs.reserveQuiettoRequest()
            ) {
                evidences.add(
                    provider.toEvidence(
                        ProviderOutcome.error(ProviderErrorKind.RATE_LIMIT, "Quota mensile raggiunta")
                    )
                )
                continue
            }
            tasks.add(service.submit(java.util.concurrent.Callable {
                provider to ProviderRuntime.execute(provider, e164, prefs)
            }))
        }
        var received = 0
        var interrupted = false
        var outOfTime = false
        while (received < tasks.size) {
            if (Thread.currentThread().isInterrupted) {
                interrupted = true
                break
            }
            // Aspetta i servizi ancora in corso fino al tempo massimo, non solo 300 ms.
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0) {
                outOfTime = true
                break
            }
            val done = try {
                service.poll(remaining, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                interrupted = true
                break
            }
            if (done == null) {
                outOfTime = true
                break
            }
            received++
            val (provider, outcome) = try {
                done.get()
            } catch (_: Throwable) {
                continue
            }
            evidences.add(provider.toEvidence(outcome))
            if (outcome.state == ProviderState.CONFIRMED_SPAM) {
                confirmedBy = provider
                break
            }
        }
        // I provider non ancora finiti non servono più: libera subito thread e rete.
        for (t in tasks) t.cancel(true)

        if (interrupted) {
            return ReputationEngine.combine(e164, evidences).copy(
                category = ReputationCategory.TIMEOUT,
                risk = ReputationRisk.UNKNOWN,
                incomplete = true
            )
        }

        val combined = ReputationEngine.combine(e164, evidences)
        // Se il tempo massimo ha tagliato qualche servizio, il risultato non è definitivo:
        // non va salvato in cache come "nessuna segnalazione".
        val result = if (outOfTime) combined.copy(incomplete = true) else combined
        if (cacheable(result)) {
            val expiresAt = System.currentTimeMillis() + ttlFor(result)
            memPut(key, sig, expiresAt, result)
            runCatching { Db.get(app).putReputationCache(key, result, sig, expiresAt) }
        }
        if (confirmedBy != null && result.risk.order >= ReputationRisk.PROBABLE_SPAM.order) {
            val label = result.primaryReason ?: "Spam online"
            runCatching {
                Db.get(app).mergeSpam(
                    entries = mapOf(key to label),
                    source = "online:${confirmedBy.id}",
                    origin = "online",
                    confidence = result.confidence.toDouble(),
                    reports = result.reports,
                    expiresAt = System.currentTimeMillis() + SPAM_DB_TTL_MS
                )
                SpamRepository.invalidate()
            }
        }
        return result
    }

    /**
     * Verifica la raggiungibilità dei servizi e la validità delle credenziali.
     * Distingue errori di autenticazione, errori di rete e risposte senza segnalazioni.
     */
    fun testServices(
        prefs: Prefs,
        quiettoKey: String,
        phoneblockToken: String,
        ipqsKey: String,
        twilioSid: String,
        twilioToken: String,
        captainKey: String
    ): List<ServiceTestResult> {
        // Snapshot non persistente, indipendente dalle chiamate in corso.
        val testPrefs = Prefs(prefs.appContext, mapOf(
            "quietto_key" to quiettoKey, "phoneblock_token" to phoneblockToken,
            "ipqs_key" to ipqsKey, "twilio_sid" to twilioSid,
            "twilio_token" to twilioToken, "captain_key" to captainKey
        ))
            val out = ArrayList<ServiceTestResult>()
            for (svc in prefs.serviceOrder) {
                val provider = ProviderRegistry.provider(svc)
                if (!prefs.isServiceEnabled(svc)) {
                    out.add(ServiceTestResult(svc.title, null, "Disabilitato"))
                    continue
                }
                val outcome = if (!provider.isConfigured(testPrefs)) {
                    ProviderOutcome.error(ProviderErrorKind.CONFIG, "Non configurato")
                } else {
                    ProviderRuntime.testProvider(provider, testPrefs)
                }
                val ok: Boolean? = when (outcome.state) {
                    ProviderState.CONFIRMED_SPAM, ProviderState.SUSPECTED,
                    ProviderState.NO_REPORTS, ProviderState.UNKNOWN -> true
                    ProviderState.INCOMPLETE -> null
                    ProviderState.TIMEOUT, ProviderState.ERROR -> false
                }
                val detail = when (outcome.state) {
                    ProviderState.CONFIRMED_SPAM -> "Raggiungibile · numero di prova segnalato (${outcome.label ?: "spam"})"
                    ProviderState.SUSPECTED -> "Raggiungibile · numero di prova sospetto"
                    ProviderState.NO_REPORTS -> "Raggiungibile · nessuna segnalazione per il numero di prova"
                    ProviderState.UNKNOWN -> "Raggiungibile · ${outcome.detail ?: "risposta senza classificazione"}"
                    ProviderState.INCOMPLETE -> "Risposta incompleta: ${outcome.detail ?: "dati mancanti"}"
                    ProviderState.TIMEOUT -> "Timeout: servizio non raggiungibile"
                    ProviderState.ERROR -> when (outcome.error) {
                        ProviderErrorKind.AUTH -> "Autenticazione non valida: ${outcome.detail ?: "chiave rifiutata"}"
                        ProviderErrorKind.NETWORK -> "Errore di rete: ${outcome.detail ?: "non raggiungibile"}"
                        ProviderErrorKind.RATE_LIMIT -> "Limite o credito esaurito: ${outcome.detail ?: "quota"}"
                        ProviderErrorKind.PARSING -> "Risposta non valida dal servizio"
                        ProviderErrorKind.CONFIG -> "Non configurato"
                        ProviderErrorKind.CIRCUIT_OPEN -> "Temporaneamente sospeso dopo errori ripetuti"
                        else -> "Errore del servizio: ${outcome.detail ?: "HTTP"}"
                    }
                }
                out.add(
                    ServiceTestResult(
                        svc.title, ok, detail,
                        if (outcome.error != ProviderErrorKind.NONE) outcome.error.name else null
                    )
                )
            }
            return out
    }

    fun diagnostics(prefs: Prefs) = ProviderRuntime.diagnostics(prefs)

    /** Rimuove il verdetto in cache per un numero, per forzare un nuovo controllo. */
    fun clearCached(context: Context, number: String) {
        val key = PhoneNumberNormalizer.canonicalKey(number) ?: return
        synchronized(memCache) { memCache.remove(key) }
        Db.get(context).clearCached(key)
    }

    fun clearMemoryCache() {
        synchronized(memCache) { memCache.clear() }
    }

    fun toE164(number: String): String? = PhoneNumberNormalizer.toE164(number)

    /** Usato solo per compatibilità con test e chiamate legacy. */
    internal fun httpGetForTest(url: String, headers: Map<String, String> = emptyMap()): String =
        ProviderHttp.get(url, headers, HTTP_TIMEOUT_MS)
}
