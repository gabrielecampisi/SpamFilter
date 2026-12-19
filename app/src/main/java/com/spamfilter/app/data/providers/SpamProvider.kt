package com.spamfilter.app.data.providers

import com.spamfilter.app.data.OnlineService
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.reputation.ProviderErrorKind
import com.spamfilter.app.data.reputation.ProviderEvidence
import com.spamfilter.app.data.reputation.ProviderState
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/** Esito di un singolo provider. */
data class ProviderOutcome(
    val state: ProviderState,
    val label: String? = null,
    val category: String? = null,
    val reports: Int? = null,
    val confidence: Float = 0.5f,
    val error: ProviderErrorKind = ProviderErrorKind.NONE,
    val detail: String? = null,
    val official: Boolean = false
) {
    companion object {
        fun noReports() = ProviderOutcome(ProviderState.NO_REPORTS, confidence = 0.6f)
        fun unknown() = ProviderOutcome(ProviderState.UNKNOWN, confidence = 0.2f)
        fun error(kind: ProviderErrorKind, detail: String? = null) =
            ProviderOutcome(ProviderState.ERROR, error = kind, detail = detail, confidence = 0f)

        fun timeout() =
            ProviderOutcome(ProviderState.TIMEOUT, error = ProviderErrorKind.NETWORK, detail = "Timeout", confidence = 0f)

        fun incomplete(detail: String? = null) =
            ProviderOutcome(ProviderState.INCOMPLETE, detail = detail, confidence = 0.1f)
    }
}

/** Interfaccia comune a tutti i servizi online. */
interface SpamProvider {
    val service: OnlineService
    val id: String get() = service.id
    val name: String get() = service.title

    /** Servizi che possono generare costi sono disattivati per impostazione predefinita. */
    val paid: Boolean get() = false
    val defaultEnabled: Boolean get() = !paid
    val official: Boolean get() = false

    fun isConfigured(prefs: Prefs): Boolean = true

    /** Numero minimo di millisecondi tra due richieste allo stesso servizio. */
    val minIntervalMs: Long get() = 300L

    fun lookup(e164: String, prefs: Prefs): ProviderOutcome
}

class ProviderHttpException(
    val code: Int,
    val body: String? = null
) : Exception("HTTP $code")

class ProviderAuthException(message: String) : Exception(message)

/**
 * Client HTTP con vincoli di sicurezza: solo HTTPS, timeout, limite dimensione risposta,
 * nessun header sensibile inoltrato su host diversi.
 */
object ProviderHttp {
    const val MAX_RESPONSE_BYTES = 512 * 1024
    const val DEFAULT_TIMEOUT_MS = 1800

    fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Int = DEFAULT_TIMEOUT_MS
    ): String {
        val parsed = URL(url)
        if (!parsed.protocol.equals("https", ignoreCase = true)) {
            throw IllegalArgumentException("Solo HTTPS")
        }
        val conn = (parsed.openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "SpamFilter/1.0")
            for ((k, v) in headers) setRequestProperty(k, v)
        }
        try {
            conn.connect()
            var code = conn.responseCode
            var redirects = 0
            while (code in 300..399 && redirects < 3) {
                val location = conn.getHeaderField("Location") ?: break
                val next = URL(parsed, location)
                if (!next.protocol.equals("https", ignoreCase = true) ||
                    next.host != parsed.host
                ) {
                    throw ProviderHttpException(code, "Redirect non consentito")
                }
                conn.disconnect()
                val hop = (next.openConnection() as HttpURLConnection).apply {
                    connectTimeout = timeoutMs
                    readTimeout = timeoutMs
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "SpamFilter/1.0")
                    for ((k, v) in headers) setRequestProperty(k, v)
                }
                hop.connect()
                if (hop.responseCode in 200..299) {
                    return readLimited(hop)
                }
                code = hop.responseCode
                redirects++
                if (code !in 200..299) {
                    return readError(hop, code)
                }
            }
            if (code !in 200..299) {
                readError(conn, code)
            }
            return readLimited(conn)
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun readError(conn: HttpURLConnection, code: Int): Nothing {
        val body = runCatching {
            conn.errorStream?.use { stream ->
                val bytes = ByteArray(512)
                val size = stream.read(bytes)
                if (size > 0) String(bytes, 0, size, Charsets.UTF_8) else null
            }
        }.getOrNull()
        conn.disconnect()
        throw ProviderHttpException(code, body)
    }

    private fun readLimited(conn: HttpURLConnection): String {
        conn.inputStream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > MAX_RESPONSE_BYTES) throw ProviderHttpException(413, "Risposta troppo grande")
                out.write(buf, 0, n)
            }
            conn.disconnect()
            return out.toString(Charsets.UTF_8.name())
        }
    }

    fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    /** Converte eccezioni HTTP in esiti espliciti, distinguendo auth, rete e rate limit. */
    fun mapException(e: Throwable): ProviderOutcome = when (e) {
        is ProviderAuthException -> ProviderOutcome.error(ProviderErrorKind.AUTH, e.message)
        is ProviderHttpException -> when (e.code) {
            401, 403 -> ProviderOutcome.error(ProviderErrorKind.AUTH, "HTTP ${e.code}")
            429 -> ProviderOutcome.error(ProviderErrorKind.RATE_LIMIT, "HTTP 429")
            else -> ProviderOutcome.error(ProviderErrorKind.HTTP, "HTTP ${e.code}")
        }
        is java.net.SocketTimeoutException -> ProviderOutcome.timeout()
        is java.net.UnknownHostException, is java.net.ConnectException -> ProviderOutcome.error(ProviderErrorKind.NETWORK, "Rete non disponibile")
        is org.json.JSONException -> ProviderOutcome.error(ProviderErrorKind.PARSING, "Risposta non valida")
        else -> ProviderOutcome.error(ProviderErrorKind.NETWORK, e.message?.take(80))
    }
}

/**
 * Adapter concreto: delega la chiamata e la lettura della risposta al provider,
 * applica intervallo minimo tra richieste (rate limiting semplice).
 */
object ProviderRuntimeSupport {
    private val lastCall = ConcurrentHashMap<String, Long>()

    fun throttle(id: String, minIntervalMs: Long) {
        val now = System.currentTimeMillis()
        val prev = lastCall.put(id, now)
        if (prev != null) {
            val wait = minIntervalMs - (now - prev)
            if (wait > 0) {
                try {
                    Thread.sleep(wait.coerceAtMost(600))
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
        }
    }
}

fun SpamProvider.toEvidence(outcome: ProviderOutcome): ProviderEvidence =
    ProviderEvidence(
        sourceId = id,
        sourceName = name,
        state = outcome.state,
        label = outcome.label,
        category = outcome.category,
        reports = outcome.reports,
        confidence = outcome.confidence,
        error = outcome.error,
        official = official || outcome.official
    )
