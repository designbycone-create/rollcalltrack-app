package com.rollcalltrack.app.data

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class Chamber { SENATE, HOUSE }

enum class Outcome {
    PASSED,
    REJECTED,
    CONFIRMED,
    AGREED,
    FAILED,
    OTHER,
}

fun outcomeOf(result: String): Outcome {
    val r = result.lowercase(Locale.US)
    return when {
        "confirm" in r -> Outcome.CONFIRMED
        "fail" in r -> Outcome.FAILED
        "reject" in r || "not agreed" in r -> Outcome.REJECTED
        "agree" in r -> Outcome.AGREED
        "pass" in r -> Outcome.PASSED
        else -> Outcome.OTHER
    }
}

fun pillLabel(outcome: Outcome, raw: String): String = when (outcome) {
    Outcome.OTHER -> raw.uppercase(Locale.US).take(16).ifBlank { "VOTE" }
    else -> outcome.name
}

data class RollCall(
    val chamber: Chamber,
    val number: Int,
    val issue: String,
    val result: String,
    val outcome: Outcome,
    val yea: Int,
    val nay: Int,
    val date: LocalDate,
    val title: String,
    val question: String,
    val path: String,
) {
    val url: String get() = "https://rollcalltrack.com$path"
    val shortDate: String get() = SHORT_DATE.format(date)
    val meta: String get() = "Roll call #$number · $shortDate"
}

data class Trade(
    val member: String,
    val party: String,
    val state: String,
    val memberPath: String,
    val type: String,
    val asset: String,
    val amount: String,
    val tradeDate: String,
    val filedDate: String,
) {
    val memberUrl: String get() = "https://rollcalltrack.com$memberPath"
    fun side(): String = when {
        type.equals("purchase", true) || type.contains("buy", true) -> "BUY"
        type.contains("sale", true) || type.contains("sell", true) -> "SELL"
        else -> "OTHER"
    }

    fun verb(): String = when (side()) {
        "BUY" -> "bought"
        "SELL" -> "sold"
        else -> "reported"
    }

    fun identity(): String = listOf(member, party, state, type, asset, amount, tradeDate).joinToString("|")
    fun amountLabel(): String = amount.replace(" - ", " – ")
    fun filedLabel(): String = prettySlashDate(filedDate)
}

data class Member(
    val name: String,
    val party: String,
    val state: String,
    val path: String,
) {
    val url: String get() = "https://rollcalltrack.com$path"
    val detail: String get() = "$party · $state"
}

enum class TradeSide { ALL, BUY, SELL, OTHER }

enum class PartyFilter { ALL, D, R, I }

fun filterTrades(
    trades: List<Trade>,
    side: TradeSide,
    party: PartyFilter,
    query: String,
): List<Trade> {
    val q = query.trim().lowercase(Locale.US)
    return trades.filter { trade ->
        val sideOk = side == TradeSide.ALL || trade.side() == side.name
        val partyOk = party == PartyFilter.ALL || trade.party.equals(party.name, true)
        val textOk = q.isEmpty() ||
            trade.member.lowercase(Locale.US).contains(q) ||
            trade.asset.lowercase(Locale.US).contains(q) ||
            trade.state.lowercase(Locale.US).contains(q)
        sideOk && partyOk && textOk
    }
}

fun unseenTrades(baseline: Set<String>, trades: List<Trade>): List<Trade> {
    if (baseline.isEmpty()) return emptyList()
    return trades.filter { it.identity() !in baseline }
}

data class WatchItem(
    val kind: String,
    val key: String,
    val title: String,
    val subtitle: String,
    val url: String,
)

fun toggleWatch(items: List<WatchItem>, item: WatchItem): List<WatchItem> {
    return if (items.any { it.key == item.key }) {
        items.filterNot { it.key == item.key }
    } else {
        listOf(item) + items
    }
}

fun encodeWatch(items: List<WatchItem>): String = items.joinToString("\n") { item ->
    listOf(item.kind, item.key, item.url, sanitize(item.title), sanitize(item.subtitle))
        .joinToString("\t")
}

fun decodeWatch(raw: String): List<WatchItem> {
    if (raw.isBlank()) return emptyList()
    return raw.lineSequence().mapNotNull { line ->
        if (line.isBlank()) return@mapNotNull null
        val parts = line.split('\t')
        if (parts.size < 5 || parts[2].isBlank()) null
        else WatchItem(parts[0], parts[1], parts[3], parts[4], parts[2])
    }.toList()
}

fun yeaFraction(yea: Int, nay: Int): Float {
    val total = yea + nay
    if (total <= 0) return 0.5f
    return yea.toFloat() / total.toFloat()
}

data class SessionLine(
    val inSession: Boolean,
    val label: String,
    val lastVote: String,
)

fun sessionLine(votes: List<RollCall>, chamberLabel: String, today: LocalDate): SessionLine {
    val latest = votes.maxByOrNull { it.date }
    val inSession = latest?.date == today
    val label = if (inSession) "$chamberLabel in session" else "$chamberLabel not in session"
    val last = latest?.let { "Last vote #${it.number} · ${it.shortDate}" } ?: "No recent votes"
    return SessionLine(inSession, label, last)
}

sealed interface SearchHit {
    data class Vote(val roll: RollCall) : SearchHit
    data class Person(val member: Member) : SearchHit
    data class Filing(val trade: Trade) : SearchHit
}

fun searchRecord(
    query: String,
    senate: List<RollCall>,
    house: List<RollCall>,
    members: List<Member>,
    trades: List<Trade>,
): List<SearchHit> {
    val q = query.trim().lowercase(Locale.US)
    if (q.length < 2) return emptyList()
    val hits = mutableListOf<SearchHit>()
    (senate + house).filter { roll ->
        roll.title.lowercase(Locale.US).contains(q) ||
            roll.issue.lowercase(Locale.US).contains(q) ||
            roll.number.toString() == q ||
            roll.result.lowercase(Locale.US).contains(q)
    }.take(12).forEach { hits += SearchHit.Vote(it) }
    members.filter { member ->
        member.name.lowercase(Locale.US).contains(q) ||
            member.state.lowercase(Locale.US).contains(q)
    }.take(12).forEach { hits += SearchHit.Person(it) }
    trades.filter { trade ->
        trade.member.lowercase(Locale.US).contains(q) ||
            trade.asset.lowercase(Locale.US).contains(q)
    }.take(8).forEach { hits += SearchHit.Filing(it) }
    return hits
}

private val SHORT_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
private val SLASH_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d/yyyy", Locale.US)

fun prettySlashDate(raw: String): String = try {
    SHORT_DATE.format(LocalDate.parse(raw.trim(), SLASH_DATE))
} catch (_: Exception) {
    raw
}

private fun sanitize(value: String): String =
    value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').take(300)
