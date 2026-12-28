package xyz.prognoslabs.app.data

import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.TickerAsset

/**
 * Pure market-list logic for v3. Kept out of the UI so it can be unit tested.
 * Filters are small chips, not big tabs: All, Gainers, Losers, Watchlist.
 * Gainers and Losers follow the asset's 24h move from the ticker.
 */
enum class MarketFilter { ALL, GAINERS, LOSERS, WATCHLIST, ENDING_SOON }

enum class MarketSort { DEFAULT, ENDING_SOON, PRICE_HIGH, PRICE_LOW, MOST_ONE_SIDED }

/** The "Ending soon" window: markets ending within the next 24 hours. */
const val ENDING_SOON_WINDOW_SECS = 24L * 3600L

/** "1 market" / "12 markets", with the plural right. */
fun marketCountText(count: Int): String =
    "$count ${if (count == 1) "market" else "markets"}" 

/** Markets are shown a page at a time, never as one endless list. */
const val PAGE_SIZE = 8

fun pageMarkets(list: List<Market>, shown: Int): List<Market> {
    return list.take(shown.coerceAtLeast(0))
}

fun remainingCount(total: Int, shown: Int): Int {
    return maxOf(0, total - shown)
}

/**
 * v1.1.74: a market belongs in a list only while it is live.
 * Closed, expired and resolved windows leave the list at once.
 * The server list and the disk cache can both carry a window
 * that ended minutes ago (5 minute markets expire between
 * refreshes), and showing it as a live row with Up 100c Down 0c
 * is the closed-market fault Daniel filmed. Price alone never
 * hides a market: an active market at 0.4c or 99.6c is still
 * open and tradable, so only closed, status and expiry hide it.
 * A closed 100c/0c window still leaves by those checks.
 */
fun isLiveMarket(m: Market, nowSec: Long): Boolean {
    if (m.closed || m.isResolved) return false
    val status = m.status.trim().lowercase()
    if (status in setOf("closed", "resolved", "finished", "ended", "complete", "completed")) return false
    if (m.end > 0L && m.end <= nowSec) return false
    // v1.1.78: a window that has not started is not live.
    // The server list mixes the next windows in with the
    // open one, so upcoming rows read as live and open a
    // market that cannot trade yet. They stay out of the
    // live list and read Opens soon where they are shown.
    // Unknown window start never hides a market.
    if (m.isUpcoming(nowSec)) return false
    return true
}

/** v1.1.78: a market whose window starts later. It is not
 *  live, not open and never labelled Live. */
fun isUpcomingMarket(m: Market, nowSec: Long): Boolean =
    !m.closed && !m.isResolved &&
        (m.end <= 0L || m.end > nowSec) && m.isUpcoming(nowSec)

/**
 * Dedupe key: collapse only identical markets. The market id is
 * the identity when present. With no id, fall back to the exact
 * normalized title plus end time. Distinct windows (5 minute
 * against 15 minute), distinct ends and distinct strikes are
 * different markets and stay, even for the same asset.
 */
fun marketDedupeKey(m: Market): String {
    val id = m.id.trim()
    if (id.isNotEmpty()) return "id:" + id
    val q = m.question.trim().lowercase().replace(Regex("\\s+"), " ")
    return "title:" + q + ":" + m.end
}

/** Crypto list only: known crypto asset, no sports rows. */
fun isCryptoMarket(m: Market): Boolean {
    if (m.asset == null) return false
    val tags = m.tags.mapNotNull { it.slug?.lowercase() }
    if (tags.any { it in setOf("sports", "football", "soccer", "esports", "tennis", "basketball") }) return false
    val q = m.question.lowercase()
    return !q.contains(" fc ") && !q.endsWith(" fc win on") && !q.contains(" vs ")
}

/**
 * The crypto list a person sees: live markets only, identical
 * duplicates collapsed to one row, ending soonest first. The
 * duplicate BNB rows Daniel filmed were a closed 100c/0c window
 * beside the live 67c/33c window; the closed filter removes the
 * closed row. Distinct live windows for one asset both stay.
 */
