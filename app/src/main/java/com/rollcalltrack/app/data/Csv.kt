package com.rollcalltrack.app.data

/** RFC 4180 field. Quotes are doubled, and comma, quote, CR, or LF forces quoting. */
fun csvField(value: String): String {
    val quote = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
    if (!quote) return value
    return "\"" + value.replace("\"", "\"\"") + "\""
}

/** Header plus rows, CRLF separated, including a trailing CRLF. */
fun toCsv(headers: List<String>, rows: List<List<String>>): String {
    val builder = StringBuilder()
    fun write(cells: List<String>) {
        cells.forEachIndexed { index, cell ->
            if (index > 0) builder.append(',')
            builder.append(csvField(cell))
        }
        builder.append("\r\n")
    }
    write(headers)
    rows.forEach(::write)
    return builder.toString()
}
