package com.rollcalltrack.app

import com.rollcalltrack.app.data.Chamber
import com.rollcalltrack.app.data.Outcome
import com.rollcalltrack.app.data.RollCall
import com.rollcalltrack.app.data.Trade
import com.rollcalltrack.app.data.alertsOpenUri
import com.rollcalltrack.app.data.billFingerprint
import com.rollcalltrack.app.data.csvField
import com.rollcalltrack.app.data.decodeBills
import com.rollcalltrack.app.data.encodeBills
import com.rollcalltrack.app.data.itemOpenUri
import com.rollcalltrack.app.data.parseItemOpen
import com.rollcalltrack.app.data.planBackgroundAlerts
import com.rollcalltrack.app.data.savedBillFrom
import com.rollcalltrack.app.data.toCsv
import com.rollcalltrack.app.data.toggleBill
import com.rollcalltrack.app.data.tradesExport
import com.rollcalltrack.app.data.withLatestVotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ProFeaturesTest {
    @Test
    fun releaseIdentityIsSharedByBothEditions() {
        assertEquals("com.rollcalltrack.app", BuildConfig.APPLICATION_ID)
        assertEquals(4, BuildConfig.VERSION_CODE)
        assertEquals("1.1.0", BuildConfig.VERSION_NAME)
        if (BuildConfig.FLAVOR == "owner") {
            assertTrue(BuildConfig.PRO_PREUNLOCKED)
        } else {
            assertEquals("public", BuildConfig.FLAVOR)
            assertFalse(BuildConfig.PRO_PREUNLOCKED)
        }
    }

    @Test
    fun savedBillsRoundTripAndToggle() {
        val bill = savedBillFrom(vote(number = 10, result = "Rejected"))
        val saved = toggleBill(emptyList(), bill)
        assertEquals(1, saved.size)
        assertEquals(saved, decodeBills(encodeBills(saved)))
        assertTrue(toggleBill(saved, bill).isEmpty())
        val newer = vote(number = 11, result = "Passed", day = 2)
        val refreshed = withLatestVotes(saved, listOf(newer))
        assertEquals("Passed", refreshed.first().status)
        assertEquals(11, refreshed.first().voteNumber)
        assertTrue(refreshed.first().voteLabel.contains("#11"))
        assertEquals(bill.key, refreshed.first().key)
    }

    @Test
    fun csvEscapesCommaQuoteAndNewline() {
        assertEquals("plain", csvField("plain"))
        assertEquals("\"hello, world\"", csvField("hello, world"))
        assertEquals("\"a\"\"b\"", csvField("a\"b"))
        assertEquals("\"x\ny\"", csvField("x\ny"))
        val csv = toCsv(
            listOf("Name", "Note"),
            listOf(listOf("Ada", "hello, \"world\"")),
        )
        assertEquals("Name,Note\r\nAda,\"hello, \"\"world\"\"\"\r\n", csv)
    }

    @Test
    fun tradesExportKeepsFilteredRows() {
        val trade = trade("Steve Cohen", "D", "TN")
        val table = tradesExport(listOf(trade), "2026-12-13")
        assertEquals("rollcalltrack-trades-2026-12-13", table.filenameStem)
        assertEquals(1, table.rows.size)
        assertEquals("BUY", table.rows[0][3])
        val csv = toCsv(table.headers, table.rows)
        assertTrue(csv.startsWith("Member,Party,State,Side,Asset,Amount,Trade date,Filed,URL\r\n"))
        assertTrue(csv.contains("Steve Cohen"))
        assertTrue(csv.contains("https://rollcalltrack.com/members/steve-cohen"))
    }

    @Test
    fun notificationLinksStayOnTheRecord() {
        val uri = itemOpenUri("https://rollcalltrack.com/bills/s-1", "S. 1, \"test\"")
        val parsed = parseItemOpen(uri)
        assertEquals("https://rollcalltrack.com/bills/s-1", parsed?.url)
        assertEquals("S. 1, \"test\"", parsed?.title)
        assertFalse(parsed!!.alerts)
        assertTrue(parseItemOpen(alertsOpenUri())!!.alerts)
        assertNull(parseItemOpen("https://rollcalltrack.com/bills/s-1"))
        assertNull(parseItemOpen("rollcalltrack://item?target=record&url=http://rollcalltrack.com/x&title=X"))
        assertNull(parseItemOpen("rollcalltrack://pro/activate?session_id=cs_live_abc"))
    }

    @Test
    fun firstLookSeedsBaselinesWithoutABacklog() {
        val vote = vote(number = 10, result = "Rejected", title = "Nomination of Steve Cohen")
        val filing = trade("Steve Cohen", "D", "TN")
        val plan = planBackgroundAlerts(
            watchMembers = listOf("Steve Cohen"),
            savedBills = emptyList(),
            votes = listOf(vote),
            trades = listOf(filing),
            seenTrades = emptySet(),
            seenVotes = emptySet(),
        )
        assertTrue(plan.hits.isEmpty())
        assertTrue(filing.identity() in plan.nextTradeKeys)
        assertTrue(vote.url in plan.nextVoteKeys)
    }

    @Test
    fun alertsMatchWatchlistMembersAndSavedBills() {
        val known = trade("Pat Other", "R", "TX")
        val fresh = trade("Steve Cohen", "D", "TN", asset = "Treasury bills")
        val quiet = planBackgroundAlerts(
            watchMembers = listOf("Someone Else"),
            savedBills = emptyList(),
            votes = emptyList(),
            trades = listOf(fresh),
            seenTrades = setOf(known.identity()),
            seenVotes = setOf("seed"),
        )
        assertTrue(quiet.hits.isEmpty())

        val matched = planBackgroundAlerts(
            watchMembers = listOf("Steve Cohen"),
            savedBills = emptyList(),
            votes = listOf(vote(number = 20, result = "Agreed", title = "Nomination of Steve Cohen")),
            trades = listOf(fresh),
            seenTrades = setOf(known.identity()),
            seenVotes = setOf("https://rollcalltrack.com/bills/old"),
        )
        assertEquals(2, matched.hits.size)
        assertTrue(matched.hits.any { it.title == "STOCK Act filing" && it.text.contains("Steve Cohen") })
        assertTrue(matched.hits.any { it.title == "Roll call vote" && it.text.contains("Steve Cohen") })

        val saved = savedBillFrom(vote(number = 10, result = "Rejected"))
        val newer = vote(number = 12, result = "Passed", day = 3)
        val bills = planBackgroundAlerts(
            watchMembers = emptyList(),
            savedBills = listOf(saved),
            votes = listOf(newer),
            trades = emptyList(),
            seenTrades = emptySet(),
            seenVotes = emptySet(),
        )
        assertEquals(1, bills.hits.size)
        assertEquals("Saved bill update", bills.hits.first().title)
        assertEquals("Passed", bills.updatedBills.first().status)
        assertEquals(billFingerprint(newer), billFingerprint(bills.updatedBills.first()))

        val unchanged = planBackgroundAlerts(
            watchMembers = emptyList(),
            savedBills = listOf(saved),
            votes = listOf(vote(number = 10, result = "Rejected")),
            trades = emptyList(),
            seenTrades = setOf("seed"),
            seenVotes = setOf("seed"),
        )
        assertTrue(unchanged.hits.isEmpty())
    }

    private fun vote(
        number: Int,
        result: String,
        day: Int = 1,
        title: String = "Farm bill",
    ): RollCall = RollCall(
        chamber = Chamber.SENATE,
        number = number,
        issue = "S. 1",
        result = result,
        outcome = if (result == "Passed") Outcome.PASSED else Outcome.REJECTED,
        yea = 51,
        nay = 49,
        date = LocalDate.of(2026, 12, day),
        title = title,
        question = "On Passage",
        path = "/bills/s-1-$number",
    )

    private fun trade(
        member: String,
        party: String,
        state: String,
        asset: String = "U.S. Treasuries",
    ): Trade = Trade(
        member = member,
        party = party,
        state = state,
        memberPath = "/members/" + member.lowercase().replace(' ', '-'),
        type = "purchase",
        asset = asset,
        amount = "\$1,001 - \$15,000",
        tradeDate = "12/1/2026",
        filedDate = "12/2/2026",
    )
}
