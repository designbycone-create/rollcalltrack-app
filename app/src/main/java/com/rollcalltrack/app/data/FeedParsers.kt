package com.rollcalltrack.app.data

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Parses the server-rendered HTML on rollcalltrack.com.
 * Senate and House live-vote pages publish one paragraph and one link per roll call.
 * The homepage publishes the newest STOCK Act table. /members publishes the directory.
 */
object FeedParsers {
    private val dash = "[\u2014\u2013-]"
    private val mid = "\u00B7"
    private val voteLine = Regex(
        "^(\\d+)\\.\\s+(.+?)\\s+$dash\\s+(.+?)\\s+\\(Yea\\s+(\\d+)\\s*/\\s*Nay\\s+(\\d+)\\)\\s+" +
            "$mid\\s+([A-Za-z]{3}\\s+\\d{1,2},\\s+\\d{4})(?:\\s+$mid\\s+[^.]*?)?\\.\\s+(.+)\$",
    )
    private val paragraph = Regex("<p>(.*?)</p>", RegexOption.DOT_MATCHES_ALL)
    private val senateLink = Regex("""href="(/bills/s-(\d+)-(\d+)-(\d+))"([^>]*)>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
    private val houseLink = Regex("""href="(/bills/(\d+)-(\d+)-(\d+))"([^>]*)>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
    private val memberLink = Regex("""<a href="(/members/[a-z0-9-]+)">([^<]+)</a>""")
    private val memberName = Regex("""^(.+?)\s+\(([DRIL])-([^)]+)\)$""")
    private val row = Regex("<tr>(.*?)</tr>", RegexOption.DOT_MATCHES_ALL)
    private val cell = Regex("<td>(.*?)</td>", RegexOption.DOT_MATCHES_ALL)
    private val longDate: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

    fun parseVotes(html: String, chamber: Chamber): List<RollCall> {
        val lines = paragraph.findAll(html).map { visibleText(it.groupValues[1]) }
            .filter { voteLine.matches(it) }
            .toList()
        val links = when (chamber) {
            Chamber.SENATE -> senateLink.findAll(html).map { match ->
                Link(match.groupValues[1], match.groupValues[4].toInt(), visibleText(match.groupValues[6]))
            }
            Chamber.HOUSE -> houseLink.findAll(html).map { match ->
                Link(match.groupValues[1], match.groupValues[4].toInt(), visibleText(match.groupValues[6]))
            }
        }.toList()
        val count = minOf(lines.size, links.size)
        val votes = ArrayList<RollCall>(count)
        for (index in 0 until count) {
            val parsed = voteLine.matchEntire(lines[index]) ?: continue
            val link = links[index]
            val issue = parsed.groupValues[2].trim()
            if (!loose(link.label).contains(loose(issue)) && !loose(link.label).contains(loose(issue.substringBefore(" ")))) {
                continue
            }
            val result = parsed.groupValues[3].trim()
            val (title, question) = cleanTitle(parsed.groupValues[7].trim())
            val date = try {
                LocalDate.parse(parsed.groupValues[6], longDate)
            } catch (_: Exception) {
                continue
            }
            votes += RollCall(
                chamber = chamber,
                number = link.number,
                issue = issue,
                result = result,
                outcome = outcomeOf(result),
                yea = parsed.groupValues[4].toInt(),
                nay = parsed.groupValues[5].toInt(),
                date = date,
                title = title.ifBlank { issue },
                question = question,
                path = link.path,
            )
        }
        return votes
    }

    fun parseTrades(html: String): List<Trade> {
        val scope = if ("Recent stock trades" in html) html.substringAfter("Recent stock trades") else html
        val table = scope.substringBefore("</table>")
        return row.findAll(table).mapNotNull { match ->
            val cells = cell.findAll(match.groupValues[1]).map { it.groupValues[1] }.toList()
            if (cells.size < 6) return@mapNotNull null
            val link = memberLink.find(cells[0]) ?: return@mapNotNull null
            val partyState = Regex("""\(([DRIL])-([A-Za-z]{2})\)""").find(visibleText(cells[0]))
                ?: return@mapNotNull null
            Trade(
                member = visibleText(link.groupValues[2]),
                party = partyState.groupValues[1],
                state = partyState.groupValues[2],
                memberPath = link.groupValues[1],
                type = visibleText(cells[1]),
                asset = visibleText(cells[2]),
                amount = visibleText(cells[3]),
                tradeDate = visibleText(cells[4]),
                filedDate = visibleText(cells[5]),
            )
        }.toList()
    }

    fun parseMembers(html: String): List<Member> {
        val seen = LinkedHashMap<String, Member>()
        memberLink.findAll(html).forEach { match ->
            val path = match.groupValues[1]
            val parsed = memberName.matchEntire(visibleText(match.groupValues[2])) ?: return@forEach
            if (path in seen) return@forEach
            seen[path] = Member(
                name = parsed.groupValues[1].trim(),
                party = parsed.groupValues[2],
                state = parsed.groupValues[3].trim(),
                path = path,
            )
        }
        return seen.values.sortedWith(compareBy({ it.name.substringAfterLast(' ').lowercase(Locale.US) }, { it.name }))
    }

    private data class Link(val path: String, val number: Int, val label: String)
}

fun cleanTitle(raw: String): Pair<String, String> {
    val marker = " \u2014 "
    val index = raw.lastIndexOf(marker)
    if (index > 0) {
        val question = raw.substring(index + marker.length).trim()
        if (question.startsWith("On ")) {
            return raw.substring(0, index).trim().removeSuffix(".") to question
        }
    }
    return raw.trim().removeSuffix(".") to ""
}

fun visibleText(htmlChunk: String): String {
    val stripped = htmlChunk.replace(Regex("<[^>]+>"), " ")
    return unescapeHtml(stripped).replace(Regex("\\s+"), " ").trim()
}

fun unescapeHtml(input: String): String {
    val named = input
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
    val decimal = Regex("&#(\\d+);").replace(named) { match ->
        match.groupValues[1].toInt().toChar().toString()
    }
    return Regex("&#x([0-9a-fA-F]+);").replace(decimal) { match ->
        match.groupValues[1].toInt(16).toChar().toString()
    }
}

private fun loose(value: String): String = value.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
