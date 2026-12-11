package xyz.prognoslabs.app.model

import com.google.gson.annotations.SerializedName

/**
 * Sports data from api.php?action=sports_events and
 * api.php?action=sports_markets. Every field is nullable with a safe
 * default. A missing or extra field must never crash the app.
 * Text fields may arrive as a plain string or as an object with an
 * en key, so they are typed Any and read through sportsText.
 */

fun sportsText(v: Any?): String {
    if (v == null) return ""
    if (v is String) return v
    if (v is Map<*, *>) {
        val en = v["en"]
        if (en is String) return en
    }
    return ""
}

data class SportsTeamDto(
    val name: Any? = null,
    val alias: Any? = null,
    val abbreviation: Any? = null,
    val logo: String? = null
)

data class SportsTagDto(
    val slug: String? = null
)

data class SportsEventDto(
    @SerializedName("event_id") val eventId: String? = null,
    val title: Any? = null,
    val teams: List<SportsTeamDto>? = null,
    @SerializedName("game_start_time") val gameStartTime: Any? = null,
    @SerializedName("start_time") val startTime: Any? = null,
    val live: Boolean? = null,
    val ended: Boolean? = null,
    @SerializedName("match_status") val matchStatus: String? = null,
    val tags: List<SportsTagDto>? = null,
    val volume: Any? = null
)

data class SportsEventsResponse(val items: List<SportsEventDto>? = null)

data class SportsOutcomeDto(
    val outcome: Any? = null,
    @SerializedName("token_id") val tokenId: String? = null
)

data class SportsMarketDto(
    @SerializedName("market_id") val marketId: String? = null,
    @SerializedName("event_id") val eventId: String? = null,
    val question: Any? = null,
    @SerializedName("group_item_title") val groupItemTitle: Any? = null,
    @SerializedName("sports_market_type") val sportsMarketType: String? = null,
    val status: String? = null,
    val closed: Boolean? = null,
    @SerializedName("best_bid") val bestBid: Any? = null,
    @SerializedName("best_ask") val bestAsk: Any? = null,
    val outcomes: List<SportsOutcomeDto>? = null,
    @SerializedName("accepting_orders") val acceptingOrders: Boolean? = null
)

data class SportsMarketsResponse(val items: List<SportsMarketDto>? = null)

/** One sports event, ready to render. No score exists in the data. */
data class SportsEvent(
    val id: String,
    val title: String,
    val teamNames: List<String>,
    val startSec: Long,
    val live: Boolean,
    val ended: Boolean,
    val matchStatus: String
) {
    val teamsLine: String
        get() = when {
            teamNames.size >= 2 -> teamNames[0] + " vs " + teamNames[1]
            teamNames.size == 1 -> teamNames[0]
            else -> title
        }
}

fun SportsEventDto.toSportsEvent(): SportsEvent? {
    val id = eventId?.takeIf { it.isNotBlank() } ?: return null
    val names = (teams ?: emptyList()).mapNotNull { t ->
        sportsText(t.name).ifBlank { sportsText(t.alias) }.ifBlank { null }
    }
    val start = parseNum(gameStartTime) ?: parseNum(startTime)
    return SportsEvent(
        id = id,
        title = sportsText(title),
        teamNames = names,
        startSec = if (start != null && start > 1000000000) start.toLong() else 0L,
        live = live == true,
        ended = ended == true,
        matchStatus = matchStatus ?: ""
    )
}

/** One priced row inside a sports market card. */
data class SportsPriceRow(val label: String, val price: Double?)

/**
 * One sports market, ready to render. Rows already carry the shown
 * price per row. A Yes market shows one row at the ask, labelled
 * with the group title. Any other market shows outcome one at the
 * bid and outcome two at the ask, same as the website. Prices are
 * shown as they are, never forced to sum to 100c.
 */
data class SportsMarket(
    val id: String,
    val eventId: String,
    val heading: String,
    val type: String,
    val closed: Boolean,
    val rows: List<SportsPriceRow>
)

fun sportsAllowedType(type: String?): Boolean =
    type == "moneyline" || type == "child_moneyline" || type == "totals"

fun SportsMarketDto.toSportsMarket(): SportsMarket? {
    if (!sportsAllowedType(sportsMarketType)) return null
    val labels = (outcomes ?: emptyList()).map { sportsText(it.outcome) }
    val bid = parseNum(bestBid)
    val ask = parseNum(bestAsk)
    val group = sportsText(groupItemTitle)
    val questionText = sportsText(question)
    val rows: List<SportsPriceRow>
    val heading: String
    if (labels.firstOrNull() == "Yes") {
        heading = questionText.ifBlank { group }
        rows = listOf(SportsPriceRow(group.ifBlank { "Yes" }, ask))
    } else {
        heading = group.ifBlank { questionText }
        val prices = listOf(bid, ask)
        rows = labels.take(2).mapIndexed { i, label ->
            SportsPriceRow(label.ifBlank { "Outcome" }, prices.getOrNull(i))
        }
    }
    if (rows.isEmpty()) return null
    return SportsMarket(
        id = marketId ?: "",
        eventId = eventId ?: "",
        heading = heading,
        type = sportsMarketType ?: "",
        closed = closed == true,
        rows = rows
    )
}
