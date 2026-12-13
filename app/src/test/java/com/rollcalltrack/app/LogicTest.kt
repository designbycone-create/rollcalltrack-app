package com.rollcalltrack.app

import com.rollcalltrack.app.billing.CheckoutLinks
import com.rollcalltrack.app.billing.EntitlementPolicy
import com.rollcalltrack.app.billing.EntitlementRead
import com.rollcalltrack.app.billing.Plan
import com.rollcalltrack.app.billing.checkoutButtonLabel
import com.rollcalltrack.app.billing.parseProActivation
import com.rollcalltrack.app.billing.parseProStatus
import com.rollcalltrack.app.billing.proStatusRequestUrl
import com.rollcalltrack.app.billing.readProStatus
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
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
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
    fun checkoutUrlsEncodePlanAndUser() {
        val user = "User_ID-42"
        val base = "https://rollcalltrack.com/pro/checkout"
        val encodedUser = URLEncoder.encode(user, StandardCharsets.UTF_8.name())
        val monthly = CheckoutLinks.url(base, user, "monthly", null)
        assertEquals("$base?plan=monthly&app_user_id=$encodedUser", monthly)
        assertEquals("monthly", Plan.Monthly.key)
        assertEquals("Monthly · \$1.99/mo", checkoutButtonLabel(Plan.Monthly))
        val yearly = CheckoutLinks.url(base, user, "yearly", "ada+tag@rollcall.test")
        assertEquals(
            "$base?plan=yearly&app_user_id=$encodedUser&email=ada%2Btag%40rollcall.test",
            yearly,
        )
        assertEquals("yearly", Plan.Yearly.key)
        assertTrue(checkoutButtonLabel(Plan.Yearly).contains("Save 16%"))
        assertTrue(yearly!!.contains("plan=yearly"))
        assertNull(CheckoutLinks.url(base, "not a user", "monthly", null))
        assertNull(CheckoutLinks.url(base, user, "annual", null))
        assertNull(CheckoutLinks.url("http://rollcalltrack.com/pro/checkout", user, "monthly", null))
    }

    @Test
    fun activationDeepLinkParsesSession() {
        val link = parseProActivation("rollcalltrack://pro/activate?session_id=cs_live_abc123")
        assertEquals("cs_live_abc123", link?.sessionId)
        val encoded = parseProActivation("rollcalltrack://pro/activate?session_id=cs_live_abc%5F2")
        assertEquals("cs_live_abc_2", encoded?.sessionId)
        val bare = parseProActivation("rollcalltrack://pro/activate")
        assertNotNull(bare)
        assertNull(bare?.sessionId)
        val ignored = parseProActivation("rollcalltrack://pro/activate?session_id=not-a-session")
        assertNotNull(ignored)
        assertNull(ignored?.sessionId)
        assertNull(parseProActivation("https://rollcalltrack.com/pro/welcome?session_id=cs_live_abc123"))
        assertNull(parseProActivation("rollcalltrack://billing/activate?session_id=cs_live_abc123"))
        assertNull(parseProActivation("rctrack://pro/activate?session_id=cs_live_abc123"))
    }

    @Test
    fun proStatusJsonReadsActiveAndEmail() {
        val active = parseProStatus(
            """{"active":true,"status":"active","plan":"yearly","updatedAt":"2026-12-13T00:00:00Z","email":"ada@rollcall.test"}""",
        )
        assertNotNull(active)
        assertTrue(active!!.active)
        assertEquals("active", active.status)
        assertEquals("yearly", active.plan)
        assertEquals("2026-12-13T00:00:00Z", active.updatedAt)
        assertEquals("ada@rollcall.test", active.email)
        val trialing = readProStatus(200, """{"active": true, "status": "trialing", "email": "a@b.co"}""")
        assertEquals(EntitlementRead.Pro, trialing.read)
        assertEquals("a@b.co", trialing.details?.email)
        val inactive = parseProStatus("""{"active":false,"status":"none"}""")
        assertNotNull(inactive)
        assertFalse(inactive!!.active)
        assertNull(inactive.email)
        assertEquals(EntitlementRead.NotPro, readProStatus(200, """{"active":false,"status":"canceled"}""").read)
        assertEquals(
            EntitlementRead.NotPro,
            readProStatus(200, """{"active":false,"status":"active"}""").read,
        )
        assertEquals(EntitlementRead.Unreadable, readProStatus(200, """{"status":"active"}""").read)
        assertEquals(EntitlementRead.Unreadable, readProStatus(500, """{"active":true}""").read)
        assertEquals(EntitlementRead.Unreadable, readProStatus(200, "<!DOCTYPE html><html></html>").read)
        val endpoint = proStatusRequestUrl(
            "https://rollcalltrack.com/api/pro/status",
            "user_1",
            "ada@rollcall.test",
            "cs_live_abc",
        )
        assertEquals(
            "https://rollcalltrack.com/api/pro/status?app_user_id=user_1&email=ada%40rollcall.test&session_id=cs_live_abc",
            endpoint,
        )
        assertEquals(
            "https://rollcalltrack.com/api/pro/status?email=ada%40rollcall.test",
            proStatusRequestUrl("https://rollcalltrack.com/api/pro/status", email = "ada@rollcall.test"),
        )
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
