package com.rollcalltrack.app.billing

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.rollcalltrack.app.BuildConfig
import com.rollcalltrack.app.data.SavedBill
import com.rollcalltrack.app.data.WatchItem
import com.rollcalltrack.app.data.decodeBills
import com.rollcalltrack.app.data.decodeWatch
import com.rollcalltrack.app.data.encodeBills
import com.rollcalltrack.app.data.encodeWatch
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Live Pro billing. Stripe Checkout and entitlement live on the
 * rollcalltrack.com Worker. This app does not ship Play Billing, AdMob,
 * or an AdSense SDK.
 *
 * Checkout (Chrome Custom Tabs):
 *   GET {origin}/pro/checkout?plan=monthly|yearly&app_user_id=&email=
 *
 * Return from the welcome page:
 *   rollcalltrack://pro/activate?session_id=cs_...
 *
 * Entitlement:
 *   GET {origin}/api/pro/status?app_user_id=&email=&session_id=
 *   {"active":true,"status":"active","plan":"yearly","email":"..."}
 */
object BillingConfig {
    const val MONTHLY_PRICE = "\$1.99"
    const val YEARLY_PRICE = "\$19.99"
    const val YEARLY_SAVE = "Save 16%"

    val siteOrigin: String = BuildConfig.SITE_ORIGIN
    val userAgent: String = "RollCallTrack-Android/${BuildConfig.VERSION_NAME}"

    val checkoutEndpoint: String get() = siteOrigin.trimEnd('/') + "/pro/checkout"
    val statusEndpoint: String get() = siteOrigin.trimEnd('/') + "/api/pro/status"

    fun checkoutUrl(userId: String, plan: Plan, email: String? = null): String? =
        CheckoutLinks.url(checkoutEndpoint, userId, plan.key, email)
}

enum class Plan(val key: String, val eyebrow: String, val price: String, val period: String, val save: String?) {
    Monthly("monthly", "MONTHLY", BillingConfig.MONTHLY_PRICE, "/ mo", null),
    Yearly("yearly", "YEARLY", BillingConfig.YEARLY_PRICE, "/ yr", BillingConfig.YEARLY_SAVE),
}

fun renewalLine(plan: Plan): String = when (plan) {
    Plan.Monthly -> "Renews monthly at \$1.99 until cancelled"
    Plan.Yearly -> "Renews yearly at \$19.99 until cancelled"
}

fun checkoutButtonLabel(plan: Plan): String = when (plan) {
    Plan.Monthly -> "Monthly · \$1.99/mo"
    Plan.Yearly -> "Yearly · \$19.99/yr · Save 16%"
}

private val APP_USER_ID = Regex("^[A-Za-z0-9_-]{1,200}$")
private val SESSION_ID = Regex("^cs_[A-Za-z0-9_]{1,220}$")

fun isAppUserId(value: String): Boolean = APP_USER_ID.matches(value)

fun isCheckoutSessionId(value: String): Boolean = SESSION_ID.matches(value)

/** Loose check for a receipt address. Rejects blanks and strings that are not an email. */
fun isCheckoutEmail(value: String): Boolean {
    val email = value.trim()
    if (email.length !in 3..200) return false
    if (email.any { it.isWhitespace() || it == '%' || it == '&' || it == '?' }) return false
    val at = email.indexOf('@')
    if (at <= 0 || at != email.lastIndexOf('@') || at == email.lastIndex - 1) return false
    val domain = email.substring(at + 1)
    val dot = domain.indexOf('.')
    return dot > 0 && dot < domain.lastIndex
}

object CheckoutLinks {
    /**
     * Production checkout URL, or null when [userId] or [planKey] cannot be sent.
     * [userId] must match the Worker rule `[A-Za-z0-9_-]{1,200}` and is form-encoded.
     */
    fun url(base: String, userId: String, planKey: String, email: String? = null): String? {
        val root = base.trim().substringBefore("?")
        if (!root.startsWith("https://")) return null
        if (planKey != "monthly" && planKey != "yearly") return null
        if (!isAppUserId(userId)) return null
        val parts = mutableListOf(
            "plan=${encode(planKey)}",
            "app_user_id=${encode(userId)}",
        )
        val mail = email?.trim()?.takeIf { isCheckoutEmail(it) }
        if (mail != null) parts += "email=${encode(mail)}"
        return "$root?${parts.joinToString("&")}"
    }
}

/** Deep link fired by the welcome page after Stripe Checkout. */
data class ProActivation(val sessionId: String?)

