package com.spamfilter.app.data
import com.spamfilter.app.domain.NumberKind
import com.spamfilter.app.domain.PhoneNumberNormalizer

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

data class NumberRule(val id: Long, val pattern: String, val label: String)
data class RuleEntry(val id: Long, val number: String, val label: String)

enum class ContactState { KNOWN, NOT_FOUND, UNAVAILABLE }

data class ContactLookup(val state: ContactState, val name: String? = null)

enum class RuleType(val id: String, val title: String, val placeholder: String, val example: String) {
    EXACT("exact", "Numero esatto", "+393331234567", "+393331234567"),
    PREFIX("prefix", "Prefisso", "+39333", "+393331234567"),
    WILDCARD("wildcard", "Jolly", "+39333*", "+393331234567"),
    RANGE("range", "Intervallo", "3900000000-3909999999", "3901234567"),
    REGEX("regex", "Espressione regolare", "regex:^\\+39333.*$", "+393331234567");

    companion object {
        fun fromId(id: String): RuleType = values().firstOrNull { it.id == id } ?: EXACT
    }
}

data class RuleCheck(
    val valid: Boolean,
    val message: String? = null,
    val storedPattern: String? = null,
    val warning: String? = null
)

object RuleEngine {
    private const val MAX_PATTERN_LENGTH = 120

    fun detectType(pattern: String): RuleType {
        val p = pattern.trim()
        if (p.startsWith("regex:", true)) return RuleType.REGEX
        if (p.startsWith("prefix:", true)) return RuleType.PREFIX
        if (p.contains('-') && p.split('-').let { it.size == 2 && it.all { s -> s.isNotEmpty() && s.all(Char::isDigit) } }) {
            return RuleType.RANGE
        }
        if (p.contains('*') || p.contains('#')) return RuleType.WILDCARD
        return RuleType.EXACT
    }

    fun validate(type: RuleType, rawInput: String, wildcardsEnabled: Boolean = true): RuleCheck {
        val input = rawInput.trim()
        if (input.isEmpty()) return RuleCheck(false, "Inserisci un valore")
        if (input.length > MAX_PATTERN_LENGTH) return RuleCheck(false, "Regola troppo lunga")
        return when (type) {
            RuleType.EXACT -> {
                val key = PhoneNumberNormalizer.canonicalKey(input)
                if (key == null) RuleCheck(false, "Numero non valido")
                else RuleCheck(true, storedPattern = key)
            }
            RuleType.PREFIX -> {
                val cleaned = input.removePrefix("prefix:").trim()
                val hasPlus = cleaned.startsWith("+")
                val d = PhoneNumberNormalizer.digits(cleaned)
                val normalized = when {
                    hasPlus -> d
                    d.startsWith("00") -> d.drop(2)
                    d.startsWith("39") -> d
                    d.startsWith("0") || d.startsWith("3") -> "39$d"
                    else -> d
                }
                if (normalized.length !in 3..15 || normalized.any { !it.isDigit() }) {
                    RuleCheck(false, "Prefisso non valido: usa almeno 3 cifre, ad esempio +39333")
                } else {
                    val check = input.removePrefix("prefix:").trim()
                    val extraChars = check.any { !(it.isDigit() || it == '+' || it == ' ' || it == '-' || it == '(' || it == ')') }
                    if (extraChars) RuleCheck(false, "Il prefisso può contenere solo cifre, +, spazi e trattini")
                    else {
                        val warning = if (normalized.length < 5) "Prefisso molto ampio: può bloccare molti numeri" else null
                        RuleCheck(true, storedPattern = "prefix:$normalized", warning = warning)
                    }
                }
            }
            RuleType.WILDCARD -> {
                if (!wildcardsEnabled) {
                    return RuleCheck(false, "Jolly disattivati nelle impostazioni")
                }
                val cleaned = input.filterNot { it.isWhitespace() || it == '-' || it == '(' || it == ')' }
                val allowed = cleaned.all { it.isDigit() || it == '*' || it == '#' || it == '+' }
                if (!allowed || (cleaned.none { it == '*' || it == '#' })) {
                    return RuleCheck(false, "Usa cifre, * e #. Esempio: +39333* oppure +39333#")
                }
                val p = cleaned.removePrefix("+").let { if (it.startsWith("0039")) it.removePrefix("00") else it }
                val firstWildcard = p.indexOfFirst { it == '*' || it == '#' }
                val digitsBefore = if (firstWildcard < 0) p.count(Char::isDigit) else p.take(firstWildcard).count(Char::isDigit)
                val warning = if (digitsBefore < 3) {
                    "Regola molto generica: può corrispondere a molti numeri"
                } else null
                RuleCheck(true, storedPattern = cleaned, warning = warning)
            }
            RuleType.RANGE -> {
                val parts = input.split('-')
                if (parts.size != 2) {
                    return RuleCheck(false, "Usa il formato inizio-fine, esempio 3900000000-3909999999")
                }
                val lo = parts[0].trim().toLongOrNull()
                val hi = parts[1].trim().toLongOrNull()
                if (lo == null || hi == null || lo < 0 || hi < 0 || parts[0].length > 15 || parts[1].length > 15) {
                    return RuleCheck(false, "Intervallo non valido")
                }
                if (lo > hi) return RuleCheck(false, "L'inizio è maggiore della fine")
                val warning = if (hi - lo > 100_000) "Intervallo molto ampio: può bloccare molti numeri" else null
                RuleCheck(true, storedPattern = "$lo-$hi", warning = warning)
            }
            RuleType.REGEX -> {
                if (!wildcardsEnabled) {
                    return RuleCheck(false, "Espressioni regolari disattivate nelle impostazioni")
                }
                val expr = input.removePrefix("regex:").trim()
                if (expr.isEmpty()) return RuleCheck(false, "Espressione vuota")
                if (expr.length > MAX_PATTERN_LENGTH) return RuleCheck(false, "Espressione troppo lunga")
                if (isUnsafeRegex(expr)) return RuleCheck(false, "Espressione troppo costosa o non sicura")
                val compiled = try {
                    Regex(expr)
                } catch (_: Throwable) {
                    return RuleCheck(false, "Espressione regolare non valida")
                }
                // Test rapido su un numero fittizio: alcune regex falliscono qui.
                try {
                    compiled.containsMatchIn("3900000000")
                } catch (_: Throwable) {
                    return RuleCheck(false, "Espressione regolare non valida")
                }
                RuleCheck(true, storedPattern = "regex:$expr")
            }
        }
    }

