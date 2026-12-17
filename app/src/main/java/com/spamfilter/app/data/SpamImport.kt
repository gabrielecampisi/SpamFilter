package com.spamfilter.app.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Importa numeri spam da file di testo/CSV o JSON.
 *
 * Formati supportati:
 *  - testo/CSV: una voce per riga, `numero,etichetta` (separatori `,`, `;` o tab);
 *  - JSON: array di stringhe, array di oggetti (`number`/`phone` + `label`/`name`)
 *    oppure oggetto `{ "numero": "etichetta" }`.
 *
 * Le chiavi vengono normalizzate con [Rules.keyFor], lo stesso schema usato
 * dal database locale e dai feed automatici.
 */
object SpamImport {
    private const val DEFAULT_LABEL = "Importato"
    private const val MAX_LABEL = 80

    fun parse(text: String): Map<String, String> {
        val clean = text.removePrefix("\uFEFF").trim()
        if (clean.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        val looksJson = clean.startsWith("[") || clean.startsWith("{")
        if (looksJson) {
            val parsed = try {
                parseJson(clean, out)
            } catch (_: Throwable) {
                false
            }
            if (parsed) return out
            out.clear()
        }
        parseLines(clean, out)
        return out
    }

    private fun parseJson(text: String, out: MutableMap<String, String>): Boolean {
        val trimmed = text.trim()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            for (i in 0 until arr.length()) {
                when (val item = arr.opt(i)) {
                    is String -> add(out, item, "")
                    is JSONObject -> {
                        val num = firstString(item, "number", "phone", "numero", "key", "msisdn")
                        val label = firstString(item, "label", "name", "etichetta", "category", "type", "reason")
                        if (num != null) add(out, num, label ?: "")
                    }
                }
            }
            return true
        }
        val obj = JSONObject(trimmed)
        // Alcuni export incapsulano l'elenco in un campo array.
        for (field in listOf("data", "items", "numbers", "entries", "results")) {
            val arr = obj.optJSONArray(field)
            if (arr != null) {
                parseJsonArray(arr, out)
                return true
            }
        }
        // Oggetto mappa numero -> etichetta.
        val keys = obj.keys()
        var found = false
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.opt(k)
            val label = when (v) {
                is String -> v
                is JSONObject -> firstString(v, "label", "name", "etichetta", "category", "type") ?: ""
                null, JSONObject.NULL -> ""
                else -> v.toString()
            }
            if (add(out, k, label)) found = true
        }
        return found
    }

    private fun parseJsonArray(arr: JSONArray, out: MutableMap<String, String>) {
        for (i in 0 until arr.length()) {
            when (val item = arr.opt(i)) {
                is String -> add(out, item, "")
                is JSONObject -> {
                    val num = firstString(item, "number", "phone", "numero", "key", "msisdn")
                    val label = firstString(item, "label", "name", "etichetta", "category", "type", "reason")
                    if (num != null) add(out, num, label ?: "")
                }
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

    private fun parseLines(text: String, out: MutableMap<String, String>) {
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue
            val parts = splitLine(line)
            val rawNumber = parts.firstOrNull()?.trim().orEmpty()
            if (rawNumber.isEmpty()) continue
            // Salta intestazioni CSV tipo "numero,etichetta".
            if (rawNumber.none { it.isDigit() }) continue
            val label = parts.drop(1).joinToString(",").trim()
            add(out, rawNumber, label)
        }
    }

    /** Divide una riga CSV rispettando le virgolette, oppure usa spazi/tab. */
    private fun splitLine(line: String): List<String> {
        val hasDelimiter = line.any { it == ',' || it == ';' || it == '\t' }
        if (!hasDelimiter) {
            val idx = line.indexOfFirst { it.isWhitespace() }
            return if (idx < 0) listOf(line) else listOf(line.substring(0, idx), line.substring(idx + 1))
        }
        val delimiter = when {
            line.contains('\t') -> '\t'
            line.contains(';') -> ';'
            else -> ','
        }
        val fields = ArrayList<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                    cur.append('"')
                    i++
                } else {
                    inQuotes = !inQuotes
                }
            } else if (ch == delimiter && !inQuotes) {
                fields.add(cur.toString())
                cur.clear()
            } else {
                cur.append(ch)
            }
            i++
        }
        fields.add(cur.toString())
        return fields
    }

    private fun add(out: MutableMap<String, String>, rawNumber: String, rawLabel: String): Boolean {
        val key = Rules.keyFor(rawNumber) ?: return false
        if (key.length < 5) return false
        val label = rawLabel.trim().ifEmpty { DEFAULT_LABEL }.take(MAX_LABEL)
        if (!out.containsKey(key)) out[key] = label
        return true
    }
}
