package com.rollcalltrack.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rollcalltrack.app.BuildConfig
import com.rollcalltrack.app.R
import com.rollcalltrack.app.billing.BillingConfig
import com.rollcalltrack.app.data.SavedBill
import com.rollcalltrack.app.data.billKey
import com.rollcalltrack.app.ui.components.ProMark
import com.rollcalltrack.app.ui.components.ReceiptEmailField
import com.rollcalltrack.app.data.Member
import com.rollcalltrack.app.data.PartyFilter
import com.rollcalltrack.app.data.RollCall
import com.rollcalltrack.app.data.SearchHit
import com.rollcalltrack.app.data.Trade
import com.rollcalltrack.app.data.TradeSide
import com.rollcalltrack.app.data.WatchItem
import com.rollcalltrack.app.data.filterTrades
import com.rollcalltrack.app.data.searchRecord
import com.rollcalltrack.app.ui.MainTab
import com.rollcalltrack.app.ui.UiState
import com.rollcalltrack.app.ui.VotesPill
import com.rollcalltrack.app.ui.billRows
import com.rollcalltrack.app.ui.components.OutcomePill
import com.rollcalltrack.app.ui.components.SectionLabel
import com.rollcalltrack.app.ui.components.SidePill
import com.rollcalltrack.app.ui.components.TradeCard
import com.rollcalltrack.app.ui.components.VoteCard
import com.rollcalltrack.app.ui.components.civicCard
import com.rollcalltrack.app.ui.label
import com.rollcalltrack.app.ui.theme.Civic
import com.rollcalltrack.app.ui.theme.SerifTitle

