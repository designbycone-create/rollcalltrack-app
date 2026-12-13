package com.rollcalltrack.app.updates

import com.rollcalltrack.app.billing.isAppUserId

/**
 * Direct-APK update alerts and the optional weekly newsletter.
 *
 * Subscribe: POST {origin}/api/app/subscribe
 *   Content-Type: application/json
 *   User-Agent: RollCallTrack-Android/{versionName}
 *
 * Latest: GET {origin}/api/app/latest
 *   User-Agent: RollCallTrack-Android/{versionName}
 */
object SubscribeSource {
    const val ONBOARDING = "onboarding"
    const val SETTINGS = "settings"
}

const val JSON_CONTENT_TYPE = "application/json"
const val SUBSCRIBE_FAILURE = "Couldn't save your email. Check the connection and try again."
const val NEWSLETTER_COPY = "Also send me the weekly RollCallTrack Congress & trades newsletter"
const val SKIP_FOR_NOW = "Skip for now"

private val EMAIL = Regex(
    "^[a-z0-9](?:[a-z0-9._%+-]*[a-z0-9])?@(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}$",
)
private val APP_VERSION = Regex("^[A-Za-z0-9._-]{1,32}$")

data class SubscribeRequest(
    val email: String,
    val appUserId: String,
    val appVersion: String,
    val newsletter: Boolean,
    val source: String,
)

data class SubscribeCall(
    val url: String,
    val method: String,
    val contentType: String,
    val userAgent: String,
    val body: String,
)

data class LatestCall(
    val url: String,
    val method: String,
    val userAgent: String,
)

/** Trimmed, lowercased address, or null when it is not an email. */
fun normalizeSubscribeEmail(raw: String): String? {
    val email = raw.trim().lowercase()
    if (email.length !in 6..200) return null
    if (email.any { it.isWhitespace() || it.code < 0x20 }) return null
    if (".." in email) return null
    if (!EMAIL.matches(email)) return null
    return email
}

fun prepareSubscribe(
    rawEmail: String,
    appUserId: String,
    appVersion: String,
    newsletter: Boolean,
    source: String,
): SubscribeRequest? {
    val email = normalizeSubscribeEmail(rawEmail) ?: return null
    if (!isAppUserId(appUserId)) return null
    if (!APP_VERSION.matches(appVersion)) return null
    if (source != SubscribeSource.ONBOARDING && source != SubscribeSource.SETTINGS) return null
    return SubscribeRequest(
        email = email,
        appUserId = appUserId,
        appVersion = appVersion,
        newsletter = newsletter,
        source = source,
    )
}

fun userAgentFor(versionName: String): String = "RollCallTrack-Android/$versionName"

fun subscribeEndpoint(origin: String): String = httpsEndpoint(origin, "/api/app/subscribe")

fun latestEndpoint(origin: String): String = httpsEndpoint(origin, "/api/app/latest")

fun subscribeJson(request: SubscribeRequest): String = buildString {
    append('{')
    append("\"email\":\"").append(jsonEscape(request.email)).append('"')
    append(",\"app_user_id\":\"").append(jsonEscape(request.appUserId)).append('"')
    append(",\"app_version\":\"").append(jsonEscape(request.appVersion)).append('"')
    append(",\"update_alerts\":true")
    append(",\"newsletter\":").append(if (request.newsletter) "true" else "false")
    append(",\"source\":\"").append(jsonEscape(request.source)).append('"')
    append('}')
}

fun describeSubscribeCall(
    request: SubscribeRequest,
    origin: String,
    userAgent: String,
): SubscribeCall = SubscribeCall(
    url = subscribeEndpoint(origin),
    method = "POST",
    contentType = JSON_CONTENT_TYPE,
    userAgent = userAgent,
    body = subscribeJson(request),
)

fun describeLatestCall(origin: String, userAgent: String): LatestCall = LatestCall(
    url = latestEndpoint(origin),
    method = "GET",
    userAgent = userAgent,
)

sealed interface SubscribeResult {
    data object Ok : SubscribeResult
    data class Failed(val message: String) : SubscribeResult
}

/** 2xx is saved. Anything else, including HTML and redirects, is a soft failure. */
fun interpretSubscribe(code: Int, body: String): SubscribeResult {
    if (code in 200..299) return SubscribeResult.Ok
    val detail = jsonStringField(body.trim(), "error")
        ?.trim()
        ?.takeIf { line -> line.length in 1..140 && line.none { it.code < 0x20 } }
    return SubscribeResult.Failed(detail ?: SUBSCRIBE_FAILURE)
}

data class AppRelease(
    val versionCode: Int,
    val versionName: String,
    val downloadUrl: String,
    val releaseNotes: String?,
)

