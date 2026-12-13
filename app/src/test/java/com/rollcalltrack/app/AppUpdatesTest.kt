package com.rollcalltrack.app

import com.rollcalltrack.app.billing.BillingConfig
import com.rollcalltrack.app.updates.SubscribeResult
import com.rollcalltrack.app.updates.SubscribeSource
import com.rollcalltrack.app.updates.UpdateCheckPolicy
import com.rollcalltrack.app.updates.describeLatestCall
import com.rollcalltrack.app.updates.describeSubscribeCall
import com.rollcalltrack.app.updates.interpretSubscribe
import com.rollcalltrack.app.updates.isAllowedDownloadUrl
import com.rollcalltrack.app.updates.isNewerVersion
import com.rollcalltrack.app.updates.offerFor
import com.rollcalltrack.app.updates.parseLatestRelease
import com.rollcalltrack.app.updates.prepareSubscribe
import com.rollcalltrack.app.updates.subscribeJson
import com.rollcalltrack.app.updates.updateBannerLabel
import com.rollcalltrack.app.updates.userAgentFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdatesTest {
    private val user = "11111111-1111-4111-8111-111111111111"
    private val origin = "https://rollcalltrack.com"

    @Test
    fun buildIdentifiesOneOneZero() {
        assertEquals(4, BuildConfig.VERSION_CODE)
        assertEquals("1.1.0", BuildConfig.VERSION_NAME)
        assertEquals("RollCallTrack-Android/1.1.0", userAgentFor(BuildConfig.VERSION_NAME))
        assertEquals("RollCallTrack-Android/1.1.0", BillingConfig.userAgent)
    }

    @Test
    fun subscribeJsonTrimsLowercasesAndOptsIn() {
        val request = prepareSubscribe(
            rawEmail = "  Ada+Tag@Example.COM ",
            appUserId = user,
            appVersion = "1.0.2",
            newsletter = true,
            source = SubscribeSource.ONBOARDING,
        )
        assertNotNull(request)
        val call = describeSubscribeCall(request!!, origin, "RollCallTrack-Android/1.0.2")
        assertEquals("https://rollcalltrack.com/api/app/subscribe", call.url)
        assertEquals("POST", call.method)
        assertEquals("application/json", call.contentType)
        assertEquals("RollCallTrack-Android/1.0.2", call.userAgent)
        assertEquals(
            """{"email":"ada+tag@example.com","app_user_id":"$user","app_version":"1.0.2","update_alerts":true,"newsletter":true,"source":"onboarding"}""",
            call.body,
        )
        assertEquals(call.body, subscribeJson(request))
    }

    @Test
    fun subscribeJsonLeavesNewsletterUnchecked() {
        val request = prepareSubscribe(
            rawEmail = "ada@rollcall.test",
            appUserId = user,
            appVersion = "1.0.2",
            newsletter = false,
            source = "settings",
        )
        assertNotNull(request)
        assertFalse(request!!.newsletter)
        val body = subscribeJson(request)
        assertTrue(body.contains("\"update_alerts\":true"))
        assertTrue(body.contains("\"newsletter\":false"))
        assertTrue(body.contains("\"source\":\"settings\""))
        assertFalse(body.contains("\"newsletter\":true"))
    }

    @Test
    fun subscribeRejectsBadEmailUserAndSource() {
        assertNull(prepareSubscribe("not-an-email", user, "1.0.2", false, "onboarding"))
        assertNull(prepareSubscribe("ada@", user, "1.0.2", false, "onboarding"))
        assertNull(prepareSubscribe("ada@rollcall", user, "1.0.2", false, "onboarding"))
        assertNull(prepareSubscribe("a@b.c", user, "1.0.2", false, "onboarding"))
        assertNull(prepareSubscribe("ada@@rollcall.test", user, "1.0.2", false, "onboarding"))
        assertNull(prepareSubscribe("a..da@rollcall.test", user, "1.0.2", false, "onboarding"))
        assertNull(prepareSubscribe("", user, "1.0.2", false, "onboarding"))
        assertNull(prepareSubscribe("ada@rollcall.test", "not a user", "1.0.2", false, "onboarding"))
        assertNull(prepareSubscribe("ada@rollcall.test", user, "1.0.2", false, "banner"))
        assertNull(prepareSubscribe("ada@rollcall.test", user, "", true, "settings"))
        assertNull(prepareSubscribe("ada@rollcall.test", user, "1.0.2", true, "ONBOARDING"))
    }

    @Test
    fun subscribeResponseTreatsSuccessAndFailure() {
        assertTrue(interpretSubscribe(200, """{"ok":true}""") is SubscribeResult.Ok)
        assertTrue(interpretSubscribe(204, "") is SubscribeResult.Ok)
        val failed = interpretSubscribe(500, "<html>nope</html>")
        assertTrue(failed is SubscribeResult.Failed)
        assertTrue((failed as SubscribeResult.Failed).message.contains("Couldn't save"))
        assertTrue(interpretSubscribe(400, """{"error":"nope"}""") is SubscribeResult.Failed)
        assertTrue(interpretSubscribe(302, "") is SubscribeResult.Failed)
    }

    @Test
    fun latestJsonParsesAndComparesVersionCodes() {
        val call = describeLatestCall(origin, "RollCallTrack-Android/1.0.2")
        assertEquals("https://rollcalltrack.com/api/app/latest", call.url)
        assertEquals("GET", call.method)
        assertEquals("RollCallTrack-Android/1.0.2", call.userAgent)
        val release = parseLatestRelease(
            """
            {"versionCode":5,"versionName":"1.1.1","downloadUrl":"https://rollcalltrack.com/app/download","releaseNotes":"Line\nTwo"}
            """.trim(),
        )
        assertNotNull(release)
        assertEquals(5, release!!.versionCode)
        assertEquals("1.1.1", release.versionName)
        assertEquals("https://rollcalltrack.com/app/download", release.downloadUrl)
        assertEquals("Line\nTwo", release.releaseNotes)
        assertTrue(isNewerVersion(release.versionCode, BuildConfig.VERSION_CODE))
        assertTrue(isNewerVersion(4, 3))
        assertFalse(isNewerVersion(3, 3))
        assertFalse(isNewerVersion(2, 3))
        assertFalse(isNewerVersion(0, 3))
        val offer = offerFor(release, currentVersionCode = 4, dismissedVersionCode = 0)
        assertEquals("Update available (v1.1.1) — Tap to download", offer?.label)
        assertEquals("Update available (v1.0.3) — Tap to download", updateBannerLabel("v1.0.3"))
        assertNull(offerFor(release, currentVersionCode = 5, dismissedVersionCode = 0))
        assertNull(offerFor(release, currentVersionCode = 4, dismissedVersionCode = 5))
        assertNull(offerFor(release, currentVersionCode = 4, dismissedVersionCode = 6))
        assertNotNull(offerFor(release, currentVersionCode = 4, dismissedVersionCode = 4))
    }

    @Test
    fun latestJsonRejectsUnreadablePayloads() {
        assertNull(parseLatestRelease("<!DOCTYPE html><html></html>"))
        assertNull(parseLatestRelease("""{"versionName":"1.0.3"}"""))
        assertNull(parseLatestRelease("""{"versionCode":"4","versionName":"1.0.3","downloadUrl":"https://rollcalltrack.com/app/download"}"""))
        assertNull(parseLatestRelease("""{"versionCode":4.2,"versionName":"1.0.3","downloadUrl":"https://rollcalltrack.com/app/download"}"""))
        assertNull(parseLatestRelease("""{"versionCode":0,"versionName":"1.0.3","downloadUrl":"https://rollcalltrack.com/app/download"}"""))
        val noNotes = parseLatestRelease(
            """{"versionCode":5,"versionName":"1.1.0","downloadUrl":"https://github.com/designbycone-create/rollcalltrack-app/releases/latest"}""",
        )
        assertNotNull(noNotes)
        assertNull(noNotes!!.releaseNotes)
        assertEquals(5, noNotes.versionCode)
    }

    @Test
    fun downloadUrlAllowlist() {
        assertTrue(isAllowedDownloadUrl("https://rollcalltrack.com/app/download"))
        assertTrue(isAllowedDownloadUrl("https://rollcalltrack.com/"))
        assertTrue(isAllowedDownloadUrl("  https://github.com/designbycone-create/rollcalltrack-app/releases/download/v1.0.2/app.apk"))
        assertFalse(isAllowedDownloadUrl("http://rollcalltrack.com/app/download"))
        assertFalse(isAllowedDownloadUrl("https://rollcalltrack.com"))
        assertFalse(isAllowedDownloadUrl("https://rollcalltrack.com.evil/app"))
        assertFalse(isAllowedDownloadUrl("https://evil.com/https://rollcalltrack.com/app"))
        assertFalse(isAllowedDownloadUrl("https://github.com/designbycone-create/rollcalltrack-app"))
        assertFalse(isAllowedDownloadUrl("https://github.com/designbycone-create/rollcalltrack-app-evil/releases"))
        assertFalse(isAllowedDownloadUrl("https://github.com/other/rollcalltrack-app/releases"))
        assertFalse(isAllowedDownloadUrl("HTTPS://rollcalltrack.com/app/download"))
        assertFalse(isAllowedDownloadUrl("https://user:pass@rollcalltrack.com/app"))
        val sneaky = parseLatestRelease(
            """{"versionCode":9,"versionName":"9.0.0","downloadUrl":"https://evil.example/app.apk","releaseNotes":"nope"}""",
        )
        assertNotNull(sneaky)
        assertNull(offerFor(sneaky!!, currentVersionCode = 3, dismissedVersionCode = 0))
    }

    @Test
    fun updateCheckIsCachedForSixHours() {
        val now = 10_000_000_000L
        assertTrue(UpdateCheckPolicy.shouldFetch(0L, now))
        assertFalse(UpdateCheckPolicy.shouldFetch(now - UpdateCheckPolicy.CACHE_TTL_MS + 1, now))
        assertTrue(UpdateCheckPolicy.shouldFetch(now - UpdateCheckPolicy.CACHE_TTL_MS, now))
        assertTrue(UpdateCheckPolicy.shouldFetch(now + 5_000, now))
        assertEquals(6L * 60L * 60L * 1000L, UpdateCheckPolicy.CACHE_TTL_MS)
    }
}
