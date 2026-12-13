package com.rollcalltrack.app.billing

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.rollcalltrack.app.BuildConfig
import com.rollcalltrack.app.data.WatchItem
import com.rollcalltrack.app.data.decodeWatch
import com.rollcalltrack.app.data.encodeWatch
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.UUID

/**
 * Single place that turns BuildConfig billing fields into behavior.
 *
 * Checkout URL shape (identified user):
 *   https://pay.rev.cat/<PRODUCTION_TOKEN>/<app_user_id>?package_id=&metadata[plan]=
 *
 * The token is a placeholder until Stripe is connected in RevenueCat and a
 * production Web Purchase Link exists. Sandbox tokens are rejected so a test
 * URL can never ship as the live checkout. See app/build.gradle.kts.
 */
object BillingConfig {
    const val PLACEHOLDER_TOKEN = "REPLACE_WITH_REVENUECAT_WEB_PURCHASE_LINK_TOKEN"
    const val MONTHLY_PRICE = "\$1.99"
    const val ANNUAL_PRICE = "\$19.99"
    const val ANNUAL_SAVE = "Save 16%"

    val siteOrigin: String = BuildConfig.SITE_ORIGIN
    val entitlementUrl: String = BuildConfig.ENTITLEMENT_URL
    val purchaseToken: String = BuildConfig.WEB_PURCHASE_TOKEN
    val redemptionScheme: String = BuildConfig.REDEMPTION_SCHEME
    val monthlyPackageId: String = BuildConfig.MONTHLY_PACKAGE_ID
    val annualPackageId: String = BuildConfig.ANNUAL_PACKAGE_ID

    fun packageIdFor(plan: Plan): String = when (plan) {
        Plan.Monthly -> monthlyPackageId
        Plan.Annual -> annualPackageId
    }

    fun purchaseUrl(userId: String, plan: Plan): String? = PurchaseLinks.url(
        token = purchaseToken,
        userId = userId,
        planKey = plan.key,
        packageId = packageIdFor(plan),
    )

    val checkoutReady: Boolean get() = PurchaseLinks.isActiveProductionToken(purchaseToken)
}

enum class Plan(val key: String, val eyebrow: String, val price: String, val period: String, val save: String?) {
    Monthly("monthly", "MONTHLY", BillingConfig.MONTHLY_PRICE, "/ month", null),
    Annual("annual", "ANNUAL", BillingConfig.ANNUAL_PRICE, "/ year", BillingConfig.ANNUAL_SAVE),
}

fun renewalLine(plan: Plan): String = when (plan) {
    Plan.Monthly -> "Renews monthly at \$1.99 until cancelled"
    Plan.Annual -> "Renews yearly at \$19.99 until cancelled"
}

object PurchaseLinks {
    private val tokenShape = Regex("^[A-Za-z0-9_-]{6,128}$")

    fun isActiveProductionToken(token: String): Boolean {
        val value = token.trim()
        if (value.isEmpty()) return false
        if (value == BillingConfig.PLACEHOLDER_TOKEN) return false
        if (value.contains("REPLACE_WITH", ignoreCase = true)) return false
        if (value.contains("sandbox", ignoreCase = true)) return false
        if (value.startsWith("test_", ignoreCase = true)) return false
        if (value.contains("://")) return false
        return tokenShape.matches(value)
    }

    /**
     * Returns a production pay.rev.cat URL, or null when checkout must not open.
     * Null is the "Checkout activating soon" state.
     */
    fun url(token: String, userId: String, planKey: String, packageId: String): String? {
        if (!isActiveProductionToken(token)) return null
        if (userId.isBlank()) return null
        val base = "https://pay.rev.cat/${token.trim()}/${encode(userId)}"
        val query = buildList {
            val pkg = packageId.trim()
            if (pkg.isNotEmpty() && !pkg.contains("REPLACE", ignoreCase = true)) {
                add("package_id=${encode(pkg)}")
            }
            add("metadata[plan]=${encode(planKey)}")
        }.joinToString("&")
        return "$base?$query"
    }
}

data class Redemption(
    val scheme: String,
    val token: String?,
    val redeemUrl: String?,
    val appUserId: String?,
)