fun parseProActivation(url: String): ProActivation? {
    val uri = try {
        java.net.URI(url.trim())
    } catch (_: Exception) {
        return null
    }
    if (!uri.scheme.equals("rollcalltrack", ignoreCase = true)) return null
    if (!uri.host.equals("pro", ignoreCase = true)) return null
    val path = uri.path.orEmpty().trimEnd('/').lowercase()
    if (path != "/activate") return null
    val raw = queryMap(uri.rawQuery)["session_id"]?.trim().orEmpty()
    return ProActivation(sessionId = raw.takeIf { isCheckoutSessionId(it) })
}

fun proStatusRequestUrl(
    base: String,
    appUserId: String? = null,
    email: String? = null,
    sessionId: String? = null,
): String {
    val root = base.trim().substringBefore("?")
    require(root.startsWith("https://")) { "Pro status checks are https only" }
    val parts = mutableListOf<String>()
    if (!appUserId.isNullOrBlank() && isAppUserId(appUserId)) {
        parts += "app_user_id=${encode(appUserId)}"
    }
    val mail = email?.trim()?.takeIf { isCheckoutEmail(it) }
    if (mail != null) parts += "email=${encode(mail)}"
    val session = sessionId?.trim()?.takeIf { isCheckoutSessionId(it) }
    if (session != null) parts += "session_id=${encode(session)}"
    require(parts.isNotEmpty()) { "Pro status needs app_user_id, email, or session_id" }
    return "$root?${parts.joinToString("&")}"
}

data class ProStatus(
    val active: Boolean,
    val status: String,
    val plan: String?,
    val updatedAt: String?,
    val email: String?,
)