fun cryptoMarkets(
    markets: List<Market>,
    nowSec: Long = System.currentTimeMillis() / 1000
): List<Market> =
    markets
        .filter { isCryptoMarket(it) && isLiveMarket(it, nowSec) }
        .distinctBy { marketDedupeKey(it) }
        .sortedWith(
            compareBy<Market> { it.end <= 0L }
                .thenBy { it.end }
                .thenBy { it.asset ?: "" }
                .thenBy { it.question }
                .thenBy { it.id }
        )

fun marketMatchesQuery(m: Market, query: String): Boolean {
    if (query.isBlank()) return true
    val q = query.lowercase()
    val hay = ((m.asset ?: "") + " " + (m.asset?.let { xyz.prognoslabs.app.model.ASSET_LABELS[it] } ?: "") + " " + m.question).lowercase()
    return hay.contains(q)
}

/**
 * v1.1.77: the watchlist is the coins a person picked, not the
 * first three ticker rows and not 5 minute market ids. A market
 * id dies with its window, so a saved id silently emptied the
 * Watchlist tab every cycle. The coin symbol is the stable
 * series key: every live window for that coin matches, window
 * after window. Default coins are BTC, ETH and XRP.
 */
val DEFAULT_WATCHLIST_ASSETS = listOf("BTC", "ETH", "XRP")

/** Stored symbols cleaned up: upper case, no blanks, no repeats,
 * order kept. Nothing stored yet means the default coins. An
 * empty stored set means the person removed every coin. */
fun normalizeWatchlistAssets(stored: Collection<String>?): List<String> {
    if (stored == null) return DEFAULT_WATCHLIST_ASSETS
    return stored.map { it.trim().uppercase() }
        .filter { it.isNotEmpty() }
        .distinct()
}

/**
 * Picked coins checked against the coins the ticker offers now.
 * A coin the server dropped leaves the strip instead of breaking
 * it. If every picked coin was dropped, the default coins that
 * still exist show instead. No ticker yet (still loading) keeps
 * the picked coins as they are. Removing every coin by hand
 * stays removed.
 */
fun validatedWatchlistAssets(
    selected: List<String>,
    available: Collection<String>
): List<String> {
    val picked = normalizeWatchlistAssets(selected)
    if (picked.isEmpty() || available.isEmpty()) return picked
    val offered = available.map { it.trim().uppercase() }.toSet()
    val kept = picked.filter { it in offered }
    if (kept.isNotEmpty()) return kept
    return DEFAULT_WATCHLIST_ASSETS.filter { it in offered }
}

/** The Home strip rows: picked coins in picked order, priced
 * from the ticker. Coins with no ticker row do not show. */
fun watchlistTickerAssets(
    selected: List<String>,
    ticker: List<TickerAsset>
): List<TickerAsset> {
    val byAsset = ticker.associateBy { it.asset.trim().uppercase() }
    return validatedWatchlistAssets(selected, byAsset.keys)
        .mapNotNull { byAsset[it] }
}

/** Edit tap: add the coin at the end, or take it off. Only
 * coins the ticker offers can be added. */
fun toggleWatchlistAsset(
    selected: List<String>,
    asset: String,
    available: Collection<String>
): List<String> {
    val code = asset.trim().uppercase()
    if (code.isEmpty()) return normalizeWatchlistAssets(selected)
    val picked = normalizeWatchlistAssets(selected)
    if (code in picked) return picked - code
    val offered = available.map { it.trim().uppercase() }.toSet()
    if (offered.isNotEmpty() && code !in offered) return picked
    return picked + code
}

/** The stable series key a market belongs to: its coin. The
 * market id itself is never saved as a watchlist entry. */
fun watchlistSeriesKey(m: Market): String? = m.asset?.trim()?.uppercase()

/** True when a market is in the person's watchlist: its coin
 * was picked. The next 5 minute window for that coin matches
 * too, so the tab never empties when a window ends. */
fun marketInWatchlist(m: Market, selectedAssets: Collection<String>): Boolean {
    val key = watchlistSeriesKey(m) ?: return false
    return key in normalizeWatchlistAssets(selectedAssets)
}

