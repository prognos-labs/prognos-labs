package xyz.prognoslabs.app.model

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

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
    val closed: Boolean? = null,
    val active: Boolean? = null,
    @SerializedName("match_status") val matchStatus: String? = null,
    val tags: List<SportsTagDto>? = null,
    val volume: Any? = null,
    val image: String? = null,
    val icon: String? = null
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
    @SerializedName("accepting_orders") val acceptingOrders: Boolean? = null,
    @SerializedName("enable_order_book") val enableOrderBook: Boolean? = null,
    @SerializedName("end_date") val endDate: Any? = null,
    @SerializedName("end_time") val endTime: Any? = null,
    @SerializedName("close_time") val closeTime: Any? = null,
    @SerializedName("game_end_time") val gameEndTime: Any? = null,
    @SerializedName("expires_at") val expiresAt: Any? = null
)

data class SportsMarketsResponse(val items: List<SportsMarketDto>? = null)

/** One team, ready to render. Logo is feed source only. */
data class SportsTeamUi(
    val name: String = "",
    val alias: String = "",
    val abbr: String = "",
    val logo: String = ""
)

/** One sports event, ready to render. No score exists in the data. */
data class SportsEvent(
    val id: String,
    val title: String,
    val teamNames: List<String>,
    val startSec: Long,
    val live: Boolean,
    val ended: Boolean,
    val matchStatus: String,
    val closed: Boolean = false,
    val active: Boolean = true,
    val teamsUi: List<SportsTeamUi> = emptyList(),
    val tags: List<String> = emptyList()
) {
    val teamLogos: List<String>
        get() = (teamsUi ?: emptyList()).map { it.logo }

    val teamsLine: String
        get() = when {
            teamNames.size >= 2 -> teamNames[0] + " vs " + teamNames[1]
            teamNames.size == 1 -> teamNames[0]
            else -> title
        }
}

/** Plain status words for people. Raw feed words never show. */
fun sportsStatusLabel(event: SportsEvent, nowSec: Long): String? {
    val raw = event.matchStatus.trim().lowercase()
    return when {
        event.ended || event.closed || raw in setOf("finished", "ended", "closed", "complete", "completed") -> "Closed"
        raw == "in_progress" || raw == "live" -> if (event.live && !event.ended) "Live" else null
        raw == "not_started" || raw == "scheduled" -> "Starts soon"
        raw.isBlank() -> null
        else -> null
    }
}

/** LIVE only for an open event that has started and not ended. */
fun sportsEventIsLive(event: SportsEvent, nowSec: Long): Boolean {
    val raw = event.matchStatus.trim().lowercase()
    return event.live && !event.ended && !event.closed && raw in setOf("in_progress", "live") &&
        event.startSec in 1..nowSec && nowSec - event.startSec < 6 * 3600
}

/**
 * Closed or ended events leave the list. v1.1.74: the feed also
 * sends closed=true on not_started events (24 of 60 esports rows
 * on 2026-12-27) and the app ignored the field, so closed matches
 * showed as coming up. A live match that started over 6 hours ago
 * is stale feed data, not a live event.
 */
fun sportsEventVisible(
    event: SportsEvent,
    nowSec: Long = System.currentTimeMillis() / 1000
): Boolean {
    val raw = event.matchStatus.trim().lowercase()
    if (event.ended || event.closed || !event.active) return false
    if (raw in setOf("finished", "ended", "closed", "complete", "completed")) return false
    if (raw in setOf("in_progress", "live") && event.startSec > 0L &&
        nowSec - event.startSec >= 6 * 3600
    ) return false
    return true
}

/**
 * Open, priced sports markets only. Closed markets leave detail.
 * v1.1.74: a market whose rows carry no real price (the totals
 * book at 0/1 or 99.9c/100c, a finished map at 100c/0c) leaves
 * detail too, instead of showing Over/Under "No price yet" rows.
 * One priced row keeps the market.
 */
fun sportsOpenMarkets(markets: List<SportsMarket>, nowSec: Long): List<SportsMarket> =
    markets
        .filter { !it.closed && (it.endSec <= 0L || it.endSec > nowSec) }
        .filter { market ->
            market.rows.any { row ->
                val p = row.price
                p != null && p > 0.005 && p < 0.995
            }
        }
        .distinctBy { it.id.ifBlank { it.type + ":" + it.heading } }

