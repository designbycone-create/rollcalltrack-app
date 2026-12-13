package com.rollcalltrack.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rollcalltrack.app.R
import com.rollcalltrack.app.data.Outcome
import com.rollcalltrack.app.data.RollCall
import com.rollcalltrack.app.data.SessionLine
import com.rollcalltrack.app.data.Trade
import com.rollcalltrack.app.data.pillLabel
import com.rollcalltrack.app.ui.MainTab
import com.rollcalltrack.app.ui.VotesPill
import com.rollcalltrack.app.ui.theme.Civic
import com.rollcalltrack.app.ui.theme.HeaderTitle
import com.rollcalltrack.app.ui.theme.SerifTitle

@Composable
fun CivicHeader(
    session: SessionLine,
    isPro: Boolean,
    searchOpen: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onTracking: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Civic.Navy)
            .padding(horizontal = 8.dp)
            .padding(top = 4.dp, bottom = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            if (searchOpen) {
                IconButtonBox(onCloseSearch, "Close search") {
                    Icon(painterResource(R.drawable.ic_close), null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
                androidx.compose.foundation.text.BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 16.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    decorationBox = { inner ->
                        Box {
                            if (query.isEmpty()) {
                                Text("Search the record", color = Color.White.copy(alpha = 0.55f), fontSize = 16.sp)
                            }
                            inner()
                        }
                    },
                )
            } else {
                Spacer(Modifier.width(8.dp))
                Icon(
                    painterResource(R.drawable.ic_capitol),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(26.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text("Roll Call Track", style = HeaderTitle, modifier = Modifier.weight(1f))
                if (isPro) {
                    Text(
                        "PRO",
                        color = Civic.Gold,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier
                            .border(1.dp, Civic.Gold, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                IconButtonBox(onTracking, "Watchlist and saved bills") {
                    Icon(painterResource(R.drawable.ic_bookmark), null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                IconButtonBox(onSearch, "Search") {
                    Icon(painterResource(R.drawable.ic_search), null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
        Box(
            Modifier
                .padding(horizontal = 8.dp)
                .fillMaxWidth()
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.10f)),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (session.inSession) Civic.Live else Civic.Idle),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                session.label,
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 12.5.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                session.lastVote,
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 12.5.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun IconButtonBox(onClick: () -> Unit, description: String, icon: @Composable () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .semantics { contentDescription = description }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        icon()
    }
}

@Composable
fun FilterPills(selected: VotesPill, onSelect: (VotesPill) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VotesPill.entries.forEach { pill ->
            val on = pill == selected
            Text(
                pill.label,
                color = if (on) Color.White else Civic.Navy,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) Civic.Navy else Color.White)
                    .border(1.dp, if (on) Civic.Navy else Civic.Line, RoundedCornerShape(50))
                    .clickable(role = Role.Button) { onSelect(pill) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
fun ProMark() {
    Text(
        "PRO",
        color = Civic.Gold,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.6.sp,
        modifier = Modifier
            .background(Civic.Navy, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp),
    )
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        color = Civic.Faint,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 1.15.sp,
        modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 8.dp, end = 20.dp),
    )
}

fun Modifier.civicCard(): Modifier = this
    .fillMaxWidth()
    .padding(horizontal = 16.dp)
    .background(Color.White, RoundedCornerShape(16.dp))
    .border(1.dp, Civic.Line, RoundedCornerShape(16.dp))

@Composable
fun VoteCard(roll: RollCall, saved: Boolean, onOpen: () -> Unit, onSave: () -> Unit) {
    Column(
        Modifier
            .padding(bottom = 10.dp)
            .civicCard()
            .clickable(onClick = onOpen)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                roll.meta,
                color = Civic.Muted,
                fontSize = 12.5.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                Modifier
                    .size(32.dp)
                    .clickable(role = Role.Button, onClick = onSave),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_bookmark),
                    contentDescription = if (saved) "Remove from watchlist" else "Save",
                    tint = if (saved) Civic.Navy else Civic.Faint,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(4.dp))
            OutcomePill(pillLabel(roll.outcome, roll.result), roll.outcome)
        }
        Spacer(Modifier.height(8.dp))
        Text(roll.title, style = SerifTitle, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(12.dp))
        YeaNayBar(roll.yea, roll.nay)
    }
}

@Composable
fun OutcomePill(label: String, outcome: Outcome) {
    val (bg, fg) = when (outcome) {
        Outcome.REJECTED, Outcome.FAILED -> Civic.RejectedBg to Civic.Crimson
        Outcome.CONFIRMED -> Civic.ConfirmedBg to Civic.ConfirmedFg
        Outcome.AGREED -> Civic.AgreedBg to Civic.AgreedFg
        Outcome.PASSED, Outcome.OTHER -> Civic.PassedBg to Civic.Navy
    }
    Text(
        label,
        color = fg,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.6.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
fun YeaNayBar(yea: Int, nay: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(yea.toString(), color = Civic.Navy, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier
                .weight(1f)
                .height(8.dp)
                .clip(RoundedCornerShape(99.dp)),
        ) {
            val yeaWeight = yea.coerceAtLeast(0).toFloat()
            val nayWeight = nay.coerceAtLeast(0).toFloat()
            if (yeaWeight + nayWeight == 0f) {
                Box(Modifier.weight(1f).fillMaxHeight().background(Civic.Line))
            } else {
                if (yeaWeight > 0f) Box(Modifier.weight(yeaWeight).fillMaxHeight().background(Civic.Navy))
                if (nayWeight > 0f) Box(Modifier.weight(nayWeight).fillMaxHeight().background(Civic.Crimson))
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(nay.toString(), color = Civic.Crimson, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
fun TradeCard(trade: Trade, onOpen: () -> Unit) {
    Column(
        Modifier
            .padding(bottom = 10.dp)
            .civicCard()
            .clickable(onClick = onOpen)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                "${trade.member} (${trade.party}-${trade.state}) ${trade.verb()} ${trade.asset}",
                style = SerifTitle,
                modifier = Modifier.weight(1f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(8.dp))
            SidePill(trade.side())
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "${trade.amountLabel()} · filed ${trade.filedLabel()}",
            color = Civic.Muted,
            fontSize = 13.sp,
        )
    }
}

@Composable
fun SidePill(side: String) {
    val (bg, fg) = when (side) {
        "BUY" -> Civic.Navy to Color.White
        "SELL" -> Civic.RejectedBg to Civic.Crimson
        else -> Civic.PayPill to Civic.Navy
    }
    Text(
        side,
        color = fg,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.5.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
fun CivicBottomBar(selected: MainTab, onSelect: (MainTab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color.White)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Civic.Line))
        Row(
            Modifier
                .fillMaxWidth()
                .height(64.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        MainTab.entries.forEach { tab ->
            val on = tab == selected
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(role = Role.Tab) { onSelect(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier
                        .size(width = 36.dp, height = 28.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (on) Civic.NavySoft else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(iconFor(tab)),
                        contentDescription = tab.label,
                        tint = if (on) Civic.Navy else Civic.Faint,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    tab.label,
                    color = if (on) Civic.Navy else Civic.Faint,
                    fontSize = 11.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                )
            }
        }
        }
    }
}

private fun iconFor(tab: MainTab): Int = when (tab) {
    MainTab.Home -> R.drawable.ic_home
    MainTab.Votes -> R.drawable.ic_votes
    MainTab.Members -> R.drawable.ic_members
    MainTab.Foia -> R.drawable.ic_foia
    MainTab.More -> R.drawable.ic_more
}
