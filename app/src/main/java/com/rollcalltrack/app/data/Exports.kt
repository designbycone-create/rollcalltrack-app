package com.rollcalltrack.app.data

enum class ExportFormat { CSV, PDF }

data class ExportTable(
    val filenameStem: String,
    val title: String,
    val subtitle: String,
    val headers: List<String>,
    val rows: List<List<String>>,
)

fun tradesExport(trades: List<Trade>, stamp: String): ExportTable = ExportTable(
    filenameStem = "rollcalltrack-trades-$stamp",
    title = "STOCK Act filings",
    subtitle = "Roll Call Track · $stamp",
    headers = listOf("Member", "Party", "State", "Side", "Asset", "Amount", "Trade date", "Filed", "URL"),
    rows = trades.map { trade ->
        listOf(
            trade.member,
            trade.party,
            trade.state,
            trade.side(),
            trade.asset,
            trade.amountLabel(),
            trade.tradeDate,
            trade.filedDate,
            trade.memberUrl,
        )
    },
)

fun votesExport(votes: List<RollCall>, label: String, stamp: String): ExportTable {
    val slug = label.lowercase(java.util.Locale.US).replace(Regex("[^a-z0-9]+"), "-").trim('-')
    return ExportTable(
        filenameStem = "rollcalltrack-votes-$slug-$stamp",
        title = "$label roll calls",
        subtitle = "Roll Call Track · $stamp",
        headers = listOf("Chamber", "Number", "Date", "Issue", "Result", "Yea", "Nay", "Title", "URL"),
        rows = votes.map { roll ->
            listOf(
                if (roll.chamber == Chamber.SENATE) "Senate" else "House",
                roll.number.toString(),
                roll.date.toString(),
                roll.issue,
                roll.result,
                roll.yea.toString(),
                roll.nay.toString(),
                roll.title,
                roll.url,
            )
        },
    )
}

fun membersExport(members: List<Member>, stamp: String): ExportTable = ExportTable(
    filenameStem = "rollcalltrack-members-$stamp",
    title = "Members of Congress",
    subtitle = "Roll Call Track · $stamp",
    headers = listOf("Name", "Party", "State", "URL"),
    rows = members.map { member ->
        listOf(member.name, member.party, member.state, member.url)
    },
)

fun trackingExport(items: List<WatchItem>, bills: List<SavedBill>, stamp: String): ExportTable {
    val rows = items.map { item ->
        listOf(item.kind, item.title, item.subtitle, "", item.url)
    } + bills.map { bill ->
        listOf("bill", bill.title, "${bill.chamber} ${bill.number}".trim(), "${bill.status} · ${bill.voteLabel}", bill.url)
    }
    return ExportTable(
        filenameStem = "rollcalltrack-tracking-$stamp",
        title = "Watchlist and saved bills",
        subtitle = "Roll Call Track · $stamp",
        headers = listOf("Kind", "Title", "Detail", "Status", "URL"),
        rows = rows,
    )
}