/**
 * v1.1.77: a live event with no priced open market must not
 * read as a normal live match. Daniel tapped two Live now
 * table tennis matches and both opened on No live prices.
 * The list labels a checked event with zero priced markets
 * No prices yet, so nobody taps expecting a price. An event
 * not checked yet carries no label: no price is invented and
 * no event is hidden on a guess.
 */
fun sportsEventHasPricedMarket(markets: List<SportsMarket>, nowSec: Long): Boolean =
    sportsOpenMarkets(markets, nowSec).isNotEmpty()

/** Card words for a live event. Null means no extra words:
 * priced, not live, or not checked yet. */
fun sportsNoPricesLabel(
    event: SportsEvent,
    pricedByEventId: Map<String, Boolean>,
    nowSec: Long
): String? {
    if (!sportsEventIsLive(event, nowSec)) return null
    return if (pricedByEventId[event.id] == false) "No prices yet" else null
}

/** Detail words when no priced open market shows. Plain, and
 * never a blank page: the screen adds Try again under this. */
fun sportsDetailEmptyText(markets: List<SportsMarket>): String = when {
    markets.isEmpty() -> "No open markets for this match."
    markets.all { it.closed } -> "This match has closed."
    else -> "No live prices for this match right now."
}


/** Crest loads go through our same-origin proxy. Direct feed-host
 * loads are blocked on web by CSP and unreliable in app. */
fun sportsLogoAllowed(url: String?): Boolean {
    val u = url?.trim().orEmpty()
    return u.startsWith("https://prognoslabs.xyz/api.php?action=team_logo&url=")
}

fun sportsLogoProxy(url: String?): String {
    val u = url?.trim().orEmpty()
    val feedHost = u.startsWith("https://gimg2.staticimgs.com/prediction/event/poly-image/prod/")
    // v1.1.81: some crests live on the upload host under
    // team_logos. Rejecting them left initials on those cards.
    val uploadHost = u.startsWith(
        "https://polymarket-upload.s3.us-east-2.amazonaws.com/team_logos/"
    ) && !u.contains("..")
    if (!feedHost && !uploadHost) return ""
    return "https://prognoslabs.xyz/api.php?action=team_logo&url=" +
        java.net.URLEncoder.encode(u, "UTF-8")
}

/** Next page size for endless lists. No Show more button. */
fun endlessShown(current: Int, total: Int, page: Int): Int =
    if (page <= 0) current else minOf(total, current + page)

/**
 * Endless lists expand only when the last shown row is near the
 * viewport: its top within one short prefetch below the fold.
 * Composition alone must never expand. In a scrolling Column
 * every shown row composes at once, so a composition trigger
 * cascades to the whole list before any scroll (CI354/355).
 */
fun endlessShouldExpand(lastRowTopPx: Float, viewportHeightPx: Int): Boolean =
    viewportHeightPx > 0 && lastRowTopPx < viewportHeightPx + 400f

internal fun sportsSearchNorm(v: String): String =
    v.lowercase().replace('-', ' ').replace('_', ' ')
        .replace(Regex("\\s+"), " ").trim()

/** Chip filter by feed tag. Live chip shows every sport. */
fun sportsEventMatchesChip(event: SportsEvent, chip: String): Boolean {
    val tags = (event.tags ?: emptyList()).map { it.lowercase() }
    return when (chip) {
        "Football" -> "soccer" in tags
        "Tennis" -> "tennis" in tags
        "Esports" -> "esports" in tags
        else -> true
    }
}

/** Search name, alias, abbreviation, title and league tags. */
fun sportsEventMatchesQuery(event: SportsEvent, query: String): Boolean {
    val q = sportsSearchNorm(query)
    if (q.isBlank()) return true
    val teams = (event.teamsUi ?: emptyList()).flatMap {
        listOf(it.name, it.alias, it.abbr)
    }
    val hay = sportsSearchNorm(
        (listOf(event.teamsLine, event.title) + event.teamNames + teams +
            (event.tags ?: emptyList())).joinToString(" ")
    )
    return q in hay
}