/**
 * Old saved market ids, pruned on load. Only ids that are still
 * live markets stay, and only so the star on that row can show
 * once more. Dead window ids are dropped, never kept to empty
 * the tab later. New stars save the coin, not the id.
 */
fun pruneWatchlistIds(ids: Set<String>, liveMarketIds: Set<String>): Set<String> =
    ids.filter { it in liveMarketIds }.toSet()

/**
 * Crypto list for one coin, open markets only, soonest ending
 * first. A watchlist card tap lands here. It never opens one
 * guessed market: the person picks the window.
 */
fun cryptoMarketsForAsset(
    markets: List<Market>,
    asset: String,
    nowSec: Long = System.currentTimeMillis() / 1000
): List<Market> {
    val code = asset.trim().uppercase()
    return cryptoMarkets(markets, nowSec)
        .filter { watchlistSeriesKey(it) == code }
        .sortedWith(
            compareBy<Market> { it.end <= 0L }
                .thenBy { it.end }
                .thenBy { it.question }
                .thenBy { it.id }
        )
}

fun filterMarkets(
    markets: List<Market>,
    query: String,
    filter: MarketFilter,
    sector: String,
    watchAssets: Set<String>,
    tickerChg: Map<String, Double>,
    nowSec: Long = System.currentTimeMillis() / 1000
): List<Market> {
    var list = markets
    if (query.isBlank() && sector != "all") {
        list = list.filter { it.sectorKey == sector }
    }
    if (query.isNotBlank()) {
        list = list.filter { marketMatchesQuery(it, query) }
    }
    when (filter) {
        MarketFilter.ALL -> Unit
        MarketFilter.GAINERS -> list = list.filter { (tickerChg[it.asset] ?: 0.0) > 0.0 }
        MarketFilter.LOSERS -> list = list.filter { (tickerChg[it.asset] ?: 0.0) < 0.0 }
        MarketFilter.WATCHLIST -> list = list.filter { marketInWatchlist(it, watchAssets) }
        MarketFilter.ENDING_SOON -> list = list.filter {
            it.end > nowSec && it.end - nowSec <= ENDING_SOON_WINDOW_SECS
        }
    }
    return list
}

fun sortMarkets(markets: List<Market>, sort: MarketSort): List<Market> {
    return when (sort) {
        MarketSort.DEFAULT -> markets
        MarketSort.ENDING_SOON -> markets.sortedWith(
            compareBy<Market> { it.end <= 0L }.thenBy { it.end }
        )
        MarketSort.PRICE_HIGH -> markets.sortedByDescending { it.p0 ?: -1.0 }
        MarketSort.PRICE_LOW -> markets.sortedBy { it.p0 ?: 2.0 }
        MarketSort.MOST_ONE_SIDED -> markets.sortedByDescending {
            val p = it.p0 ?: 0.5
            kotlin.math.abs(p - 0.5)
        }
    }
}

/**
 * The first live market for an asset: not closed, ending soonest.
 * A mover card opens this market, never the generic list.
 */
fun firstLiveMarketForAsset(markets: List<Market>, asset: String, nowSec: Long): Market? =
    markets
        .filter { it.asset == asset && isLiveMarket(it, nowSec) }
        .minByOrNull { if (it.end <= 0L) Long.MAX_VALUE else it.end }

fun topMovers(ticker: List<TickerAsset>, count: Int = 4): List<TickerAsset> {
    return ticker.filter { it.chg24 != null }
        .sortedByDescending { kotlin.math.abs(it.chg24 ?: 0.0) }
        .take(count)
}

/**
 * v1.1.14: whether the dashboard shows the full-screen spinner.
 * The ticker lands first (~1.5s) while the markets list can take
 * ~7s server-side, and the top movers come from the ticker. When
 * the ticker is already in, the dashboard shows it at once and the
 * markets load underneath; only a screen with no data at all waits
 * on the network. The cached ticker counts: a cold start with last
 * session's data shows the movers instantly.
 */
fun dashboardShowsSpinner(loading: Boolean, marketsEmpty: Boolean, tickerEmpty: Boolean): Boolean =
    loading && marketsEmpty && tickerEmpty

fun greetingForHour(hour: Int): String {
    return when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Good night"
    }
}