/** Parses the Worker JSON. `active` is a boolean. The status word alone does not unlock Pro. */
fun parseProStatus(body: String): ProStatus? {
    val trimmed = body.trim().removePrefix("\uFEFF")
    if (!trimmed.startsWith("{")) return null
    val active = Regex(""""active"\s*:\s*(true|false)""", RegexOption.IGNORE_CASE).find(trimmed) ?: return null
    val status = Regex(""""status"\s*:\s*"([^"]+)"""").find(trimmed)?.groupValues?.get(1)?.trim().orEmpty()
        .ifEmpty { "none" }
    return ProStatus(
        active = active.groupValues[1].equals("true", ignoreCase = true),
        status = status,
        plan = jsonString(trimmed, "plan"),
        updatedAt = jsonString(trimmed, "updatedAt"),
        email = jsonString(trimmed, "email")?.takeIf { isCheckoutEmail(it) },
    )
}

sealed interface EntitlementRead {
    data object Pro : EntitlementRead
    data object NotPro : EntitlementRead
    data object Unreadable : EntitlementRead
}

data class StatusCheck(val read: EntitlementRead, val details: ProStatus?)

fun readProStatus(code: Int, body: String): StatusCheck {
    if (code != 200) return StatusCheck(EntitlementRead.Unreadable, null)
    val details = parseProStatus(body) ?: return StatusCheck(EntitlementRead.Unreadable, null)
    val read = if (details.active) EntitlementRead.Pro else EntitlementRead.NotPro
    return StatusCheck(read, details)
}

data class CachedEntitlement(val pro: Boolean, val checkedAtEpochMs: Long)

object EntitlementPolicy {
    const val PRO_TTL_MS = 2L * 60L * 1000L
    const val FREE_TTL_MS = 15L * 60L * 1000L
    const val OFFLINE_GRACE_MS = 7L * 24L * 60L * 60L * 1000L

    fun freshEnough(cached: CachedEntitlement?, nowMs: Long): Boolean {
        if (cached == null) return false
        val age = nowMs - cached.checkedAtEpochMs
        if (age < 0) return false
        return age < if (cached.pro) PRO_TTL_MS else FREE_TTL_MS
    }

    /** Last known Pro survives a failed check for a week. A free cache never grants Pro. */
    fun offlinePro(cached: CachedEntitlement?, nowMs: Long): Boolean {
        if (cached == null || !cached.pro) return false
        val age = nowMs - cached.checkedAtEpochMs
        return age in 0..OFFLINE_GRACE_MS
    }
}

@SuppressLint("ApplySharedPref") // commit() so the device id and entitlement survive process death
class SecureStore(context: Context) {
    private val prefs: SharedPreferences = open(context.applicationContext)

    fun getOrCreateUserId(): String {
        val existing = prefs.getString(KEY_USER, null)
        if (existing != null && USER_ID.matches(existing)) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_USER, created).commit()
        return created
    }

    fun readEntitlement(): CachedEntitlement? {
        if (!prefs.contains(KEY_PRO) || !prefs.contains(KEY_CHECKED)) return null
        return CachedEntitlement(
            pro = prefs.getBoolean(KEY_PRO, false),
            checkedAtEpochMs = prefs.getLong(KEY_CHECKED, 0L),
        )
    }

    fun writeEntitlement(pro: Boolean, checkedAtEpochMs: Long) {
        prefs.edit().putBoolean(KEY_PRO, pro).putLong(KEY_CHECKED, checkedAtEpochMs).commit()
    }

    fun readCheckoutEmail(): String? =
        prefs.getString(KEY_EMAIL, null)?.trim()?.takeIf { isCheckoutEmail(it) }

    fun writeCheckoutEmail(email: String) {
        val clean = email.trim()
        if (!isCheckoutEmail(clean)) return
        prefs.edit().putString(KEY_EMAIL, clean).commit()
    }

    fun readSessionId(): String? =
        prefs.getString(KEY_SESSION, null)?.trim()?.takeIf { isCheckoutSessionId(it) }

    fun writeSessionId(sessionId: String) {
        val clean = sessionId.trim()
        if (!isCheckoutSessionId(clean)) return
        prefs.edit().putString(KEY_SESSION, clean).commit()
    }

    fun readWatchlist(): List<WatchItem> = decodeWatch(prefs.getString(KEY_WATCH, "").orEmpty())

    fun writeWatchlist(items: List<WatchItem>) {
        prefs.edit().putString(KEY_WATCH, encodeWatch(items)).commit()
    }

    fun readSavedBills(): List<SavedBill> = decodeBills(prefs.getString(KEY_BILLS, "").orEmpty())

    fun writeSavedBills(items: List<SavedBill>) {
        prefs.edit().putString(KEY_BILLS, encodeBills(items)).commit()
    }

    fun alertsEnabled(): Boolean = prefs.getBoolean(KEY_ALERTS, false)

    fun setAlertsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ALERTS, enabled).commit()
    }

    fun readBaseline(): Set<String> {
        val raw = prefs.getString(KEY_BASELINE, "").orEmpty()
        if (raw.isBlank()) return emptySet()
        return raw.lineSequence().filter { it.isNotBlank() }.toSet()
    }

    fun writeBaseline(keys: Set<String>) {
        prefs.edit().putString(KEY_BASELINE, keys.joinToString("\n")).commit()
    }

    fun readVoteBaseline(): Set<String> {
        val raw = prefs.getString(KEY_VOTE_BASELINE, "").orEmpty()
        if (raw.isBlank()) return emptySet()
        return raw.lineSequence().filter { it.isNotBlank() }.toSet()
    }

    fun writeVoteBaseline(keys: Set<String>) {
        prefs.edit().putString(KEY_VOTE_BASELINE, keys.joinToString("\n")).commit()
    }

    fun hasSeenOnboardingEmail(): Boolean = prefs.getBoolean(KEY_ONBOARDING_SEEN, false)

    fun markOnboardingEmailSeen() {
        prefs.edit().putBoolean(KEY_ONBOARDING_SEEN, true).commit()
    }

    fun readSubscribedEmail(): String? =
        prefs.getString(KEY_SUB_EMAIL, null)?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    fun readNewsletterOptIn(): Boolean = prefs.getBoolean(KEY_NEWSLETTER, false)

    fun writeSubscription(email: String, newsletter: Boolean) {
        val clean = email.trim().lowercase()
        if (clean.length !in 6..200 || clean.any { it.isWhitespace() } || !clean.contains('@')) return
        prefs.edit()
            .putString(KEY_SUB_EMAIL, clean)
            .putBoolean(KEY_NEWSLETTER, newsletter)
            .putBoolean(KEY_ONBOARDING_SEEN, true)
            .commit()
    }

    fun readDismissedUpdateCode(): Int = prefs.getInt(KEY_DISMISSED_UPDATE, 0)

    fun dismissUpdate(versionCode: Int) {
        if (versionCode <= 0) return
        val current = readDismissedUpdateCode()
        if (versionCode > current) {
            prefs.edit().putInt(KEY_DISMISSED_UPDATE, versionCode).commit()
        }
    }

    fun readCachedLatest(): Pair<Long, String>? {
        val at = prefs.getLong(KEY_UPDATE_CHECKED, 0L)
        val body = prefs.getString(KEY_UPDATE_BODY, null)?.takeIf { it.isNotBlank() } ?: return null
        if (at <= 0L) return null
        return at to body
    }

    fun writeCachedLatest(checkedAtEpochMs: Long, body: String) {
        if (checkedAtEpochMs <= 0L || body.isBlank()) return
        prefs.edit()
            .putLong(KEY_UPDATE_CHECKED, checkedAtEpochMs)
            .putString(KEY_UPDATE_BODY, body.take(65_536))
            .commit()
    }

    companion object {
        private const val FILE = "rollcalltrack_secure"
        private const val KEY_USER = "app_user_id"
        private const val KEY_PRO = "entitlement_pro"
        private const val KEY_CHECKED = "entitlement_checked_at"
        private const val KEY_EMAIL = "checkout_email"
        private const val KEY_SESSION = "checkout_session_id"
        private const val KEY_WATCH = "watchlist"
        private const val KEY_BILLS = "saved_bills"
        private const val KEY_ALERTS = "alerts_enabled"
        private const val KEY_BASELINE = "alert_baseline"
        private const val KEY_VOTE_BASELINE = "alert_vote_baseline"
        const val ONBOARDING_EMAIL_SEEN = "onboarding_email_seen"
        private const val KEY_ONBOARDING_SEEN = ONBOARDING_EMAIL_SEEN
        private const val KEY_SUB_EMAIL = "subscribed_email"
        private const val KEY_NEWSLETTER = "newsletter_opt_in"
        private const val KEY_DISMISSED_UPDATE = "dismissed_update_version_code"
        private const val KEY_UPDATE_CHECKED = "update_checked_at"
        private const val KEY_UPDATE_BODY = "update_latest_json"
        private val USER_ID = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

        private fun open(context: Context): SharedPreferences {
            return try {
                create(context)
            } catch (_: Exception) {
                context.deleteSharedPreferences(FILE)
                create(context)
            }
        }

        private fun create(context: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                FILE,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }
    }
}