fun SportsEventDto.toSportsEvent(): SportsEvent? {
    val id = eventId?.takeIf { it.isNotBlank() } ?: return null
    val teamsUi = (teams ?: emptyList()).mapNotNull { t ->
        val name = sportsText(t.name).ifBlank { sportsText(t.alias) }
        if (name.isBlank()) null else SportsTeamUi(
            name = name,
            alias = sportsText(t.alias),
            abbr = sportsText(t.abbreviation),
            logo = sportsLogoProxy(t.logo).ifBlank {
                // No team logo in feed: event picture beats initials.
                sportsLogoProxy(image).ifBlank { sportsLogoProxy(icon) }
            }
        )
    }
    val names = teamsUi.map { it.name }
    val start = parseNum(gameStartTime) ?: parseNum(startTime)
    return SportsEvent(
        id = id,
        title = sportsText(title),
        teamNames = names,
        startSec = if (start != null && start > 1000000000) start.toLong() else 0L,
        live = live == true,
        ended = ended == true,
        matchStatus = matchStatus ?: "",
        closed = closed == true,
        active = active != false,
        teamsUi = teamsUi,
        tags = (tags ?: emptyList()).mapNotNull { it.slug?.trim()?.ifBlank { null } }
    )
}

/** One priced row inside a sports market card. The token id is
 * the outcome token a buy order spends on. It stays off screen. */
data class SportsPriceRow(
    val label: String,
    val price: Double?,
    val tokenId: String? = null,
    val outcome: String = label
)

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
    val rows: List<SportsPriceRow>,
    val acceptingOrders: Boolean = true,
    val endSec: Long = 0L,
    val enableOrderBook: Boolean? = null
)

/** Market end in epoch seconds from a number or an ISO time. */
fun sportsEndSec(vararg values: Any?): Long {
    for (value in values) {
        val number = parseNum(value)
        if (number != null && number > 1000000000) {
            return if (number > 100000000000) (number / 1000).toLong() else number.toLong()
        }
        val text = sportsText(value).trim()
        if (text.isNotEmpty()) {
            try {
                return java.time.Instant.parse(text).epochSecond
            } catch (e: Exception) {
            }
            try {
                return java.time.OffsetDateTime.parse(text).toEpochSecond()
            } catch (e: Exception) {
            }
        }
    }
    return 0L
}

/**
 * Whether one sports outcome button may trade now. Only
 * moneyline, child moneyline and totals markets trade. The
 * market must be open, taking orders, carry a token, and end
 * more than 180 seconds from now. The server rechecks all of
 * this before it accepts the order.
 */
fun sportsTradeable(market: SportsMarket, row: SportsPriceRow, nowSec: Long): Boolean =
    sportsAllowedType(market.type) &&
        market.enableOrderBook == true &&
        !market.closed &&
        market.acceptingOrders &&
        market.id.isNotBlank() &&
        !row.tokenId.isNullOrBlank() &&
        row.price != null && row.price in 0.01..0.99 &&
        market.endSec > nowSec + 180

/** A tradeable price sits strictly between 0 and 1. */
fun sportsValidPrice(price: Double?): Boolean =
    price != null && price.isFinite() && price > 0.0 && price < 1.0

/**
 * Buy prices derived from the market level bid and ask, which
 * quote the first outcome. The first outcome buys at the ask.
 * The second outcome buys at 1 minus the bid. Prices outside
 * 0 to 1 are dropped. The live per token book ask is checked
 * again before any order is placed.
 */
/** v1.1.57: a 3c bid / 97c ask is the placeholder book, not a traded price.
 * Deriving both sides from it showed a 97c / 97c pair; show no price instead. */
internal fun sportsPlaceholderBook(bestBid: Double?, bestAsk: Double?): Boolean =
    bestBid != null && bestAsk != null && bestBid <= 0.03 && bestAsk >= 0.97

/** v1.1.57 pair sanity: each side 1c..99c and the pair sums to 80c..125c.
 * A 5c bid / 95c ask derives 95c / 95c (sum 190c) and is blocked. */