    fun preview(number: String): String {
        val n = PhoneNumberNormalizer.normalize(number)
        return when (n.kind) {
            NumberKind.E164 -> n.e164 ?: number
            NumberKind.SHORT -> n.key ?: number
            NumberKind.ALPHANUMERIC -> n.key ?: number
            else -> "Non valido"
        }
    }

    fun isUnsafeRegex(expr: String): Boolean {
        // Blocca quantificatori annidati come (.*)+, ([a-z]+)* e ripetizioni multiple di .*.
        val nested = Regex("""\([^)]*[.+*][^)]*\)\s*[+*{]""")
        if (nested.containsMatchIn(expr)) return true
        if (Regex("""(\.[*+]){2,}""").containsMatchIn(expr)) return true
        Regex("""\{(\d{2,})(?:,\d*)?\}""").findAll(expr).forEach { match ->
            val n = match.groupValues[1].toIntOrNull()
            if (n != null && n > 500) return true
        }
        if (expr.count { it == '*' || it == '+' } > 8) return true
        return false
    }
}

object Rules {
    fun digits(s: String): String = PhoneNumberNormalizer.digits(s)

    fun keyFor(number: String): String? = PhoneNumberNormalizer.canonicalKey(number)

    fun normalizeInput(number: String): String? = PhoneNumberNormalizer.canonicalKey(number)

