package com.rollcalltrack.app

import com.rollcalltrack.app.billing.EntitlementPolicy
import com.rollcalltrack.app.billing.EntitlementRead
import com.rollcalltrack.app.billing.PurchaseLinks
import com.rollcalltrack.app.billing.entitlementRequestUrl
import com.rollcalltrack.app.billing.interpretEntitlement
import com.rollcalltrack.app.billing.parseRedemption
import com.rollcalltrack.app.data.Chamber
import com.rollcalltrack.app.data.FeedParsers
import com.rollcalltrack.app.data.Outcome
import com.rollcalltrack.app.data.PartyFilter
import com.rollcalltrack.app.data.Trade
import com.rollcalltrack.app.data.TradeSide
import com.rollcalltrack.app.data.WatchItem
import com.rollcalltrack.app.data.decodeWatch
import com.rollcalltrack.app.data.encodeWatch
import com.rollcalltrack.app.data.filterTrades
import com.rollcalltrack.app.data.nextHttpsUrl
import com.rollcalltrack.app.data.outcomeOf
import com.rollcalltrack.app.data.sessionLine
import com.rollcalltrack.app.data.toggleWatch
import com.rollcalltrack.app.data.unseenTrades
import com.rollcalltrack.app.data.yeaFraction
import com.rollcalltrack.app.web.AdBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class LogicTest {
    @Test
    fun senateFeedParsesLiveTallies() {
        val votes = FeedParsers.parseVotes(fixture("senate.html"), Chamber.SENATE)
        assertTrue(votes.size >= 20)
        val first = votes.first()
        assertEquals(302, first.number)
        assertEquals(46, first.yea)
        assertEquals(50, first.nay)
        assertEquals(Outcome.REJECTED, first.outcome)
        assertTrue(first.title.contains("Venezuela"))
        assertFalse(first.title.contains("On the Motion"))
        assertEquals("/bills/s-119-2026-302", first.path)
        assertEquals(Outcome.CONFIRMED, votes[1].outcome)
        assertTrue(votes[1].title.contains("Zachary Paul West"))
    }

    @Test
    fun houseFeedParsesPassage() {
        val votes = FeedParsers.parseVotes(fixture("house.html"), Chamber.HOUSE)
        assertTrue(votes.size >= 20)
        val first = votes.first()
        assertEquals(355, first.number)
        assertEquals(376, first.yea)
        assertEquals(43, first.nay)
        assertEquals(Outcome.PASSED, first.outcome)
        assertEquals("Farm, Food, and National Security Act", first.title)
        assertTrue(first.url.startsWith("https://rollcalltrack.com/bills/119-2-355"))
    }

    @Test
    fun tradesAndMembersParse() {
        val trades = FeedParsers.parseTrades(fixture("trades.html"))
        assertEquals(12, trades.size)
        assertEquals("Steve Cohen", trades.first().member)
        assertEquals("BUY", trades.first().side())
        assertTrue(trades.first().asset.contains("Treas"))
        val sp = trades.first { it.asset.contains("S&P Global") }
        assertEquals("Carol D. Miller", sp.member)
        assertEquals("R", sp.party)
        val members = FeedParsers.parseMembers(fixture("members.html"))
        assertTrue(members.size >= 20)
        assertTrue(members.any { it.name == "Mark Tedford" && it.party == "R" && it.state == "Oklahoma" })
    }

    @Test
    fun outcomesAndSession() {
        assertEquals(Outcome.AGREED, outcomeOf("Cloture Motion Agreed to"))
        assertEquals(Outcome.FAILED, outcomeOf("Failed"))
        assertEquals(0.5f, yeaFraction(0, 0))
        assertEquals(46f / 96f, yeaFraction(46, 50))
        val today = LocalDate.of(2026, 12, 10)
        val votes = FeedParsers.parseVotes(fixture("senate.html"), Chamber.SENATE)
        val line = sessionLine(votes, "Senate", today)
        assertTrue(line.inSession)
        assertEquals("Senate in session", line.label)
        assertEquals("Last vote #302 · Dec 10", line.lastVote)
        assertFalse(sessionLine(votes, "Senate", LocalDate.of(2026, 12, 13)).inSession)
    }

    @Test
    fun purchaseLinkRefusesPlaceholderAndSandbox() {
        val user = "11111111-1111-4111-8111-111111111111"
        assertNull(PurchaseLinks.url("REPLACE_WITH_REVENUECAT_WEB_PURCHASE_LINK_TOKEN", user, "monthly", ""))
        assertNull(PurchaseLinks.url("sandbox_abc123", user, "monthly", ""))
        assertNull(PurchaseLinks.url("test_token", user, "annual", ""))
        assertNull(PurchaseLinks.url("https://pay.rev.cat/abc", user, "monthly", ""))
        assertFalse(PurchaseLinks.isActiveProductionToken("rc_sandbox_123456"))
        val url = PurchaseLinks.url("prodToken123", user, "monthly", "")
        assertEquals("https://pay.rev.cat/prodToken123/$user?metadata[plan]=monthly", url)
        val withPackage = PurchaseLinks.url("prodToken123", user, "annual", "\$rc_annual")
        assertNotNull(withPackage)
        assertTrue(withPackage!!.startsWith("https://pay.rev.cat/"))
        assertTrue(withPackage.contains("package_id="))
        assertFalse(withPackage.contains("sandbox"))
    }

    @Test
    fun redemptionAndEntitlementContract() {
        val link = parseRedemption("rc-3fbf200a7c://redeem_web_purchase?redemption_token=abc%2B1")
        assertEquals("abc+1", link?.token)
        assertEquals("rc-3fbf200a7c", link?.scheme)
        val success = parseRedemption("rctrack://purchase?app_user_id=u1&redeem_url=https%3A%2F%2Fpay.rev.cat%2Fx")
        assertEquals("https://pay.rev.cat/x", success?.redeemUrl)
        assertNull(parseRedemption("https://example.com/nope"))
        val endpoint = entitlementRequestUrl(
            "https://rollcalltrack.com/api/entitlement",
            "user-1",
            "tok",
            "https://pay.rev.cat/redeem",
        )
        assertTrue(endpoint.startsWith("https://rollcalltrack.com/api/entitlement?"))
        assertTrue(endpoint.contains("app_uid=user-1"))
        assertTrue(endpoint.contains("redemption_token=tok"))
        val now = Instant.parse("2026-12-13T00:00:00Z")
        assertEquals(EntitlementRead.Pro, interpretEntitlement(200, """{"pro":true,"entitlement":"adfree"}""", now))
        assertEquals(EntitlementRead.NotPro, interpretEntitlement(200, """{"pro":false}""", now))
        assertEquals(
            EntitlementRead.NotPro,
            interpretEntitlement(200, """{"pro":true,"expires_at":"2026-01-01T00:00:00Z"}""", now),
        )
        assertEquals(EntitlementRead.Pro, interpretEntitlement(200, """{"entitlements":["adfree"]}""", now))
        assertEquals(EntitlementRead.Unreadable, interpretEntitlement(403, "<html>challenge</html>", now))
        assertEquals(EntitlementRead.Unreadable, interpretEntitlement(200, "<!DOCTYPE html><html></html>", now))
        assertEquals(EntitlementRead.NotPro, interpretEntitlement(404, "", now))
    }

    @Test
    fun cachePolicyAndWatchlist() {
        val now = 1_000_000L
        val freshPro = com.rollcalltrack.app.billing.CachedEntitlement(true, now - 60_000)
        val stalePro = com.rollcalltrack.app.billing.CachedEntitlement(true, now - EntitlementPolicy.PRO_TTL_MS - 1)
        val oldPro = com.rollcalltrack.app.billing.CachedEntitlement(true, now - EntitlementPolicy.OFFLINE_GRACE_MS - 1)
        val free = com.rollcalltrack.app.billing.CachedEntitlement(false, now - 1_000)
        assertTrue(EntitlementPolicy.freshEnough(freshPro, now))
        assertFalse(EntitlementPolicy.freshEnough(stalePro, now))
        assertTrue(EntitlementPolicy.offlinePro(stalePro, now))
        assertFalse(EntitlementPolicy.offlinePro(oldPro, now))
        assertFalse(EntitlementPolicy.offlinePro(free, now))
        val item = WatchItem("vote", "https://rollcalltrack.com/bills/s-119-2026-302", "Venezuela", "Roll call #302", "https://rollcalltrack.com/bills/s-119-2026-302")
        val saved = toggleWatch(emptyList(), item)
        assertEquals(1, saved.size)
        assertTrue(toggleWatch(saved, item).isEmpty())
        assertEquals(saved, decodeWatch(encodeWatch(saved)))
    }

    @Test
    fun tradeFiltersAndAlerts() {
        val trades = FeedParsers.parseTrades(fixture("trades.html"))
        assertEquals(1, filterTrades(trades, TradeSide.BUY, PartyFilter.R, "").size)
        assertTrue(filterTrades(trades, TradeSide.ALL, PartyFilter.ALL, "tesla").any { it.asset.contains("TESLA") })
        assertTrue(unseenTrades(emptySet(), trades).isEmpty())
        val unseen = unseenTrades(setOf("not-a-real-key"), trades)
        assertEquals(trades.size, unseen.size)
        val known = trades.map { it.identity() }.toSet()
        assertTrue(unseenTrades(known, trades).isEmpty())
    }

    @Test
    fun adBlockHidesAdsenseAndDoesNotShipAPublisher() {
        assertTrue(AdBlock.isAdUrl("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js"))
        assertTrue(AdBlock.isAdUrl("https://googleads.g.doubleclick.net/pagead/ads"))
        assertFalse(AdBlock.isAdUrl("https://rollcalltrack.com/senate-live-votes"))
        assertFalse(AdBlock.isAdUrl("https://www.google.com/search"))
        assertTrue(AdBlock.isSiteUrl("https://rollcalltrack.com/foia"))
        assertFalse(AdBlock.isSiteUrl("http://rollcalltrack.com/foia"))
        assertTrue(AdBlock.injectionJs.contains("adsbygoogle"))
        assertTrue(AdBlock.injectionJs.contains("googlesyndication"))
        assertFalse(AdBlock.injectionJs.contains("ca-pub-"))
        assertFalse(AdBlock.STYLE.contains("ca-pub-"))
    }

    @Test
    fun redirectsStayOnHttps() {
        assertEquals(
            "https://rollcalltrack.com/members",
            nextHttpsUrl("https://rollcalltrack.com/senate-live-votes", "/members"),
        )
        try {
            nextHttpsUrl("https://rollcalltrack.com/", "http://rollcalltrack.com/")
            throw AssertionError("cleartext redirect should fail")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message!!.contains("non-https"))
        }
    }

    private fun fixture(name: String): String =
        requireNotNull(LogicTest::class.java.classLoader!!.getResourceAsStream(name)) {
            name
        }.bufferedReader().readText()
}
