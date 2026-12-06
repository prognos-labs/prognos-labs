package xyz.prognoslabs.app.data

/**
 * Amount input for the market-detail trade panel. Pure, so unit tests
 * can run it on the JVM. Keeps digits and one decimal point only, at
 * most 6 decimal places and 14 characters, so "1.2.3" can never reach
 * the parser and a long amount cannot outgrow its field. The value
 * stays a plain string and is parsed with toDoubleOrNull() where it
 * is used.
 */
fun sanitizeAmountInput(raw: String): String {
    val filtered = raw.filter { ch -> ch.isDigit() || ch == '.' }
    val dot = filtered.indexOf('.')
    val joined = if (dot < 0) {
        filtered
    } else {
        filtered.substring(0, dot + 1) + filtered.substring(dot + 1).replace(".", "")
    }
    val dotAt = joined.indexOf('.')
    val capped = if (dotAt < 0) {
        joined
    } else {
        joined.substring(0, dotAt + 1) + joined.substring(dotAt + 1).take(6)
    }
    return capped.take(14)
}
