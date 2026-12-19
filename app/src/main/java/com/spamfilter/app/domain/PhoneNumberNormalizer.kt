package com.spamfilter.app.domain

enum class NumberKind { E164, SHORT, ALPHANUMERIC, INVALID, EMPTY }

data class NormalizedPhone(
    val raw: String,
    val key: String?,
    val e164: String?,
    val national: String?,
    val kind: NumberKind
) {
    val isPhone: Boolean get() = kind == NumberKind.E164
}

/**
 * Normalizzazione unica dei numeri telefonici.
 * - Numeri italiani e internazionali in E.164 quando possibile.
 * - Preserva lo zero iniziale dei numeri fissi italiani (+39 02...).
 * - Numeri brevi e mittenti alfanumerici hanno chiavi separate.
 * - Nessuna equivalenza basata sulle ultime 9 cifre.
 */
object PhoneNumberNormalizer {
    private const val ITALY_PREFIX = "39"

    fun digits(value: String): String = value.filter { it.isDigit() }

    fun normalize(raw: String): NormalizedPhone {
        val original = raw.trim()
        if (original.isEmpty()) {
            return NormalizedPhone(original, null, null, null, NumberKind.EMPTY)
        }

        val compact = original.filterNot { ch ->
            ch.isWhitespace() || ch == '(' || ch == ')' || ch == '-' || ch == '.' || ch == '/'
        }

        if (compact.any { it.isLetter() }) {
            val valid = compact.length in 1..20 && compact.all { it.isLetterOrDigit() || it == '+' }
            return if (valid) {
                NormalizedPhone(
                    original, "alpha:${compact.uppercase()}", null, null, NumberKind.ALPHANUMERIC
                )
            } else {
                NormalizedPhone(original, null, null, null, NumberKind.INVALID)
            }
        }

        // Non trasformare jolly, codici USSD o input malformati in numeri reali.
        if (compact.removePrefix("+").any { it !in '0'..'9' }) {
            return NormalizedPhone(original, null, null, null, NumberKind.INVALID)
        }
        val hasPlus = compact.startsWith("+")
        val d = digits(compact)
        if (d.isEmpty()) {
            return NormalizedPhone(original, null, null, null, NumberKind.INVALID)
        }

        // Numeri brevi nazionali (es. 112, 1234). Non hanno prefisso internazionale.
        if (!hasPlus && !d.startsWith("00") && d.length <= 6) {
            val key = "short:$d"
            return NormalizedPhone(original, key, null, null, NumberKind.SHORT)
        }

        val internationalDigits: String? = when {
            hasPlus -> d
            d.startsWith("00") -> d.drop(2).takeIf { it.isNotEmpty() }
            // Già con prefisso 39 (es. 393331234567), ma non un numero nazionale che inizia per 39.
            d.startsWith(ITALY_PREFIX) && d.length >= 11 -> d
            // Numero nazionale italiano: cellulare (3...) o fisso (0...).
            d.startsWith("3") || d.startsWith("0") -> ITALY_PREFIX + d
            else -> null
        }

        if (internationalDigits == null || !isValidE164Digits(internationalDigits)) {
            return NormalizedPhone(original, null, null, null, NumberKind.INVALID)
        }

        val e164 = "+$internationalDigits"
        val national = if (internationalDigits.startsWith(ITALY_PREFIX)) {
            internationalDigits.removePrefix(ITALY_PREFIX)
        } else {
            null
        }
        return NormalizedPhone(original, e164, e164, national, NumberKind.E164)
    }

    fun canonicalKey(raw: String): String? = normalize(raw).key

    fun toE164(raw: String): String? = normalize(raw).e164

    fun isItalianPhone(raw: String): Boolean {
        val n = normalize(raw)
        return n.kind == NumberKind.E164 && n.e164?.startsWith("+$ITALY_PREFIX") == true
    }

    /** Chiave storica a 9 cifre. Usata solo per distinguere dati legacy, mai per il blocco. */
    fun legacyNineDigitKey(raw: String): String? {
        val d = digits(raw)
        return if (d.length >= 9) d.takeLast(9) else null
    }

    private fun isValidE164Digits(d: String): Boolean {
        if (d.length !in 8..15) return false
        if (d.first() == '0') return false
        if (d.startsWith(ITALY_PREFIX)) {
            val national = d.removePrefix(ITALY_PREFIX)
            if (national.length !in 6..11) return false
        }
        return true
    }
}
