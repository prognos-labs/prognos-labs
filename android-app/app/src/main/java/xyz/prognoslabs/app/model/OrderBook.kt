package xyz.prognoslabs.app.model

enum class OrderBookSide { Asks, Spread, Bids }

enum class OrderBookState { Loading, Empty, Error, Ready }

data class OrderBookOutcome(
    val label: String,
    val book: BookResponse?,
    val loading: Boolean = false,
    val error: Boolean = false
)

fun orderBookLevels(book: BookResponse?, side: OrderBookSide, depth: Int = 10): List<Pair<Double, Double>> {
    if (book == null) return emptyList()
    val raw = when (side) {
        OrderBookSide.Asks -> book.asks
        OrderBookSide.Bids -> book.bids
        OrderBookSide.Spread -> return emptyList()
    }.orEmpty().mapNotNull { e ->
        val p = e.price?.toDoubleOrNull() ?: return@mapNotNull null
        val s = e.size?.toDoubleOrNull() ?: return@mapNotNull null
        if (p <= 0.0 || p >= 1.0 || s <= 0.0) null else p to s
    }
    return when (side) {
        OrderBookSide.Asks -> raw.sortedBy { it.first }.take(depth).reversed()
        OrderBookSide.Bids -> raw.sortedByDescending { it.first }.take(depth)
        OrderBookSide.Spread -> emptyList()
    }
}

fun orderBookBestAsk(book: BookResponse?): Double? =
    orderBookLevels(book, OrderBookSide.Asks, Int.MAX_VALUE).minOfOrNull { it.first }

fun orderBookBestBid(book: BookResponse?): Double? =
    orderBookLevels(book, OrderBookSide.Bids, Int.MAX_VALUE).maxOfOrNull { it.first }

fun orderBookSpread(book: BookResponse?): Double? {
    val ask = orderBookBestAsk(book) ?: return null
    val bid = orderBookBestBid(book) ?: return null
    return ask - bid
}

fun orderBookDepthFraction(level: Pair<Double, Double>, levels: List<Pair<Double, Double>>): Float {
    val max = levels.maxOfOrNull { it.second } ?: return 0f
    if (max <= 0.0) return 0f
    return (level.second / max).toFloat().coerceIn(0f, 1f)
}

fun orderBookState(book: BookResponse?, loading: Boolean, error: Boolean): OrderBookState = when {
    error -> OrderBookState.Error
    loading && book == null -> OrderBookState.Loading
    book == null -> OrderBookState.Empty
    orderBookLevels(book, OrderBookSide.Asks).isEmpty() &&
        orderBookLevels(book, OrderBookSide.Bids).isEmpty() -> OrderBookState.Empty
    else -> OrderBookState.Ready
}
