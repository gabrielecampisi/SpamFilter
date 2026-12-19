package com.spamfilter.app.data

/**
 * Parser CSV corretto: gestisce virgolette, virgolette doppie escape,
 * separatori , ; tab e campi su più righe. Limita il numero di righe.
 */
object CsvParser {
    fun parse(text: String, maxRows: Int = 200_000, delimiter: Char? = null): List<List<String>> {
        val clean = text.removePrefix("\uFEFF")
        if (clean.isBlank()) return emptyList()
        val delim = delimiter ?: detectDelimiter(clean)
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        var fieldStarted = false

        fun endField() {
            row.add(cur.toString())
            cur.clear()
            fieldStarted = false
        }

        fun endRow() {
            endField()
            if (row.any { it.isNotBlank() }) rows.add(row)
            row = ArrayList()
        }

        while (i < clean.length && rows.size < maxRows) {
            val ch = clean[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < clean.length && clean[i + 1] == '"') {
                        cur.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    cur.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> {
                        if (!fieldStarted || cur.isEmpty()) inQuotes = true else cur.append(ch)
                        fieldStarted = true
                    }
                    delim -> endField()
                    '\r' -> {
                        if (i + 1 < clean.length && clean[i + 1] == '\n') i++
                        endRow()
                    }
                    '\n' -> endRow()
                    else -> {
                        cur.append(ch)
                        fieldStarted = true
                    }
                }
            }
            i++
        }
        if (row.isNotEmpty() || cur.isNotEmpty()) endRow()
        return rows
    }

    private fun detectDelimiter(text: String): Char {
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return ','
        val outsideQuotes = StringBuilder()
        var quoted = false
        for (ch in firstLine) {
            if (ch == '"') quoted = !quoted else if (!quoted) outsideQuotes.append(ch)
        }
        val line = outsideQuotes.toString()
        return when {
            line.count { it == '\t' } > line.count { it == ',' } && line.contains('\t') -> '\t'
            line.count { it == ';' } > line.count { it == ',' } -> ';'
            else -> ','
        }
    }
}