class EntitlementClient(
    private val client: HttpsClient = HttpsClient(),
) {
    fun check(userId: String, email: String?, sessionId: String?): StatusCheck {
        val url = proStatusRequestUrl(
            base = BillingConfig.statusEndpoint,
            appUserId = userId,
            email = email,
            sessionId = sessionId,
        )
        val response = client.get(url)
        return readProStatus(response.code, response.body)
    }
}

/** Small HTTPS helper that keeps the status code. Cleartext is refused. */
class HttpsClient {
    fun get(url: String): HttpResult {
        var current = url
        repeat(4) {
            if (!current.startsWith("https://")) error("Blocked non-https URL")
            val connection = (java.net.URL(current).openConnection() as java.net.HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 12_000
                readTimeout = 15_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json, text/plain")
                setRequestProperty("User-Agent", BillingConfig.userAgent)
            }
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location") ?: return HttpResult(code, "")
                    current = com.rollcalltrack.app.data.nextHttpsUrl(current, location)
                    return@repeat
                }
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { reader ->
                    val text = reader.readText()
                    if (text.length > 65_536) text.substring(0, 65_536) else text
                }.orEmpty()
                return HttpResult(code, body)
            } finally {
                connection.disconnect()
            }
        }
        error("Too many redirects")
    }

    /**
     * JSON POST. Redirects are not followed: a 3xx is returned as-is so the
     * body is not dropped onto a different URL. Cleartext is refused.
     */
    fun postJson(url: String, json: String, userAgent: String): HttpResult {
        if (!url.startsWith("https://")) error("Blocked non-https URL")
        val connection = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 12_000
            readTimeout = 15_000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json, text/plain")
            setRequestProperty("User-Agent", userAgent)
        }
        try {
            connection.outputStream.use { stream ->
                stream.write(json.toByteArray(StandardCharsets.UTF_8))
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { reader ->
                val text = reader.readText()
                if (text.length > 65_536) text.substring(0, 65_536) else text
            }.orEmpty()
            return HttpResult(code, body)
        } finally {
            connection.disconnect()
        }
    }
}

data class HttpResult(val code: Int, val body: String)

private fun jsonString(body: String, name: String): String? {
    val match = Regex(""""$name"\s*:\s*"([^"]*)"""").find(body) ?: return null
    return match.groupValues[1].trim().takeIf { it.isNotEmpty() }
}

private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())

private fun queryMap(raw: String?): Map<String, String> {
    if (raw.isNullOrBlank()) return emptyMap()
    return raw.split('&').mapNotNull { part ->
        val index = part.indexOf('=')
        if (index <= 0) return@mapNotNull null
        val key = decode(part.substring(0, index))
        val value = decode(part.substring(index + 1))
        key to value
    }.toMap()
}

private fun decode(value: String): String = try {
    URLDecoder.decode(value, StandardCharsets.UTF_8.name())
} catch (_: Exception) {
    value
}
