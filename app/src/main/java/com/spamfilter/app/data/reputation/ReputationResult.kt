package com.spamfilter.app.data.reputation

/**
 * Categoria esplicita di una verifica di reputazione.
 * Un timeout o un errore non sono mai considerati "nessuna segnalazione".
 */
enum class ReputationCategory(val title: String) {
    CONFIRMED_SPAM("Spam confermato"),
    SUSPECTED("Numero sospetto"),
    UNKNOWN_NUMBER("Numero sconosciuto"),
    NO_REPORTS("Nessuna segnalazione trovata"),
    INCOMPLETE("Verifica incompleta"),
    TIMEOUT("Timeout"),
    SERVICE_ERROR("Errore del servizio")
}

/**
 * Livelli di rischio ordinati dal più basso al più alto.
 * Le soglie sono spiegabili tramite i pesi delle evidenze.
 */
enum class ReputationRisk(val title: String) {
    RELIABLE("Affidabile"),
    UNKNOWN("Sconosciuto"),
    SUSPECTED("Sospetto"),
    PROBABLE_SPAM("Spam probabile"),
    CONFIRMED_SPAM("Spam confermato"),
    POSSIBLE_SCAM("Possibile truffa");

    val order: Int get() = ordinal

    companion object {
        fun fromId(id: String?): ReputationRisk =
            values().firstOrNull { it.name.equals(id?.trim(), ignoreCase = true) }
                ?: PROBABLE_SPAM

        /** Livelli che l'utente può scegliere come soglia di rifiuto. */
        val thresholdChoices: List<ReputationRisk> = listOf(SUSPECTED, PROBABLE_SPAM, CONFIRMED_SPAM)
    }
}

enum class ProviderState(val title: String) {
    CONFIRMED_SPAM("Spam confermato"),
    SUSPECTED("Sospetto"),
    NO_REPORTS("Nessuna segnalazione"),
    UNKNOWN("Sconosciuto"),
    INCOMPLETE("Verifica incompleta"),
    TIMEOUT("Timeout"),
    ERROR("Errore")
}

enum class ProviderErrorKind(val title: String) {
    NONE(""),
    AUTH("Autenticazione non valida"),
    NETWORK("Errore di rete"),
    HTTP("Errore HTTP"),
    RATE_LIMIT("Limite richieste raggiunto"),
    PARSING("Risposta non valida"),
    CONFIG("Non configurato"),
    CIRCUIT_OPEN("Servizio temporaneamente sospeso")
}

/** Evidenza restituita da una fonte. */
data class ProviderEvidence(
    val sourceId: String,
    val sourceName: String,
    val state: ProviderState,
    val label: String? = null,
    val category: String? = null,
    val reports: Int? = null,
    val confidence: Float = 0.5f,
    val error: ProviderErrorKind = ProviderErrorKind.NONE,
    val official: Boolean = false,
    val expired: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
    val expiresAt: Long = timestamp + DEFAULT_TTL_MS
) {
    val usable: Boolean
        get() = !expired && state != ProviderState.TIMEOUT && state != ProviderState.ERROR &&
            state != ProviderState.INCOMPLETE && state != ProviderState.UNKNOWN &&
            error == ProviderErrorKind.NONE

    companion object {
        const val DEFAULT_TTL_MS = 7L * 24 * 3600 * 1000
    }
}

/** Risultato strutturato di una verifica di reputazione. */
data class ReputationResult(
    val number: String,
    val category: ReputationCategory,
    val risk: ReputationRisk,
    val sources: List<ProviderEvidence>,
    val evidenceLabels: List<String>,
    val reports: Int?,
    val lastCheck: Long,
    val confidence: Float,
    val fromCache: Boolean = false,
    val incomplete: Boolean = false
) {
    val isSpam: Boolean
        get() = risk.order >= ReputationRisk.PROBABLE_SPAM.order

    val primaryReason: String?
        get() = evidenceLabels.firstOrNull()
}

/**
 * Calcola rischio e affidabilità dalle evidenze realmente disponibili.
 * Pesi: regola personale 100, fonte ufficiale 90, più fonti indipendenti 80,
 * segnalazione singola 50, euristica 30, fonte scaduta 10.
 * Non vengono mostrate percentuali di certezza.
 */
object ReputationEngine {
    const val WEIGHT_PERSONAL_RULE = 100
    const val WEIGHT_OFFICIAL = 90
    const val WEIGHT_MULTIPLE = 80
    const val WEIGHT_SINGLE = 50
    const val WEIGHT_HEURISTIC = 30
    const val WEIGHT_EXPIRED = 10

