package com.spamfilter.app.data.providers

import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.reputation.ProviderErrorKind
import com.spamfilter.app.data.reputation.ProviderState
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Stato diagnostico di un servizio, mostrato nelle impostazioni. */
data class ProviderDiagnostics(
    val id: String,
    val name: String,
    val enabled: Boolean,
    val configured: Boolean,
    val reachable: Boolean?,
    val lastCheck: Long,
    val avgResponseMs: Long,
    val requests: Int,
    val quotaRemaining: Int?,
    val lastError: String,
    val circuitOpen: Boolean
)

/**
 * Esecuzione controllata dei provider: timeout per servizio, concorrenza limitata,
 * rate limiting, backoff esponenziale e circuit breaker.
 */
object ProviderRuntime {
    private const val PROVIDER_TIMEOUT_MS = 2500L
    private const val FAILURE_THRESHOLD = 3
    private const val BASE_BACKOFF_MS = 60_000L
    private const val MAX_BACKOFF_MS = 30 * 60_000L

    private val executor = Executors.newFixedThreadPool(6) { r ->
        Thread(r, "provider-call").apply { isDaemon = true }
    }

    fun execute(provider: SpamProvider, e164: String, prefs: Prefs): ProviderOutcome {
        if (Thread.currentThread().isInterrupted) return ProviderOutcome.timeout()
        val now = System.currentTimeMillis()
        val openUntil = prefs.providerOpenUntil(provider.id)
        if (openUntil > now) {
            return ProviderOutcome.error(ProviderErrorKind.CIRCUIT_OPEN, "Servizio sospeso fino a ${(openUntil - now) / 1000}s")
        }
        if (!provider.isConfigured(prefs)) {
            return ProviderOutcome.error(ProviderErrorKind.CONFIG, "Non configurato")
        }
        ProviderRuntimeSupport.throttle(provider.id, provider.minIntervalMs)
        val started = System.currentTimeMillis()
        val outcome = try {
            val future = executor.submit<ProviderOutcome> { provider.lookup(e164, prefs) }
            future.get(PROVIDER_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (_: java.util.concurrent.TimeoutException) {
            ProviderOutcome.timeout()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            ProviderOutcome.timeout()
        } catch (e: Throwable) {
            ProviderHttp.mapException(e.cause ?: e)
        }
        record(prefs, provider.id, outcome, System.currentTimeMillis() - started)
        return outcome
    }

    private fun record(prefs: Prefs, id: String, outcome: ProviderOutcome, elapsedMs: Long) {
        val requests = prefs.providerRequests(id) + 1
        val total = prefs.providerTotalMs(id) + elapsedMs.coerceAtLeast(0)
        prefs.recordProviderCall(id, requests, total, System.currentTimeMillis())
        val failure = outcome.state == ProviderState.TIMEOUT || outcome.state == ProviderState.ERROR ||
            outcome.state == ProviderState.INCOMPLETE
        // Un 429 (limite richieste) non è un guasto del servizio: non apre il circuito.
        if (failure && outcome.error == ProviderErrorKind.RATE_LIMIT) {
            prefs.setProviderLastError(id, outcome.error.title.take(120))
            prefs.setProviderOpenUntil(id, 0L)
        } else if (failure) {
            val failures = prefs.providerFailures(id) + 1
            prefs.setProviderFailures(id, failures)
            val backoff = if (failures >= FAILURE_THRESHOLD) {
                val exp = (failures - FAILURE_THRESHOLD).coerceAtMost(6)
                (BASE_BACKOFF_MS shl exp).coerceAtMost(MAX_BACKOFF_MS)
            } else 0L
            prefs.setProviderOpenUntil(id, if (backoff > 0) System.currentTimeMillis() + backoff else 0L)
            prefs.setProviderLastError(
                id,
                (outcome.error.title.ifBlank { outcome.detail ?: "Errore" }).take(120)
            )
        } else {
            prefs.setProviderFailures(id, 0)
            prefs.setProviderOpenUntil(id, 0L)
            prefs.setProviderLastError(id, "")
        }
    }

    fun diagnostics(prefs: Prefs): List<ProviderDiagnostics> {
        val now = System.currentTimeMillis()
        return prefs.serviceOrder.map { svc ->
            val provider = ProviderRegistry.provider(svc)
            val enabled = prefs.isServiceEnabled(svc)
            val requests = prefs.providerRequests(provider.id)
            val total = prefs.providerTotalMs(provider.id)
            val lastError = prefs.providerLastError(provider.id)
            val lastCheck = prefs.providerLastCheck(provider.id)
            ProviderDiagnostics(
                id = provider.id,
                name = provider.name,
                enabled = enabled,
                configured = provider.isConfigured(prefs),
                reachable = when {
                    lastCheck == 0L -> null
                    lastError.isNotEmpty() && lastError != ProviderErrorKind.CIRCUIT_OPEN.title -> false
                    else -> true
                },
                lastCheck = lastCheck,
                avgResponseMs = if (requests > 0) total / requests else 0,
                requests = requests,
                quotaRemaining = if (svc == com.spamfilter.app.data.OnlineService.QUIETTO) {
                    (Prefs.QUIETTO_MONTHLY_LIMIT - prefs.currentQuiettoCount()).coerceAtLeast(0)
                } else null,
                lastError = lastError,
                circuitOpen = prefs.providerOpenUntil(provider.id) > now
            )
        }
    }

    /** Esegue una verifica diagnostica senza usare la cache e senza salvare risultati nel database spam. */
    fun testProvider(provider: SpamProvider, prefs: Prefs): ProviderOutcome {
        val number = TEST_NUMBER
        if (!provider.isConfigured(prefs)) {
            return ProviderOutcome.error(ProviderErrorKind.CONFIG, "Non configurato")
        }
        val outcome = execute(provider, number, prefs)
        return outcome
    }

    const val TEST_NUMBER = "+393331234567"
}
