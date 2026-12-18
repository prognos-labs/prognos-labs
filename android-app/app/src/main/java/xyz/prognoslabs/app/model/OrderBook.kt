package xyz.prognoslabs.app.model

/** v1.1.57: one selected outcome order book, shared by crypto and sports. */
enum class OrderBookSide { Asks, Spread, Bids }

data class OrderBookOutcome(
    val label: String,
    val book: BookResponse?,
    val loading: Boolean = false,
    val error: Boolean = false
)

sealed interface OrderBookState {
    data object Loading : OrderBookState
    data object Empty : OrderBookState
    data object Error : OrderBookState
    data class Ready(val book: BookResponse) : OrderBookState
}

fun orderBookLevels(book: BookResponse?, side: OrderBookSide, depth: Int = 10): List<BookEntry> {
    if (book == null) return emptyList()
    val levels = when (side) {
        OrderBookSide.Asks -> book.asks.orEmpty().sortedBy { it.price?.toDoubleOrNull() ?: Double.MAX_VALUE }
        OrderBookSide.Bids -> book.bids.orEmpty().sortedByDescending { it.price?.toDoubleOrNull() ?: Double.MIN_VALUE }
        OrderBookSide.Spread -> emptyList()
    }
    val priced = levels.filter { (it.price?.toDoubleOrNull() ?: 0.0) > 0.0 }
    return if (side == OrderBookSide.Asks) priced.take(depth).reversed() else priced.take(depth)
}

fun orderBookBestAsk(book: BookResponse?): Double? =
    orderBookLevels(book, OrderBookSide.Asks, Int.MAX_VALUE).mapNotNull { it.price?.toDoubleOrNull() }.minOrNull()

fun orderBookBestBid(book: BookResponse?): Double? =
    orderBookLevels(book, OrderBookSide.Bids, 1).firstOrNull()?.price?.toDoubleOrNull()

fun orderBookSpread(book: BookResponse?): Double? {
    val ask = orderBookBestAsk(book) ?: return null
    val bid = orderBookBestBid(book) ?: return null
    return (ask - bid).takeIf { it >= 0.0 }
}

fun orderBookState(book: BookResponse?, loading: Boolean, error: Boolean = false): OrderBookState = when {
    error -> OrderBookState.Error
    loading && book == null -> OrderBookState.Loading
    book == null || (book.asks.isNullOrEmpty() && book.bids.isNullOrEmpty()) -> OrderBookState.Empty
    else -> OrderBookState.Ready(book)
}

fun orderBookDepthFraction(level: BookEntry, levels: List<BookEntry>): Float {
    val max = levels.mapNotNull { it.size?.toDoubleOrNull() }.maxOrNull() ?: return 0f
    val size = level.size?.toDoubleOrNull() ?: return 0f
    if (max <= 0.0) return 0f
    return (size / max).toFloat().coerceIn(0f, 1f)
}