internal fun sportsPairSane(first: Double?, second: Double?): Boolean =
    first != null && second != null &&
        first in 0.01..0.99 && second in 0.01..0.99 &&
        (first + second) in 0.8..1.25

internal fun sportsLiveBookUsable(bestBid: Double?, bestAsk: Double?): Boolean {
    if (bestAsk == null || bestAsk !in 0.01..0.99) return false
    if (sportsPlaceholderBook(bestBid, bestAsk)) return false
    val second = bestBid?.takeIf { it > 0.0 && it < 1.0 }?.let { 1.0 - it }
    return second == null || sportsPairSane(bestAsk, second)
}

fun sportsDerivedPrices(bid: Double?, ask: Double?): Pair<Double?, Double?> {
    if (sportsPlaceholderBook(bid, ask)) return null to null
    val first = ask?.takeIf { it in 0.01..0.99 }
    val second = bid?.let { 1.0 - it }?.takeIf { it in 0.01..0.99 }
    if (first != null && second != null && sportsPairSane(first, second) == false) return null to null
    return first to second
}

/** Lowest ask in a per token book that can be traded. */
fun sportsBestAsk(prices: List<Double?>): Double? =
    prices.filterNotNull().filter { sportsValidPrice(it) }.minOrNull()

/** Highest bid in a per token book that can be traded. */
fun sportsBestBid(prices: List<Double?>): Double? =
    prices.filterNotNull().filter { sportsValidPrice(it) }.maxOrNull()

/** True when a book read is younger than 180 seconds. */
fun sportsBookFresh(fetchedAtMs: Long, nowMs: Long): Boolean =
    fetchedAtMs > 0 && nowMs - fetchedAtMs in 0..180_000

/** What a winning sports buy pays back, before any fee. */
fun sportsPayout(amountUsdt: Double?, price: Double?): Double? {
    if (amountUsdt == null || price == null) return null
    if (!amountUsdt.isFinite() || !price.isFinite()) return null
    if (amountUsdt <= 0 || !sportsValidPrice(price)) return null
    return amountUsdt / price
}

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
    val tokens = (outcomes ?: emptyList()).map { it.tokenId?.takeIf { t -> t.isNotBlank() } }
    if (labels.firstOrNull() == "Yes") {
        heading = questionText.ifBlank { group }
        rows = listOf(
            SportsPriceRow(
                label = group.ifBlank { "Yes" },
                price = ask?.takeIf { sportsLiveBookUsable(bid, ask) },
                tokenId = tokens.getOrNull(0),
                outcome = "Yes"
            )
        )
    } else {
        heading = group.ifBlank { questionText }
        val derived = sportsDerivedPrices(bid, ask)
            rows = labels.mapIndexed { i, label ->
            SportsPriceRow(
                label = label.ifBlank { "Outcome" },
                price = when {
                    i == 0 -> derived.first
                    i == 1 && labels.size == 2 -> derived.second
                    else -> null
                },
                tokenId = tokens.getOrNull(i),
                outcome = label.ifBlank { "Outcome" }
            )
        }
    }
    if (rows.isEmpty()) return null
    return SportsMarket(
        id = marketId ?: "",
        eventId = eventId ?: "",
        heading = heading,
        type = sportsMarketType ?: "",
        closed = closed == true,
        rows = rows,
        acceptingOrders = acceptingOrders != false,
        endSec = sportsEndSec(endDate, endTime, closeTime, gameEndTime, expiresAt),
        enableOrderBook = enableOrderBook
    )
}


/** v1.1.57 cold-start paint: sports events as JSON for the disk cache. */
fun sportsEventsToJson(events: List<SportsEvent>): String = Gson().toJson(events)

fun sportsEventsFromJson(json: String?): List<SportsEvent> {
    if (json.isNullOrBlank()) return emptyList()
    return try {
        val type = object : TypeToken<List<SportsEvent>>() {}.type
        val parsed: List<SportsEvent>? = Gson().fromJson(json, type)
        parsed.orEmpty().filter { it.id.isNotBlank() && it.title.isNotBlank() }
            .map { it.copy(teamsUi = it.teamsUi ?: emptyList(), tags = it.tags ?: emptyList()) }
    } catch (e: Exception) {
        emptyList()
    }
}