data class UpdateOffer(
    val versionCode: Int,
    val versionName: String,
    val downloadUrl: String,
    val label: String,
)

fun parseLatestRelease(body: String): AppRelease? {
    val trimmed = body.trim().removePrefix("\uFEFF")
    if (!trimmed.startsWith("{")) return null
    val codeMatch = Regex(""""versionCode"\s*:\s*(\d+)(?!\d|\.)""").find(trimmed) ?: return null
    val versionCode = codeMatch.groupValues[1].toIntOrNull() ?: return null
    if (versionCode <= 0) return null
    val versionName = jsonStringField(trimmed, "versionName")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val downloadUrl = jsonStringField(trimmed, "downloadUrl")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val notes = jsonStringField(trimmed, "releaseNotes")?.trim()?.takeIf { it.isNotEmpty() }
    return AppRelease(
        versionCode = versionCode,
        versionName = versionName,
        downloadUrl = downloadUrl,
        releaseNotes = notes,
    )
}

fun isNewerVersion(remoteVersionCode: Int, currentVersionCode: Int): Boolean =
    remoteVersionCode > currentVersionCode

/**
 * Download links may only open on the site or this app's GitHub repo.
 * The trailing slash is required so `rollcalltrack.com.evil` and a sibling
 * repo path do not match.
 */
fun isAllowedDownloadUrl(url: String): Boolean {
    val value = url.trim()
    if (value.length !in 12..2000) return false
    if (value.any { it.isWhitespace() || it.code < 0x20 }) return false
    return value.startsWith("https://rollcalltrack.com/") ||
        value.startsWith("https://github.com/designbycone-create/rollcalltrack-app/")
}

fun updateBannerLabel(versionName: String): String {
    val trimmed = versionName.trim()
    val number = when {
        trimmed.startsWith("v") -> trimmed.substring(1).trim()
        trimmed.startsWith("V") -> trimmed.substring(1).trim()
        else -> trimmed
    }.ifEmpty { trimmed }
    return "Update available (v$number) — Tap to download"
}

fun shouldOfferUpdate(
    release: AppRelease,
    currentVersionCode: Int,
    dismissedVersionCode: Int,
): Boolean {
    if (!isNewerVersion(release.versionCode, currentVersionCode)) return false
    if (release.versionCode <= dismissedVersionCode) return false
    return isAllowedDownloadUrl(release.downloadUrl)
}

fun offerFor(
    release: AppRelease,
    currentVersionCode: Int,
    dismissedVersionCode: Int,
): UpdateOffer? {
    if (!shouldOfferUpdate(release, currentVersionCode, dismissedVersionCode)) return null
    return UpdateOffer(
        versionCode = release.versionCode,
        versionName = release.versionName,
        downloadUrl = release.downloadUrl.trim(),
        label = updateBannerLabel(release.versionName),
    )
}

object UpdateCheckPolicy {
    const val CACHE_TTL_MS = 6L * 60L * 60L * 1000L

    /** True when there is no fresh cache. A clock jump backwards refetches. */
    fun shouldFetch(lastCheckedAtEpochMs: Long, nowMs: Long): Boolean {
        if (lastCheckedAtEpochMs <= 0L) return true
        val age = nowMs - lastCheckedAtEpochMs
        if (age < 0L) return true
        return age >= CACHE_TTL_MS
    }
}

private fun httpsEndpoint(origin: String, path: String): String {
    val root = origin.trim().trimEnd('/')
    require(root.startsWith("https://")) { "App endpoints are https only" }
    return root + path
}

private fun jsonEscape(value: String): String = buildString(value.length + 8) {
    for (ch in value) {
        when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
        }
    }
}

internal fun jsonStringField(body: String, name: String): String? {
    val match = Regex(""""${Regex.escape(name)}"\s*:\s*"""").find(body) ?: return null
    var index = match.range.last + 1
    val out = StringBuilder()
    while (index < body.length) {
        val ch = body[index]
        if (ch == '\\') {
            if (index + 1 >= body.length) return null
            when (val next = body[index + 1]) {
                '"', '\\', '/' -> out.append(next)
                'n' -> out.append('\n')
                'r' -> out.append('\r')
                't' -> out.append('\t')
                'u' -> {
                    if (index + 5 >= body.length) return null
                    val hex = body.substring(index + 2, index + 6)
                    val code = hex.toIntOrNull(16) ?: return null
                    out.append(code.toChar())
                    index += 4
                }
                else -> out.append(next)
            }
            index += 2
            continue
        }
        if (ch == '"') return out.toString()
        out.append(ch)
        index += 1
    }
    return null
}
