package com.spamfilter.app.data

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.OnlineLookup
import com.spamfilter.app.data.Prefs

data class NumberRule(val id: Long, val pattern: String, val label: String)

object Rules {
    fun digits(s: String): String = s.filter { it.isDigit() }

    fun keyFor(number: String): String? {
        val d = digits(number)
        if (d.isEmpty()) return null
        return if (d.length >= 9) d.takeLast(9) else d
    }

    /** Controlla un numero contro una regola esatta, con jolly (*), cifra singola (#), intervallo (a-b) o regex (regex:...). */
    fun matches(pattern: String, number: String, wildcards: Boolean): Boolean {
        val clean = pattern.trim()
        if (clean.isEmpty()) return false
        val n = digits(number)
        if (n.isEmpty()) return false

        // Intervallo numerico: "123-456"
        if (clean.contains("-") && !clean.startsWith("regex:")) {
            val parts = clean.split("-")
            if (parts.size == 2 && parts[0].all { it.isDigit() } && parts[1].all { it.isDigit() }) {
                val num = n.toLongOrNull() ?: return false
                val lo = parts[0].toLongOrNull() ?: return false
                val hi = parts[1].toLongOrNull() ?: return false
                return num in lo..hi
            }
        }

        // Regex esplicita: "regex:^39333.*$"
        if (clean.startsWith("regex:", true) && wildcards) {
            val expr = clean.drop(6)
            return try {
                Regex(expr).containsMatchIn(n)
            } catch (_: Throwable) {
                false
            }
        }

        val pDigits = clean.filter { it.isDigit() || it == '*' || it == '#' }
        if (pDigits.isEmpty()) return false

        val hasStar = pDigits.contains('*') || pDigits.contains('#')
        if (!hasStar) {
            if (pDigits == n) return true
            if (pDigits.length >= 9 && n.length >= 9 && pDigits.takeLast(9) == n.takeLast(9)) return true
            // Confronto con prefisso internazionale italiano
            if (pDigits.startsWith("39") && pDigits.length > 2) {
                val without = pDigits.removePrefix("39")
                if (without == n || (without.isNotEmpty() && ("0" + without) == n)) return true
            }
            if (n.startsWith("39") && n.length > 2) {
                val without = n.removePrefix("39")
                if (without == pDigits) return true
                if (("0" + without) == pDigits) return true
            }
            return false
        }
        if (!wildcards) return false
        val regexStr = pDigits
            .replace("*", ".*")
            .replace("#", "\\d")
        val regex = Regex("^" + regexStr + "$")
        if (regex.matches(n)) return true
        if (n.startsWith("39") && regex.matches(n.removePrefix("39"))) return true
        if (regex.matches("39" + n)) return true
        return false
    }

    fun matchesAny(rules: List<RuleEntry>, number: String, wildcards: Boolean): RuleEntry? =
        rules.firstOrNull { matches(it.number, number, wildcards) }

    /** Indica se il numero ha un prefisso internazionale diverso dall'Italia (+39). */
    fun isForeign(number: String): Boolean {
        val d = digits(number)
        if (d.isEmpty()) return false
        val trimmed = number.trim()
        if (trimmed.startsWith("+")) return !d.startsWith("39")
        if (d.startsWith("00")) return !d.startsWith("0039")
        // Numeri nazionali scritti senza prefisso internazionale.
        return false
    }

    /** Cerca un numero nel database spam (chiave ultime 9 cifre o prefisso internazionale). */
    fun lookupSpam(db: Db, number: String): String? {
        val key = keyFor(number) ?: return null
        if (key.length < 5) return null
        return db.lookupByKey(key)
    }

    /** Cerca una label per il numero nei servizi gratuiti (online + database). */
    fun lookupFree(context: Context, number: String): String? {
        val db = Db.get(context)
        val dbLabel = lookupSpam(db, number)
        if (dbLabel != null) return dbLabel
        return OnlineLookup.lookup(context, number, Prefs(context))
    }

    /** Verifica se il numero è già presente nel database spam o tra i contatti. */
    fun isKnown(context: Context, number: String): Boolean {
        return ContactUtils.isContact(context, number) || lookupSpam(Db.get(context), number) != null
    }
}

object ContactUtils {
    private fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun name(context: Context, number: String): String? {
        if (!hasPermission(context)) return null
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(number)
            )
            context.contentResolver.query(
                uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null
            )?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun isContact(context: Context, number: String): Boolean = name(context, number) != null
}