fun parseRedemption(url: String): Redemption? {
    val uri = try {
        java.net.URI(url.trim())
    } catch (_: Exception) {
        return null
    }
    val scheme = uri.scheme?.lowercase() ?: return null
    if (scheme != "rctrack" && !scheme.startsWith("rc-")) return null
    val query = queryMap(uri.rawQuery)
    return Redemption(
        scheme = scheme,
        token = query["redemption_token"]?.takeIf { it.isNotBlank() },
        redeemUrl = query["redeem_url"]?.takeIf { it.isNotBlank() },
        appUserId = query["app_user_id"]?.takeIf { it.isNotBlank() },
    )
}

fun entitlementRequestUrl(
    base: String,
    userId: String,
    redemptionToken: String? = null,
    redeemUrl: String? = null,
): String {
    require(base.startsWith("https://")) { "Entitlement checks are https only" }
    val root = base.substringBefore("?")
    val parts = mutableListOf("app_uid=${encode(userId)}")
    if (!redemptionToken.isNullOrBlank()) parts += "redemption_token=${encode(redemptionToken)}"
    if (!redeemUrl.isNullOrBlank() && redeemUrl.startsWith("https://")) {
        parts += "redeem_url=${encode(redeemUrl)}"
    }
    return root + "?" + parts.joinToString("&")
}

sealed interface EntitlementRead {
    data object Pro : EntitlementRead
    data object NotPro : EntitlementRead
    data object Unreadable : EntitlementRead
}

fun interpretEntitlement(code: Int, body: String, now: Instant): EntitlementRead {
    if (code == 404) return EntitlementRead.NotPro
    if (code != 200) return EntitlementRead.Unreadable
    val trimmed = body.trim().removePrefix("\uFEFF")
    if (trimmed.startsWith("<") || trimmed.startsWith("<!")) return EntitlementRead.Unreadable
    if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return EntitlementRead.Unreadable
    return if (jsonSaysPro(trimmed, now)) EntitlementRead.Pro else EntitlementRead.NotPro
}

fun jsonSaysPro(body: String, now: Instant): Boolean {
    val expires = Regex(""""expires_at"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1)
    if (expires != null) {
        val instant = try {
            Instant.parse(expires)
        } catch (_: Exception) {
            null
        }
        if (instant != null && !instant.isAfter(now)) return false
    }
    fun flag(name: String): Boolean? {
        val match = Regex(""""$name"\s*:\s*(true|false)""", RegexOption.IGNORE_CASE).find(body) ?: return null
        return match.groupValues[1].equals("true", ignoreCase = true)
    }
    if (flag("pro") == true || flag("active") == true || flag("adfree") == true) return true
    if (flag("pro") == false || flag("active") == false) return false
    val list = Regex(""""entitlements"\s*:\s*\[(.*?)]""", RegexOption.DOT_MATCHES_ALL).find(body)
    if (list != null) {
        val inner = list.groupValues[1].lowercase()
        if ("""["']adfree["']""".toRegex().containsMatchIn(inner) ||
            """["']pro["']""".toRegex().containsMatchIn(inner)
        ) {
            return true
        }
    }
    val one = Regex(""""entitlement"\s*:\s*"([^"]+)"""").find(body)
    if (one != null) {
        val value = one.groupValues[1].lowercase()
        if (value == "adfree" || value == "pro") return true
    }
    return false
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

    fun readWatchlist(): List<WatchItem> = decodeWatch(prefs.getString(KEY_WATCH, "").orEmpty())

    fun writeWatchlist(items: List<WatchItem>) {
        prefs.edit().putString(KEY_WATCH, encodeWatch(items)).commit()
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

    companion object {
        private const val FILE = "rollcalltrack_secure"
        private const val KEY_USER = "app_user_id"
        private const val KEY_PRO = "entitlement_pro"
        private const val KEY_CHECKED = "entitlement_checked_at"
        private const val KEY_WATCH = "watchlist"
        private const val KEY_ALERTS = "alerts_enabled"
        private const val KEY_BASELINE = "alert_baseline"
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
    fun check(userId: String, redemptionToken: String?, redeemUrl: String?): EntitlementRead {
        val url = entitlementRequestUrl(
            base = BillingConfig.entitlementUrl,
            userId = userId,
            redemptionToken = redemptionToken,
            redeemUrl = redeemUrl,
        )
        val response = client.get(url)
        return interpretEntitlement(response.code, response.body, Instant.now())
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
                setRequestProperty("User-Agent", "RollCallTrack/1.0 (Android; com.rollcalltrack.app)")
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
}

data class HttpResult(val code: Int, val body: String)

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
