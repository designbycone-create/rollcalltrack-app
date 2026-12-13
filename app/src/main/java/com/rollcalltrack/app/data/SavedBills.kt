package com.rollcalltrack.app.data

data class SavedBill(
    val key: String,
    val number: String,
    val title: String,
    val chamber: String,
    val status: String,
    val voteLabel: String,
    val url: String,
    val voteNumber: Int,
    val date: String,
)

fun billKey(roll: RollCall): String =
    roll.chamber.name + ":" + roll.issue.trim().lowercase(java.util.Locale.US)

fun billFingerprint(voteNumber: Int, status: String, date: String): String =
    "$voteNumber|$status|$date"

fun billFingerprint(roll: RollCall): String =
    billFingerprint(roll.number, roll.result, roll.date.toString())

fun billFingerprint(bill: SavedBill): String =
    billFingerprint(bill.voteNumber, bill.status, bill.date)

fun isBillUrl(url: String): Boolean =
    url.startsWith("https://rollcalltrack.com/") && "/bills/" in url

fun savedBillFrom(roll: RollCall): SavedBill = SavedBill(
    key = billKey(roll),
    number = roll.issue.ifBlank { "Bill" },
    title = roll.title.ifBlank { roll.issue },
    chamber = chamberName(roll.chamber),
    status = roll.result.ifBlank { "Recorded" },
    voteLabel = "Roll call #${roll.number} · ${roll.shortDate}",
    url = roll.url,
    voteNumber = roll.number,
    date = roll.date.toString(),
)

fun savedBillFromPage(url: String, title: String): SavedBill? {
    if (!isBillUrl(url)) return null
    val clean = sanitizeBill(title).ifBlank { "Saved bill" }
    val senate = "/bills/s-" in url.lowercase() || "/bills/sres" in url.lowercase()
    return SavedBill(
        key = url,
        number = clean.take(80),
        title = clean,
        chamber = if (senate) "Senate" else "House",
        status = "Saved",
        voteLabel = "Waiting for a recorded vote",
        url = url,
        voteNumber = 0,
        date = "",
    )
}

fun toggleBill(items: List<SavedBill>, bill: SavedBill): List<SavedBill> {
    return if (items.any { it.key == bill.key }) {
        items.filterNot { it.key == bill.key }
    } else {
        listOf(bill) + items
    }
}

fun latestVoteFor(bill: SavedBill, votes: List<RollCall>): RollCall? {
    return votes
        .filter { vote -> billKey(vote) == bill.key || vote.url == bill.url }
        .maxWithOrNull(compareBy<RollCall> { it.date }.thenBy { it.number })
}

/** Refreshes number, title, and the latest recorded vote when the feed has a newer roll call. */
fun withLatestVotes(saved: List<SavedBill>, votes: List<RollCall>): List<SavedBill> {
    if (saved.isEmpty() || votes.isEmpty()) return saved
    return saved.map { bill ->
        val latest = latestVoteFor(bill, votes) ?: return@map bill
        if (billFingerprint(latest) == billFingerprint(bill)) return@map bill
        bill.copy(
            number = latest.issue.ifBlank { bill.number },
            title = latest.title.ifBlank { bill.title },
            chamber = chamberName(latest.chamber),
            status = latest.result.ifBlank { bill.status },
            voteLabel = "Roll call #${latest.number} · ${latest.shortDate}",
            url = latest.url,
            voteNumber = latest.number,
            date = latest.date.toString(),
        )
    }
}

fun encodeBills(items: List<SavedBill>): String = items.joinToString("\n") { bill ->
    listOf(
        bill.key,
        bill.url,
        bill.number,
        bill.title,
        bill.chamber,
        bill.status,
        bill.voteLabel,
        bill.voteNumber.toString(),
        bill.date,
    ).joinToString("\t") { sanitizeBill(it) }
}

fun decodeBills(raw: String): List<SavedBill> {
    if (raw.isBlank()) return emptyList()
    return raw.lineSequence().mapNotNull { line ->
        if (line.isBlank()) return@mapNotNull null
        val parts = line.split('\t')
        if (parts.size < 9 || parts[0].isBlank() || parts[1].isBlank()) null
        else SavedBill(
            key = parts[0],
            url = parts[1],
            number = parts[2],
            title = parts[3],
            chamber = parts[4],
            status = parts[5],
            voteLabel = parts[6],
            voteNumber = parts[7].toIntOrNull() ?: 0,
            date = parts[8],
        )
    }.toList()
}

private fun chamberName(chamber: Chamber): String =
    if (chamber == Chamber.SENATE) "Senate" else "House"

private fun sanitizeBill(value: String): String =
    value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').take(300)
