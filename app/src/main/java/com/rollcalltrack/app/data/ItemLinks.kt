package com.rollcalltrack.app.data

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class ItemOpen(val url: String?, val title: String, val alerts: Boolean)

fun itemOpenUri(url: String, title: String): String =
    "rollcalltrack://item?target=record&url=${encode(url)}&title=${encode(title)}"

fun alertsOpenUri(): String = "rollcalltrack://item?target=alerts"

/**
 * Notification tap target. Record links must stay on https://rollcalltrack.com/.
 * `target=alerts` opens the tracking hub.
 */
fun parseItemOpen(raw: String): ItemOpen? {
    val uri = try {
        URI(raw.trim())
    } catch (_: Exception) {
        return null
    }
    if (!uri.scheme.equals("rollcalltrack", ignoreCase = true)) return null
    if (!uri.host.equals("item", ignoreCase = true)) return null
    val query = queryMap(uri.rawQuery)
    if (query["target"] == "alerts") {
        return ItemOpen(url = null, title = "Alerts", alerts = true)
    }
    val url = query["url"]?.trim().orEmpty()
    if (!url.startsWith("https://rollcalltrack.com/")) return null
    val title = query["title"]?.trim().orEmpty().ifBlank { "Roll Call Track" }.take(300)
    return ItemOpen(url = url, title = title, alerts = false)
}

private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())

private fun queryMap(raw: String?): Map<String, String> {
    if (raw.isNullOrBlank()) return emptyMap()
    return raw.split('&').mapNotNull { part ->
        val index = part.indexOf('=')
        if (index <= 0) return@mapNotNull null
        decode(part.substring(0, index)) to decode(part.substring(index + 1))
    }.toMap()
}

private fun decode(value: String): String = try {
    URLDecoder.decode(value, StandardCharsets.UTF_8.name())
} catch (_: Exception) {
    value
}
