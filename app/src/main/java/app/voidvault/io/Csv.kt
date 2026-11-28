package app.voidvault.io

/** Minimal RFC 4180 CSV reader/writer shared by the importers and exporter. */
internal object Csv {
    /**
     * Parses [text] into rows of fields. Handles quoted fields, doubled quotes, embedded
     * newlines, CRLF / LF / CR line endings and a leading UTF-8 BOM. A lenient superset of
     * RFC 4180: stray quotes inside unquoted fields are kept literally.
     */
    fun parse(text: String, delimiter: Char = ','): List<List<String>> {
        val s = text.removePrefix("﻿")
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var fieldStarted = false // true once the current field has any content or quotes
        var i = 0
        fun endField() { row.add(field.toString()); field.setLength(0); fieldStarted = false }
        fun endRow() { endField(); rows.add(row); row = ArrayList() }
        while (i < s.length) {
            val c = s[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < s.length && s[i + 1] == '"') { field.append('"'); i++ } else inQuotes = false
                } else field.append(c)
            } else when (c) {
                '"' -> if (!fieldStarted) { inQuotes = true; fieldStarted = true } else field.append(c)
                delimiter -> endField()
                '\r' -> { endRow(); if (i + 1 < s.length && s[i + 1] == '\n') i++ }
                '\n' -> endRow()
                else -> { field.append(c); fieldStarted = true }
            }
            i++
        }
        if (fieldStarted || field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    /** Guesses the delimiter from the first line (comma, semicolon or tab). */
    fun sniffDelimiter(text: String): Char {
        val first = text.removePrefix("﻿").lineSequence().firstOrNull().orEmpty()
        return listOf(',', ';', '\t').maxByOrNull { d -> first.count { it == d } }
            ?.takeIf { d -> first.count { it == d } > 0 } ?: ','
    }

    /** Quotes a field when it contains a delimiter, quote, line break or edge whitespace. */
    fun escape(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' } ||
            value.startsWith(' ') || value.endsWith(' ')
        return if (needsQuotes) "\"" + value.replace("\"", "\"\"") + "\"" else value
    }

    fun row(fields: List<String>): String = fields.joinToString(",") { escape(it) }
}