@Composable
fun HomeScreen(
    state: UiState,
    onOpen: (String, String) -> Unit,
    onSave: (RollCall) -> Unit,
    onTracking: () -> Unit,
    onAlerts: () -> Unit,
    onExport: () -> Unit,
) {
    val featured = state.senate.firstOrNull() ?: state.house.firstOrNull()
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            SectionLabel("Tracking")
            TrackingStrip(state.isPro, onTracking, onAlerts, onExport)
        }
        item {
            SectionLabel("The record")
            if (featured != null) {
                VoteCard(featured, state.saved(featured.url), { onOpen(featured.url, featured.title) }) { onSave(featured) }
            } else if (state.loading) {
                Quiet("Loading the record…")
            } else {
                Quiet(state.errors.firstOrNull() ?: "No roll calls yet.")
            }
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Senate", state.senate.firstOrNull()?.let { "#${it.number}" } ?: "—", Modifier.weight(1f))
                StatCard("House", state.house.firstOrNull()?.let { "#${it.number}" } ?: "—", Modifier.weight(1f))
            }
        }
        state.trades.firstOrNull()?.let { trade ->
            item {
                SectionLabel("Newest STOCK Act filing")
                TradeCard(trade) { onOpen(trade.memberUrl, trade.member) }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
fun VotesScreen(
    state: UiState,
    onPill: (VotesPill) -> Unit,
    onOpen: (String, String) -> Unit,
    onSaveVote: (RollCall) -> Unit,
    onSaveMember: (Member) -> Unit,
    onTradeSide: (TradeSide) -> Unit,
    onTradeParty: (PartyFilter) -> Unit,
    onTradeQuery: (String) -> Unit,
    onToggleAlerts: () -> Unit,
    onSeeTrades: () -> Unit,
    onSaveBill: (RollCall) -> Unit,
    onExportCsv: () -> Unit,
    onExportPdf: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        com.rollcalltrack.app.ui.components.FilterPills(state.pill, onPill)
        ExportActions(state.isPro, onExportCsv, onExportPdf)
        Text(
            if (state.pill == VotesPill.Trades) {
                "Exports the filings below, including the filters that are on."
            } else {
                "Exports the list below."
            },
            color = Civic.Faint,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (state.pill) {
                VotesPill.Trades -> TradesList(state, onOpen, onSaveMember, onTradeSide, onTradeParty, onTradeQuery, onToggleAlerts)
                VotesPill.Bills -> BillList(state, onOpen, onSaveBill)
                else -> RollList(state, onOpen, onSaveVote, onSeeTrades)
            }
        }
    }
}

@Composable
private fun RollList(
    state: UiState,
    onOpen: (String, String) -> Unit,
    onSave: (RollCall) -> Unit,
    onSeeTrades: () -> Unit,
) {
    val votes = if (state.pill == VotesPill.House) state.house else state.senate
    LazyColumn(Modifier.fillMaxSize()) {
        item { SectionLabel("Latest roll calls") }
        if (votes.isEmpty()) {
            item { Quiet(if (state.loading) "Loading the record…" else state.errors.firstOrNull() ?: "No roll calls yet.") }
        }
        items(votes, key = { it.url }) { roll ->
            VoteCard(roll, state.saved(roll.url), { onOpen(roll.url, roll.title) }) { onSave(roll) }
        }
        state.trades.firstOrNull()?.let { trade ->
            item {
                SectionLabel("Newest STOCK Act filing")
                TradeCard(trade) { onOpen(trade.memberUrl, trade.member) }
                Text(
                    "All disclosures",
                    color = Civic.Navy,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                        .clickable(role = Role.Button, onClick = onSeeTrades),
                )
            }
        }
        item { SourceNote(state) }
    }
}

@Composable
private fun BillList(state: UiState, onOpen: (String, String) -> Unit, onSaveBill: (RollCall) -> Unit) {
    val bills = billRows(state)
    LazyColumn(Modifier.fillMaxSize()) {
        item { SectionLabel("Recent bills and measures") }
        if (bills.isEmpty()) item { Quiet(if (state.loading) "Loading the record…" else "No bills in the latest roll calls.") }
        items(bills, key = { it.url + it.issue }) { roll ->
            val saved = state.billSaved(billKey(roll))
            Column(
                Modifier
                    .padding(bottom = 10.dp)
                    .civicCard()
                    .clickable { onOpen(roll.url, roll.title) }
                    .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(roll.issue, color = Civic.Navy, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    OutcomePill(com.rollcalltrack.app.data.pillLabel(roll.outcome, roll.result), roll.outcome)
                }
                Spacer(Modifier.height(6.dp))
                Text(roll.title, style = SerifTitle, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Text(
                    "${roll.chamber.label()} roll call #${roll.number} · ${roll.shortDate}",
                    color = Civic.Muted,
                    fontSize = 12.5.sp,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (saved) "Saved" else "Save bill",
                        color = Civic.Navy,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clickable(role = Role.Button) { onSaveBill(roll) }
                            .padding(vertical = 4.dp),
                    )
                    if (!state.isPro) {
                        Spacer(Modifier.size(8.dp))
                        ProMark()
                    }
                }
            }
        }
        item { SourceNote(state) }
    }
}

@Composable
private fun TradesList(
    state: UiState,
    onOpen: (String, String) -> Unit,
    onSaveMember: (Member) -> Unit,
    onTradeSide: (TradeSide) -> Unit,
    onTradeParty: (PartyFilter) -> Unit,
    onTradeQuery: (String) -> Unit,
    onToggleAlerts: () -> Unit,
) {
    val shown = if (state.isPro) {
        filterTrades(state.trades, state.tradeSide, state.tradeParty, state.tradeQuery)
    } else {
        state.trades
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            SectionLabel("STOCK Act filings")
            AlertRow(state.isPro, state.isPro && state.alertsEnabled, state.unseen.size, onToggleAlerts)
            if (state.isPro) {
                FilterRow(state.tradeSide, state.tradeParty, state.tradeQuery, onTradeSide, onTradeParty, onTradeQuery)
            } else {
                LockedFilters { onTradeSide(TradeSide.ALL) }
            }
            if (state.unseen.isNotEmpty() && state.isPro) {
                Text(
                    "${state.unseen.size} new filing${if (state.unseen.size == 1) "" else "s"} since you last looked",
                    color = Civic.Navy,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
        }
        if (shown.isEmpty()) item { Quiet(if (state.loading) "Loading filings…" else "No filings match.") }
        items(shown, key = { it.identity() }) { trade ->
            TradeCard(trade) { onOpen(trade.memberUrl, trade.member) }
        }
        item {
            Text(
                "Amounts are the ranges on each filing, not exact values.",
                color = Civic.Faint,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            SourceNote(state)
        }
    }
}

@Composable
fun MembersScreen(
    state: UiState,
    onOpen: (String, String) -> Unit,
    onSave: (Member) -> Unit,
    onExportCsv: () -> Unit,
    onExportPdf: () -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            SectionLabel("Members of Congress")
            ExportActions(state.isPro, onExportCsv, onExportPdf)
        }
        if (state.members.isEmpty()) {
            item { Quiet(if (state.loading) "Loading the directory…" else "The directory is temporarily unavailable.") }
        }
        items(state.members, key = { it.path }) { member ->
            Row(
                Modifier
                    .padding(bottom = 8.dp)
                    .civicCard()
                    .clickable { onOpen(member.url, member.name) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(member.name, color = Civic.Navy, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text(member.detail, color = Civic.Muted, fontSize = 13.sp)
                }
                Box(
                    Modifier
                        .size(36.dp)
                        .clickable(role = Role.Button) { onSave(member) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_bookmark),
                        if (state.saved(member.url)) "Remove from watchlist" else "Save",
                        tint = if (state.saved(member.url)) Civic.Navy else Civic.Faint,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        item { SourceNote(state) }
    }
}

@Composable
fun FoiaScreen(onOpen: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        SectionLabel("FOIA")
        Column(Modifier.civicCard().padding(16.dp)) {
            Text("Public records requests", style = SerifTitle)
            Spacer(Modifier.height(8.dp))
            Text(
                "Roll Call Track includes a free letter helper for FOIA and state public-records requests. The full helper opens inside the app. Advertising slots on the site are hidden in this view.",
                color = Civic.Muted,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Civic.Navy, RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClick = onOpen)
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Open the FOIA letter helper", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun MoreScreen(
    state: UiState,
    onUpgrade: () -> Unit,
    onRestore: () -> Unit,
    onProEmail: (String) -> Unit,
    onWatchlist: () -> Unit,
    onAbout: () -> Unit,
    onPrivacy: () -> Unit,
    onTerms: () -> Unit,
    onMethodology: () -> Unit,
    onCopyId: () -> Unit,
    onToggleAlerts: () -> Unit,
    onTestNotification: () -> Unit,
    onExport: () -> Unit,
    emailUpdates: @Composable () -> Unit,
) {
    val owner = BuildConfig.PRO_PREUNLOCKED
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            SectionLabel("Pro")
            Column(Modifier.padding(bottom = 10.dp).civicCard().padding(16.dp)) {
                Text(
                    when {
                        owner -> "Pro Active (Owner Edition)"
                        state.isPro -> "Pro is active"
                        else -> "Go Ad-Free"
                    },
                    style = SerifTitle,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        owner -> "Watchlist, background alerts, saved bills, and export are unlocked. This edition does not use checkout."
                        state.isPro -> "Watchlist, background alerts, saved bills, export, advanced filters, and priority refresh are on."
                        else -> "\$1.99 a month or \$19.99 a year. The public record stays free."
                    },
                    color = Civic.Muted,
                    fontSize = 14.sp,
                )
                if (!state.isPro && !owner) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "See plans",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .background(Civic.Navy, RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClick = onUpgrade)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
                if (!owner) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Restore with this device, or the email on your Stripe receipt.",
                        color = Civic.Muted,
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    ReceiptEmailField(state.proEmail, onProEmail)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Restore purchase",
                        color = Civic.Navy,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(role = Role.Button, onClick = onRestore).padding(vertical = 6.dp),
                    )
                }
            }
        }
        item {
            SectionLabel("Alerts")
            Column(Modifier.padding(bottom = 10.dp).civicCard().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Background notifications", color = Civic.Navy, fontWeight = FontWeight.SemiBold)
                            if (!state.isPro) {
                                Spacer(Modifier.size(8.dp))
                                ProMark()
                            }
                        }
                        Text(
                            "Watchlist votes, STOCK Act filings, and saved bills",
                            color = Civic.Muted,
                            fontSize = 12.5.sp,
                        )
                    }
                    Switch(
                        checked = state.isPro && state.alertsEnabled,
                        onCheckedChange = { onToggleAlerts() },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = Civic.Navy,
                            checkedThumbColor = Color.White,
                        ),
                    )
                }
                Text(
                    "Send test notification",
                    color = Civic.Navy,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .clickable(role = Role.Button, onClick = onTestNotification)
                        .padding(vertical = 8.dp),
                )
            }
        }
        item {
            SectionLabel("Email updates")
            emailUpdates()
        }
        item {
            MoreRow("Watchlist", "Personal lawmaker watchlist", !state.isPro) { onWatchlist() }
            MoreRow("Saved bills", "Status and new votes", !state.isPro) { onWatchlist() }
            MoreRow("Export CSV & PDF", "Trades, votes, members, and your watchlist", !state.isPro) { onExport() }
            MoreRow("About", "RollCallTrack") { onAbout() }
            MoreRow("Privacy", "rollcalltrack.com/privacy") { onPrivacy() }
            MoreRow("Terms", "rollcalltrack.com/terms") { onTerms() }
            MoreRow("Methodology", "How the record is kept") { onMethodology() }
        }
        item {
            SectionLabel("This device")
            Column(
                Modifier
                    .padding(bottom = 16.dp)
                    .civicCard()
                    .clickable(onClick = onCopyId)
                    .padding(16.dp),
            ) {
                Text("Anonymous device ID", color = Civic.Muted, fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
                Text(state.userId.ifBlank { "Preparing…" }, color = Civic.Navy, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Used only to match a subscription. Tap to copy. Version ${com.rollcalltrack.app.BuildConfig.VERSION_NAME}.",
                    color = Civic.Faint,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
fun SearchScreen(state: UiState, onOpen: (String, String) -> Unit, onWebSearch: () -> Unit) {
    val hits = searchRecord(state.searchQuery, state.senate, state.house, state.members, state.trades)
    LazyColumn(Modifier.fillMaxSize()) {
        if (state.searchQuery.trim().length < 2) {
            item { Quiet("Search votes, members, and filings.") }
        } else if (hits.isEmpty()) {
            item { Quiet("Nothing on this device matches. The site search is below.") }
        }
        items(hits) { hit ->
            when (hit) {
                is SearchHit.Vote -> VoteCard(hit.roll, state.saved(hit.roll.url), { onOpen(hit.roll.url, hit.roll.title) }) {}
                is SearchHit.Person -> Text(
                    "${hit.member.name}  ${hit.member.detail}",
                    color = Civic.Navy,
                    modifier = Modifier
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .fillMaxWidth()
                        .clickable { onOpen(hit.member.url, hit.member.name) },
                )
                is SearchHit.Filing -> Text(
                    "${hit.trade.member} · ${hit.trade.asset}",
                    color = Civic.Navy,
                    modifier = Modifier
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .fillMaxWidth()
                        .clickable { onOpen(hit.trade.memberUrl, hit.trade.member) },
                )
            }
        }
        if (state.searchQuery.isNotBlank()) {
            item {
                Text(
                    "Search rollcalltrack.com",
                    color = Civic.Navy,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(20.dp).clickable(role = Role.Button, onClick = onWebSearch),
                )
            }
        }
    }
}

@Composable
fun WatchScreen(
    isPro: Boolean,
    items: List<WatchItem>,
    bills: List<SavedBill>,
    onOpen: (String, String) -> Unit,
    onRemove: (WatchItem) -> Unit,
    onRemoveBill: (SavedBill) -> Unit,
    onUpgrade: () -> Unit,
    onExportCsv: () -> Unit,
    onExportPdf: () -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            SectionLabel("Watchlist")
            ExportActions(isPro, onExportCsv, onExportPdf)
        }
        if (!isPro) {
            item {
                ProLockCard(
                    title = "Personal lawmaker watchlist",
                    body = "Save members and votes, then get background alerts when they trade or a new roll call mentions them.",
                    onClick = onUpgrade,
                )
            }
        } else if (items.isEmpty()) {
            item { Quiet("Nothing saved yet. Bookmark a vote or member.") }
        }
        if (isPro) {
            items(items, key = { it.key }) { item ->
                Row(
                    Modifier
                        .padding(bottom = 8.dp)
                        .civicCard()
                        .clickable { onOpen(item.url, item.title) }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(item.title, color = Civic.Navy, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(item.subtitle, color = Civic.Muted, fontSize = 12.5.sp, maxLines = 1)
                    }
                    Text(
                        "Remove",
                        color = Civic.Crimson,
                        fontSize = 13.sp,
                        modifier = Modifier.clickable(role = Role.Button) { onRemove(item) }.padding(8.dp),
                    )
                }
            }
        }
        item { SectionLabel("Saved bills") }
        if (!isPro) {
            item {
                ProLockCard(
                    title = "Saved bill tracking",
                    body = "Bookmark a bill and get a notification when a new vote or status is recorded.",
                    onClick = onUpgrade,
                )
            }
        } else if (bills.isEmpty()) {
            item { Quiet("No saved bills yet. Use Save bill on a bill in the feed.") }
        }
        if (isPro) {
            items(bills, key = { it.key }) { bill ->
                Row(
                    Modifier
                        .padding(bottom = 8.dp)
                        .civicCard()
                        .clickable { onOpen(bill.url, bill.title) }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(bill.number, color = Civic.Navy, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(bill.title, color = Civic.Navy, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${bill.chamber} · ${bill.status}",
                            color = Civic.Muted,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                        )
                        Text(bill.voteLabel, color = Civic.Faint, fontSize = 12.5.sp, maxLines = 1)
                    }
                    Text(
                        "Remove",
                        color = Civic.Crimson,
                        fontSize = 13.sp,
                        modifier = Modifier.clickable(role = Role.Button) { onRemoveBill(bill) }.padding(8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier) {
    Column(
        modifier
            .background(Color.White, RoundedCornerShape(16.dp))
            .border(1.dp, Civic.Line, RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) {
        Text(label.uppercase(), color = Civic.Faint, fontSize = 11.sp, letterSpacing = 1.sp)
        Text(value, color = Civic.Navy, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Quiet(text: String) {
    Text(text, color = Civic.Muted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
}

@Composable
private fun SourceNote(state: UiState) {
    val cache = if (state.fromCache) " Showing the saved record." else ""
    Text(
        "Source: rollcalltrack.com. House Clerk and Senate records.$cache",
        color = Civic.Faint,
        fontSize = 12.sp,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
    )
}

@Composable
private fun MoreRow(title: String, subtitle: String, badge: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier
            .padding(bottom = 8.dp)
            .civicCard()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Civic.Navy, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (badge) ProMark()
        }
        Text(subtitle, color = Civic.Muted, fontSize = 13.sp)
    }
}

@Composable
private fun AlertRow(isPro: Boolean, enabled: Boolean, unseen: Int, onToggle: () -> Unit) {
    Row(
        Modifier
            .padding(bottom = 8.dp)
            .civicCard()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Trade alerts", color = Civic.Navy, fontWeight = FontWeight.SemiBold)
                if (!isPro) {
                    Spacer(Modifier.size(8.dp))
                    ProMark()
                }
            }
            Text(
                if (unseen > 0) "$unseen new" else "Background alerts for watched members",
                color = Civic.Muted,
                fontSize = 12.5.sp,
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(
                checkedTrackColor = Civic.Navy,
                checkedThumbColor = Color.White,
            ),
        )
    }
}

@Composable
private fun LockedFilters(onClick: () -> Unit) {
    Row(
        Modifier
            .padding(bottom = 8.dp)
            .civicCard()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_lock), null, tint = Civic.Navy, modifier = Modifier.size(18.dp))
        Text("  Advanced filters", color = Civic.Navy, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun FilterRow(
    side: TradeSide,
    party: PartyFilter,
    query: String,
    onSide: (TradeSide) -> Unit,
    onParty: (PartyFilter) -> Unit,
    onQuery: (String) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TradeSide.entries.forEach { option ->
                MiniChip(option.name.lowercase().replaceFirstChar { it.uppercase() }, option == side) { onSide(option) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PartyFilter.entries.forEach { option ->
                val label = if (option == PartyFilter.ALL) "All parties" else option.name
                MiniChip(label, option == party) { onParty(option) }
            }
        }
        Spacer(Modifier.height(8.dp))
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            textStyle = TextStyle(color = Civic.Navy, fontSize = 14.sp),
            cursorBrush = SolidColor(Civic.Navy),
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White, RoundedCornerShape(12.dp))
                .border(1.dp, Civic.Line, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            decorationBox = { inner ->
                Box {
                    if (query.isEmpty()) Text("Filter by name or asset", color = Civic.Faint, fontSize = 14.sp)
                    inner()
                }
            },
        )
    }
}

@Composable
private fun MiniChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) Color.White else Civic.Navy,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .background(if (selected) Civic.Navy else Color.White, RoundedCornerShape(50))
            .border(1.dp, if (selected) Civic.Navy else Civic.Line, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

fun site(path: String): String = BillingConfig.siteOrigin.trimEnd('/') + path

@Composable
private fun TrackingStrip(isPro: Boolean, onTracking: () -> Unit, onAlerts: () -> Unit, onExport: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TrackCard("Watchlist", "Members & bills", !isPro, Modifier.weight(1f), onTracking)
        TrackCard("Alerts", "Background", !isPro, Modifier.weight(1f), onAlerts)
        TrackCard("Export", "CSV & PDF", !isPro, Modifier.weight(1f), onExport)
    }
}

@Composable
private fun TrackCard(title: String, subtitle: String, badge: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .background(Color.White, RoundedCornerShape(14.dp))
            .border(1.dp, Civic.Line, RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
    ) {
        Text(
            title,
            color = Civic.Navy,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(subtitle, color = Civic.Muted, fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f))
            if (badge) ProMark()
        }
    }
}

@Composable
private fun ExportActions(isPro: Boolean, onCsv: () -> Unit, onPdf: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExportChip("Export CSV", !isPro, Modifier.weight(1f), onCsv)
        ExportChip("Export PDF", !isPro, Modifier.weight(1f), onPdf)
    }
}

@Composable
private fun ExportChip(label: String, badge: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .background(Color.White, RoundedCornerShape(12.dp))
            .border(1.dp, Civic.Line, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(label, color = Civic.Navy, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        if (badge) {
            Spacer(Modifier.size(6.dp))
            ProMark()
        }
    }
}

@Composable
private fun ProLockCard(title: String, body: String, onClick: () -> Unit) {
    Column(
        Modifier
            .padding(bottom = 8.dp)
            .civicCard()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_lock), null, tint = Civic.Navy, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(title, color = Civic.Navy, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            ProMark()
        }
        Spacer(Modifier.height(6.dp))
        Text(body, color = Civic.Muted, fontSize = 13.sp)
    }
}
