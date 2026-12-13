package com.rollcalltrack.app.data

data class AlertHit(
    val id: String,
    val title: String,
    val text: String,
    val url: String,
    val openTitle: String,
)

data class AlertPlan(
    val hits: List<AlertHit>,
    val nextTradeKeys: Set<String>,
    val nextVoteKeys: Set<String>,
    val updatedBills: List<SavedBill>,
)

fun watchedMemberNames(items: List<WatchItem>): List<String> =
    items.filter { it.kind == "member" }.map { it.title }.filter { it.isNotBlank() }

/**
 * Background alert plan.
 *
 * An empty trade or vote baseline is the first look: record what is already
 * on the feed and do not notify for that backlog. Saved-bill status changes
 * still notify, because the saved record already has a fingerprint.
 * Later runs notify for new STOCK Act filings and roll calls that match a
 * watched member, and for a new vote on a saved bill.
 */
fun planBackgroundAlerts(
    watchMembers: List<String>,
    savedBills: List<SavedBill>,
    votes: List<RollCall>,
    trades: List<Trade>,
    seenTrades: Set<String>,
    seenVotes: Set<String>,
): AlertPlan {
    val members = watchMembers.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    val nextTrades = if (trades.isEmpty()) seenTrades else trades.map { it.identity() }.toSet()
    val nextVotes = if (votes.isEmpty()) seenVotes else votes.map { it.url }.toSet()
    val seedTrades = seenTrades.isEmpty() && trades.isNotEmpty()
    val seedVotes = seenVotes.isEmpty() && votes.isNotEmpty()
    val hits = mutableListOf<AlertHit>()

    if (!seedTrades && trades.isNotEmpty() && members.isNotEmpty()) {
        trades.filter { trade ->
            trade.identity() !in seenTrades && members.any { name -> namesMatch(name, trade.member) }
        }.forEach { trade ->
            hits += AlertHit(
                id = "trade:" + trade.identity(),
                title = "STOCK Act filing",
                text = "${trade.member} ${trade.verb()} ${trade.asset} (${trade.amountLabel()})",
                url = trade.memberUrl,
                openTitle = trade.member,
            )
        }
    }

    val updated = savedBills.map { bill ->
        val latest = if (votes.isEmpty()) null else latestVoteFor(bill, votes)
        if (latest == null || billFingerprint(latest) == billFingerprint(bill)) {
            bill
        } else {
            bill.copy(
                number = latest.issue.ifBlank { bill.number },
                title = latest.title.ifBlank { bill.title },
                chamber = if (latest.chamber == Chamber.SENATE) "Senate" else "House",
                status = latest.result.ifBlank { bill.status },
                voteLabel = "Roll call #${latest.number} · ${latest.shortDate}",
                url = latest.url,
                voteNumber = latest.number,
                date = latest.date.toString(),
            )
        }
    }
    savedBills.zip(updated).forEach { (before, after) ->
        if (billFingerprint(before) != billFingerprint(after)) {
            hits += AlertHit(
                id = "bill:" + before.key + ":" + billFingerprint(after),
                title = "Saved bill update",
                text = "${after.number}: ${after.status}. ${after.voteLabel}",
                url = after.url,
                openTitle = after.title,
            )
        }
    }

    if (!seedVotes && votes.isNotEmpty() && members.isNotEmpty()) {
        val already = hits.map { it.url }.toSet()
        votes.filter { vote ->
            vote.url !in seenVotes &&
                vote.url !in already &&
                members.any { name -> voteMentionsMember(vote, name) }
        }.forEach { vote ->
            val chamber = if (vote.chamber == Chamber.SENATE) "Senate" else "House"
            hits += AlertHit(
                id = "vote:" + vote.url,
                title = "Roll call vote",
                text = "$chamber #${vote.number}: ${vote.title}",
                url = vote.url,
                openTitle = vote.title,
            )
        }
    }

    return AlertPlan(
        hits = capAlerts(hits.distinctBy { it.id }),
        nextTradeKeys = nextTrades,
        nextVoteKeys = nextVotes,
        updatedBills = updated,
    )
}

fun namesMatch(memberName: String, candidate: String): Boolean {
    val left = normalizeName(memberName)
    val right = normalizeName(candidate)
    if (left.isEmpty() || right.isEmpty()) return false
    return left == right || left in right || right in left
}

fun voteMentionsMember(roll: RollCall, memberName: String): Boolean {
    val title = roll.title.lowercase(java.util.Locale.US)
    val issue = roll.issue.lowercase(java.util.Locale.US)
    val name = normalizeName(memberName)
    if (name.length >= 5 && (name in title || name in issue)) return true
    val last = name.substringAfterLast(' ')
    if (last.length < 5 || last == name) return false
    val pattern = Regex("\\b${Regex.escape(last)}\\b")
    return pattern.containsMatchIn(title) || pattern.containsMatchIn(issue)
}

private fun capAlerts(hits: List<AlertHit>): List<AlertHit> {
    if (hits.size <= 6) return hits
    val extra = hits.size - 5
    return hits.take(5) + AlertHit(
        id = "summary",
        title = "Roll Call Track",
        text = "$extra more watchlist updates are waiting.",
        url = "https://rollcalltrack.com/",
        openTitle = "Roll Call Track",
    )
}

private fun normalizeName(value: String): String =
    value.trim().lowercase(java.util.Locale.US).replace(Regex("\\s+"), " ")
