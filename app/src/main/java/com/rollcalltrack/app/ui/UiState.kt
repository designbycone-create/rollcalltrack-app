package com.rollcalltrack.app.ui

import com.rollcalltrack.app.billing.Plan
import com.rollcalltrack.app.data.Chamber
import com.rollcalltrack.app.updates.UpdateOffer
import com.rollcalltrack.app.data.Member
import com.rollcalltrack.app.data.PartyFilter
import com.rollcalltrack.app.data.RollCall
import com.rollcalltrack.app.data.SavedBill
import com.rollcalltrack.app.data.Trade
import com.rollcalltrack.app.data.TradeSide
import com.rollcalltrack.app.data.WatchItem
import java.time.LocalDate
import java.time.ZoneId

enum class MainTab(val label: String) { Home("Home"), Votes("Votes"), Members("Members"), Foia("FOIA"), More("More") }

enum class VotesPill(val label: String) { House("House"), Senate("Senate"), Bills("Bills"), Trades("Trades") }

data class WebDest(val url: String, val title: String)

data class UiState(
    val tab: MainTab = MainTab.Votes,
    val pill: VotesPill = VotesPill.Senate,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val senate: List<RollCall> = emptyList(),
    val house: List<RollCall> = emptyList(),
    val trades: List<Trade> = emptyList(),
    val members: List<Member> = emptyList(),
    val fromCache: Boolean = false,
    val errors: List<String> = emptyList(),
    val isPro: Boolean = false,
    val userId: String = "",
    val watchlist: List<WatchItem> = emptyList(),
    val savedBills: List<SavedBill> = emptyList(),
    val alertsEnabled: Boolean = false,
    val unseen: List<Trade> = emptyList(),
    val showUpgrade: Boolean = false,
    val upgradeReason: String? = null,
    val plan: Plan = Plan.Monthly,
    val proEmail: String = "",
    val banner: String? = null,
    val restoring: Boolean = false,
    val searchOpen: Boolean = false,
    val searchQuery: String = "",
    val watchOpen: Boolean = false,
    val web: WebDest? = null,
    val tradeSide: TradeSide = TradeSide.ALL,
    val tradeParty: PartyFilter = PartyFilter.ALL,
    val tradeQuery: String = "",
    val showOnboarding: Boolean = false,
    val emailDraft: String = "",
    val newsletterOptIn: Boolean = false,
    val subscribedEmail: String = "",
    val emailSubmitting: Boolean = false,
    val emailError: String? = null,
    val emailNotice: String? = null,
    val updateOffer: UpdateOffer? = null,
) {
    fun saved(key: String): Boolean = watchlist.any { it.key == key }

    fun billSaved(key: String): Boolean = savedBills.any { it.key == key }

    fun tracks(url: String): Boolean =
        saved(url) || savedBills.any { it.url == url || it.key == url }

    fun focusedVotes(): List<RollCall> = when (pill) {
        VotesPill.House -> house
        VotesPill.Senate -> senate
        VotesPill.Bills -> (senate + house).sortedByDescending { it.date }
        VotesPill.Trades -> emptyList()
    }
}

fun headerChamber(state: UiState): Pair<List<RollCall>, String> {
    if (state.tab == MainTab.Votes && state.pill == VotesPill.House) return state.house to "House"
    if (state.tab == MainTab.Votes && state.pill == VotesPill.Senate) return state.senate to "Senate"
    val senate = state.senate.firstOrNull()
    val house = state.house.firstOrNull()
    return when {
        house != null && (senate == null || house.date.isAfter(senate.date)) -> state.house to "House"
        else -> state.senate to "Senate"
    }
}

fun congressToday(): LocalDate = LocalDate.now(ZoneId.of("America/New_York"))

fun billRows(state: UiState): List<RollCall> {
    val seen = LinkedHashSet<String>()
    return (state.senate + state.house).sortedByDescending { it.date }.filter { roll ->
        val key = roll.chamber.name + ":" + roll.issue
        seen.add(key)
    }
}

fun Chamber.label(): String = if (this == Chamber.SENATE) "Senate" else "House"
