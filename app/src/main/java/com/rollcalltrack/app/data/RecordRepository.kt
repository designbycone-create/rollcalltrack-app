package com.rollcalltrack.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class RecordSnapshot(
    val senate: List<RollCall>,
    val house: List<RollCall>,
    val trades: List<Trade>,
    val members: List<Member>,
    val fromCache: Boolean,
    val errors: List<String>,
)

/**
 * Live public pages on rollcalltrack.com. HTTPS only. Responses are cached on disk
 * so a failed refresh can still show the last record.
 */
class RecordRepository(
    private val cacheDir: File,
    private val client: HttpsClient = HttpsClient(),
) {
    suspend fun load(force: Boolean, cacheTtlMs: Long): RecordSnapshot = withContext(Dispatchers.IO) {
        coroutineScope {
            val senate = async { loadFeed("senate.html", SENATE_URL, force, cacheTtlMs) }
            val house = async { loadFeed("house.html", HOUSE_URL, force, cacheTtlMs) }
            val home = async { loadFeed("home.html", HOME_URL, force, cacheTtlMs) }
            val members = async { loadFeed("members.html", MEMBERS_URL, force, cacheTtlMs) }
            val senateFeed = senate.await()
            val houseFeed = house.await()
            val homeFeed = home.await()
            val memberFeed = members.await()
            val errors = mutableListOf<String>()
            val senateVotes = senateFeed.body?.let { FeedParsers.parseVotes(it, Chamber.SENATE) }.orEmpty()
            val houseVotes = houseFeed.body?.let { FeedParsers.parseVotes(it, Chamber.HOUSE) }.orEmpty()
            val trades = homeFeed.body?.let { FeedParsers.parseTrades(it) }.orEmpty()
            val people = memberFeed.body?.let { FeedParsers.parseMembers(it) }.orEmpty()
            if (senateFeed.error != null || senateVotes.isEmpty()) errors += "Senate votes are temporarily unavailable."
            if (houseFeed.error != null || houseVotes.isEmpty()) errors += "House votes are temporarily unavailable."
            if (homeFeed.error != null || trades.isEmpty()) errors += "STOCK Act filings are temporarily unavailable."
            if (memberFeed.error != null || people.isEmpty()) errors += "The member directory is temporarily unavailable."
            RecordSnapshot(
                senate = senateVotes,
                house = houseVotes,
                trades = trades,
                members = people,
                fromCache = listOf(senateFeed, houseFeed, homeFeed, memberFeed).any { it.stale },
                errors = errors,
            )
        }
    }

    private fun loadFeed(name: String, url: String, force: Boolean, ttlMs: Long): CachedBody {
        cacheDir.mkdirs()
        val bodyFile = File(cacheDir, name)
        val timeFile = File(cacheDir, "$name.time")
        if (!force && bodyFile.exists() && timeFile.exists()) {
            val savedAt = timeFile.readText().trim().toLongOrNull() ?: 0L
            if (System.currentTimeMillis() - savedAt < ttlMs) {
                return CachedBody(bodyFile.readText(), stale = false, error = null)
            }
        }
        return try {
            val body = client.get(url)
            bodyFile.writeText(body)
            timeFile.writeText(System.currentTimeMillis().toString())
            CachedBody(body, stale = false, error = null)
        } catch (error: Exception) {
            if (bodyFile.exists()) {
                CachedBody(bodyFile.readText(), stale = true, error = error.message)
            } else {
                CachedBody(null, stale = false, error = error.message ?: "Request failed")
            }
        }
    }

    private data class CachedBody(val body: String?, val stale: Boolean, val error: String?)

    companion object {
        const val SENATE_URL = "https://rollcalltrack.com/senate-live-votes"
        const val HOUSE_URL = "https://rollcalltrack.com/house-live-votes"
        const val HOME_URL = "https://rollcalltrack.com/"
        const val MEMBERS_URL = "https://rollcalltrack.com/members"
        const val FREE_TTL_MS = 15L * 60L * 1000L
        const val PRO_TTL_MS = 2L * 60L * 1000L
    }
}

/** HTTPS GET with manual redirects. Cleartext locations are refused. */
class HttpsClient {
    fun get(url: String, maxBytes: Int = 1_500_000): String {
        var current = url
        repeat(5) {
            if (!current.startsWith("https://")) error("Blocked non-https URL")
            val connection = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 12_000
                readTimeout = 20_000
                requestMethod = "GET"
                setRequestProperty("Accept", "text/html,application/xhtml+xml")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location") ?: error("Redirect without a location")
                    current = nextHttpsUrl(current, location)
                    return@repeat
                }
                if (code !in 200..299) error("HTTP $code")
                val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                return if (text.length > maxBytes) text.substring(0, maxBytes) else text
            } finally {
                connection.disconnect()
            }
        }
        error("Too many redirects")
    }

    companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36 RollCallTrack/1.0"
    }
}

fun nextHttpsUrl(current: String, location: String): String {
    val next = URL(URL(current), location)
    if (!next.protocol.equals("https", ignoreCase = true)) {
        error("Blocked non-https redirect")
    }
    return next.toString()
}