    /** Controlla un numero contro una regola. Nessuna equivalenza sulle ultime 9 cifre. */
    fun matches(pattern: String, number: String, wildcards: Boolean): Boolean {
        val clean = pattern.trim()
        if (clean.isEmpty()) return false
        val normalized = PhoneNumberNormalizer.normalize(number)
        val rawDigits = normalized.let { if (it.kind == NumberKind.E164) it.e164!!.removePrefix("+") else digits(number) }
        if (rawDigits.isEmpty()) return false
        val variants = LinkedHashSet<String>().apply {
            add(rawDigits)
            normalized.e164?.let { add(it.removePrefix("+")) }
            normalized.national?.let { add(it) }
            normalized.e164?.let { add(it.removePrefix("+").removePrefix("39")) }
        }

        return when (RuleEngine.detectType(clean)) {
            RuleType.EXACT -> {
                val patternKey = PhoneNumberNormalizer.canonicalKey(clean)
                val numberKey = normalized.key
                patternKey != null && numberKey != null && patternKey == numberKey
            }
            RuleType.PREFIX -> {
                val p = clean.removePrefix("prefix:").trim()
                val prefix = digits(p)
                prefix.length >= 2 && variants.any { it.startsWith(prefix) }
            }
            RuleType.WILDCARD -> {
                if (!wildcards) return false
                val p = clean.filter { it.isDigit() || it == '*' || it == '#' }
                if (p.isEmpty() || !(p.contains('*') || p.contains('#'))) return false
                val expr = p.replace("0039", "39").replace("*", ".*").replace("#", "\\d")
                val regex = try {
                    Regex("^$expr$")
                } catch (_: Throwable) {
                    return false
                }
                variants.any { regex.matches(it) }
            }
            RuleType.RANGE -> {
                val parts = clean.split('-')
                if (parts.size != 2) return false
                val lo = parts[0].toLongOrNull() ?: return false
                val hi = parts[1].toLongOrNull() ?: return false
                if (lo > hi) return false
                variants.any { v -> v.toLongOrNull()?.let { it in lo..hi } == true }
            }
            RuleType.REGEX -> {
                if (!wildcards) return false
                val expr = clean.removePrefix("regex:").trim()
                if (expr.isEmpty() || expr.length > 120 || RuleEngine.isUnsafeRegex(expr)) return false
                val regex = try {
                    Regex(expr)
                } catch (_: Throwable) {
                    return false
                }
                variants.any { v -> regex.containsMatchIn(v) }
            }
        }
    }

    fun matchesAny(rules: List<RuleEntry>, number: String, wildcards: Boolean): RuleEntry? =
        rules.firstOrNull { matches(it.number, number, wildcards) }

    fun findConflict(pattern: String, otherRules: List<RuleEntry>, wildcards: Boolean): RuleEntry? =
        otherRules.firstOrNull { other ->
            matches(pattern, other.number, wildcards) || matches(other.number, pattern, wildcards)
        }

    /** Indica se il numero ha un prefisso internazionale diverso dall'Italia (+39). */
    fun isForeign(number: String): Boolean {
        val n = PhoneNumberNormalizer.normalize(number)
        if (n.kind != NumberKind.E164) return false
        return n.e164?.startsWith("+39") == false
    }

    /** Cerca un numero nel database spam con corrispondenza esatta normalizzata. */
    fun lookupSpam(db: Db, number: String): String? = db.lookupSpam(number)

    /** Cerca una label per il numero nei servizi gratuiti (online + database). */
    fun lookupFree(context: Context, number: String): String? {
        val db = Db.get(context)
        val dbLabel = lookupSpam(db, number)
        if (dbLabel != null) return dbLabel
        return OnlineLookup.lookup(context, number, Prefs(context))
    }

    fun isKnown(context: Context, number: String): Boolean =
        ContactUtils.lookup(context, number).state == ContactState.KNOWN || lookupSpam(Db.get(context), number) != null
}

object ContactUtils {
    private fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun lookup(context: Context, number: String): ContactLookup {
        if (number.isBlank()) return ContactLookup(ContactState.NOT_FOUND, null)
        if (!hasPermission(context)) return ContactLookup(ContactState.UNAVAILABLE, null)
        return try {
            val candidates = listOfNotNull(number, PhoneNumberNormalizer.canonicalKey(number)).distinct()
            for (candidate in candidates) {
                val uri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(candidate)
                )
                context.contentResolver.query(
                    uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null
                )?.use { c ->
                    if (c.moveToFirst()) {
                        val name = c.getString(0)
                        if (!name.isNullOrBlank()) return ContactLookup(ContactState.KNOWN, name)
                    }
                }
            }
            ContactLookup(ContactState.NOT_FOUND, null)
        } catch (_: Throwable) {
            ContactLookup(ContactState.UNAVAILABLE, null)
        }
    }

    fun name(context: Context, number: String): String? = lookup(context, number).name

    fun isContact(context: Context, number: String): Boolean = lookup(context, number).state == ContactState.KNOWN
}