    fun score(evidences: List<ProviderEvidence>): Int {
        if (evidences.isEmpty()) return 0
        var total = 0
        val spamSources = evidences.filter {
            it.state == ProviderState.CONFIRMED_SPAM || it.state == ProviderState.SUSPECTED
        }
        for (e in spamSources) {
            val weight = when {
                e.expired -> WEIGHT_EXPIRED
                e.state == ProviderState.SUSPECTED && (e.reports ?: 0) <= 1 -> WEIGHT_SINGLE
                e.official -> WEIGHT_OFFICIAL
                else -> WEIGHT_SINGLE
            }
            total += weight
        }
        if (spamSources.count { !it.expired && it.state == ProviderState.CONFIRMED_SPAM } >= 2) {
            total += WEIGHT_MULTIPLE
        }
        return total.coerceAtMost(100)
    }

    fun riskFromScore(score: Int): ReputationRisk = when {
        score >= 90 -> ReputationRisk.CONFIRMED_SPAM
        score >= 70 -> ReputationRisk.PROBABLE_SPAM
        score >= 40 -> ReputationRisk.SUSPECTED
        score in 1..39 -> ReputationRisk.UNKNOWN
        else -> ReputationRisk.UNKNOWN
    }

    fun combine(
        number: String,
        evidences: List<ProviderEvidence>,
        now: Long = System.currentTimeMillis()
    ): ReputationResult {
        val usable = evidences.map { e ->
            if (!e.expired && e.expiresAt <= now) e.copy(expired = true) else e
        }
        val score = score(usable)
        val confirmed = usable.filter { it.state == ProviderState.CONFIRMED_SPAM && !it.expired }
        val suspected = usable.filter { it.state == ProviderState.SUSPECTED && !it.expired }
        val errors = usable.filter {
            it.state == ProviderState.ERROR || it.state == ProviderState.TIMEOUT ||
                it.state == ProviderState.INCOMPLETE || it.error != ProviderErrorKind.NONE
        }
        val noReports = usable.count { it.state == ProviderState.NO_REPORTS }

        val risk = riskFromScore(score)
        val category = when {
            confirmed.isNotEmpty() -> {
                val scam = confirmed.any {
                    val t = ((it.label ?: "") + " " + (it.category ?: "")).lowercase()
                    t.contains("truff") || t.contains("fraud") || t.contains("phishing")
                }
                if (scam) ReputationCategory.CONFIRMED_SPAM else ReputationCategory.CONFIRMED_SPAM
            }
            suspected.isNotEmpty() -> ReputationCategory.SUSPECTED
            usable.any { it.usable } && noReports > 0 && errors.isEmpty() ->
                ReputationCategory.NO_REPORTS
            errors.isNotEmpty() && noReports == 0 ->
                if (usable.any { it.state == ProviderState.TIMEOUT }) {
                    ReputationCategory.TIMEOUT
                } else if (usable.all { it.error == ProviderErrorKind.AUTH || it.state == ProviderState.ERROR }) {
                    ReputationCategory.SERVICE_ERROR
                } else ReputationCategory.INCOMPLETE
            usable.any { it.usable && it.state == ProviderState.UNKNOWN } ->
                ReputationCategory.UNKNOWN_NUMBER
            errors.isNotEmpty() -> ReputationCategory.INCOMPLETE
            else -> ReputationCategory.UNKNOWN_NUMBER
        }

        val labels = (confirmed + suspected + usable.filter { it.state == ProviderState.UNKNOWN })
            .sortedByDescending { if (it.state == ProviderState.CONFIRMED_SPAM) it.confidence else it.confidence * 0.5f }
            .mapNotNull { e -> e.label?.takeIf { it.isNotBlank() } }
            .distinct()

        val confidence = when {
            confirmed.isNotEmpty() -> (confirmed.maxOf { it.confidence } + confirmed.size * 0.05f).coerceAtMost(1f)
            suspected.isNotEmpty() -> suspected.maxOf { it.confidence }.coerceIn(0.1f, 0.9f)
            noReports > 0 -> 0.6f
            else -> 0.2f
        }
        val reports = usable.mapNotNull { it.reports }.takeIf { it.isNotEmpty() }?.sum()

        return ReputationResult(
            number = number,
            category = category,
            risk = if (category == ReputationCategory.CONFIRMED_SPAM && risk.order < ReputationRisk.PROBABLE_SPAM.order) {
                ReputationRisk.PROBABLE_SPAM
            } else risk,
            sources = usable,
            evidenceLabels = labels,
            reports = reports,
            lastCheck = now,
            confidence = confidence,
            incomplete = errors.isNotEmpty() && confirmed.isEmpty(),
            fromCache = false
        )
    }

    fun cacheSignature(providerIds: List<String>): String =
        providerIds.joinToString(",")
}
