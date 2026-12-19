package com.spamfilter.app.data
import com.spamfilter.app.domain.PhoneNumberNormalizer

import org.json.JSONArray
import org.json.JSONObject

/** Riepilogo mostrato prima di confermare un'importazione. */
data class ImportPreview(
    val totalRows: Int,
    val validEntries: Map<String, String>,
    val invalidRows: Int,
    val duplicates: Int,
    val conflicts: List<ImportConflict>,
    val detectedFormat: String,
    val truncated: Boolean = false
) {
    val validCount: Int get() = validEntries.size
}

data class ImportConflict(
    val number: String,
    val label: String,
    val list: String
)

/**
 * Importa numeri spam da CSV, TXT, JSON e VCF.
 * Limite dimensione: 5 MB. Limite righe: 200.000.
 * Non importa sequenze numeriche arbitrarie da testo libero non strutturato.
 */
object SpamImport {
    private const val DEFAULT_LABEL = "Importato"
    private const val MAX_LABEL = 80
    const val MAX_BYTES = 5 * 1024 * 1024
    const val MAX_ROWS = 200_000

    fun parse(text: String): Map<String, String> = preview(text).validEntries

    /**
     * Analizza il testo e restituisce il riepilogo.
     * @param blackRules numeri già in lista nera (per rilevare duplicati)
     * @param whiteRules numeri in lista bianca (per rilevare conflitti)
     */
    fun preview(
        text: String,
        blackRules: Set<String> = emptySet(),
        whiteRules: Set<String> = emptySet()
    ): ImportPreview {
        val clean = text.removePrefix("\uFEFF").trim()
        if (clean.isEmpty()) return ImportPreview(0, emptyMap(), 0, 0, emptyList(), "vuoto")
        val truncatedBytes = text.toByteArray(Charsets.UTF_8).size > MAX_BYTES
        val limited = if (truncatedBytes) {
            // Taglio sicuro a circa 5 MB.
            val maxChars = MAX_BYTES / 2
            clean.take(maxChars)
        } else clean

        val out = LinkedHashMap<String, String>()
        val conflicts = ArrayList<ImportConflict>()
        var totalRows = 0
        var invalid = 0
        var duplicates = 0
        var truncatedRows = false

        fun add(rawNumber: String, rawLabel: String, countRow: Boolean = true) {
            if (countRow) totalRows++
            val key = PhoneNumberNormalizer.canonicalKey(rawNumber)
            if (key == null || key.length < 5) {
                invalid++
                return
            }
            val label = rawLabel.trim().ifEmpty { DEFAULT_LABEL }.take(MAX_LABEL)
            if (out.containsKey(key)) {
                duplicates++
                return
            }
            if (key in whiteRules) {
                conflicts.add(ImportConflict(key, label, "bianca"))
                return
            }
            out[key] = label
        }

        val format: String
        when {
            limited.startsWith("[") || limited.startsWith("{") -> {
                format = "JSON"
                if (!parseJson(limited, out) { n, l -> add(n, l) }) invalid++
            }
            limited.contains("BEGIN:VCARD", ignoreCase = true) -> {
                format = "VCF"
                for (line in limited.lineSequence()) {
                    val t = line.trim()
                    if (t.startsWith("TEL", ignoreCase = true)) {
                        val value = t.substringAfter(':', "").trim()
                        if (value.isEmpty()) invalid++ else add(value, "Importato VCF")
                    }
                }
            }
            else -> {
                format = "CSV/TXT"
                val rows = CsvParser.parse(limited, maxRows = MAX_ROWS)
                if (rows.size >= MAX_ROWS) truncatedRows = true
                for (row in rows) {
                    val first = row.firstOrNull()?.trim().orEmpty()
                    if (first.isEmpty() || first.startsWith("#") || first.startsWith("//")) continue
                    // Salta intestazioni tipo "numero,etichetta".
                    if (first.none { it.isDigit() } && !first.startsWith("+")) continue
                    val label = row.drop(1).joinToString(",").trim()
                    add(first, label)
                }
            }
        }
        return ImportPreview(
            totalRows = if (totalRows == 0) invalid + out.size + duplicates else totalRows,
            validEntries = out,
            invalidRows = invalid,
            duplicates = duplicates,
            conflicts = conflicts,
            detectedFormat = format,
            truncated = truncatedBytes || truncatedRows
        )
    }

    private fun parseJson(text: String, out: Map<String, String>, add: (String, String) -> Unit): Boolean {
        return try {
            val trimmed = text.trim()
            if (trimmed.startsWith("[")) {
                parseJsonArray(JSONArray(trimmed), add)
                true
            } else {
                val obj = JSONObject(trimmed)
                var handled = false
                for (field in listOf("data", "items", "numbers", "entries", "results")) {
                    val arr = obj.optJSONArray(field)
                    if (arr != null) {
                        parseJsonArray(arr, add)
                        handled = true
                        break
                    }
                }
                if (!handled) {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.opt(k)
                        val label = when (v) {
                            is String -> v
                            is JSONObject -> firstString(v, "label", "name", "etichetta", "category", "type") ?: ""
                            null, JSONObject.NULL -> ""
                            else -> v.toString()
                        }
                        add(k, label)
                    }
                }
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun parseJsonArray(arr: JSONArray, add: (String, String) -> Unit) {
        for (i in 0 until arr.length()) {
            when (val item = arr.opt(i)) {
                is String -> add(item, "")
                is JSONObject -> {
                    val num = firstString(item, "number", "phone", "numero", "key", "msisdn")
                    val label = firstString(item, "label", "name", "etichetta", "category", "type", "reason")
                    if (num != null) add(num, label ?: "") else add("", "")
                }
                else -> add("", "")
            }
        }
    }

    private fun firstString(obj: JSONObject, vararg names: String): String? {
        for (n in names) {
            if (obj.has(n) && !obj.isNull(n)) {
                val s = obj.optString(n, "").trim()
                if (s.isNotEmpty()) return s
            }
        }
        return null
    }
}
