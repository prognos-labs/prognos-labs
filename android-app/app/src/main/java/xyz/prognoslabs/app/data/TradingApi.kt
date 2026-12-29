package xyz.prognoslabs.app.data

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.UUID

/**
 * Trading client. Every call goes through api.php on prognoslabs.xyz;
 * the app never talks to the trading service directly and never holds
 * its key. Session tokens come from the wallet link flow only.
 *
 * Contract (api.php, ?action= dispatch):
 * link_nonce (GET) -> {nonce} (single use, 10 minutes).
 * link_wallet (POST {address, message, signature}) -> {linked, address,
 *   session}. message is "Link this wallet to Prognos Labs\nNonce: <nonce>".
 * link_status (GET ?address=) -> {linked, address}.
 * session_status (GET ?address=, X-Prognos-Session header) -> {ok, address}
 *   when the session belongs to that wallet, 403 otherwise. Read-only,
 *   no broker call: this is how the app checks a session handed back in
 *   a redirect before storing it.
 * balance (GET ?address=, X-Prognos-Session header) -> the service reply
 *   passed through.
 * orders (GET ?address=, X-Prognos-Session header) -> the service reply
 *   passed through.
 * positions (GET ?address=, X-Prognos-Session header) -> the service
 *   reply passed through.
 * The session travels in the X-Prognos-Session header on every read, never
 * in the URL query string: a token in a URL ends up in server access logs.
 * place_order (POST {address, session, token_id, side, order_mode,
 *   order_type, total_cost}) -> the service reply passed through;
 *   order id is order_id or data.order_id. side BUY or SELL.
 * leaderboard (GET ?address= optional, X-Prognos-Session header when
 *   linked) -> {ok, day, updated_at, empty, winners, losers, me}.
 *   Each row: {rank, name, pnl, pnl_pct (may be null), tied, you}.
 *   me: {pnl, pnl_pct, rank (may be null), side, in_top} or null.
 *   The day is the Lagos calendar day; losers list the largest
 *   loss first; tied traders share a rank.
 * points (GET ?address=, X-Prognos-Session header) -> {ok,
 *   points_total, carry_usdt, to_go_usdt, traded_total,
 *   filled_trades, points_this_week, recent}. Money figures are
 *   decimal strings. recent rows: {market_title, side, amount,
 *   points_delta, at}. Points land on filled trades only: 1
 *   point for every $10 traded, part amounts carry over.
 * referral_status (GET ?address=, X-Prognos-Session header) ->
 *   {ok, code, link, clicks, registered, joined, traded,
 *   referred_volume, referral_points, recent}. Traded is a count of referrals who traded, not money. Recent rows carry a masked wallet field and are
 *   masked by the server. The app never unmasks them.
 * referral_click (POST {code}) -> {ok}. Counts one link open.
 * cancel_order (POST {address, session, order_id}) -> {ok,
 *   status}. Status canceled means done. Matched or already
 *   filled means it cannot be cancelled. Processing is
 *   polled with orders by order_id.
 * claims_available (GET ?address=, X-Prognos-Session header)
 *   -> {ok, total_claimable_amount, events}. Each event:
 *   {event_id, claimable_amount, status}. A 403 means the
 *   session is stale and the wallet must link again.
 * claim (POST {address, session, event_id}) -> {ok, status}.
 *   A processing status is polled until the event is gone
 *   or total_claimable_amount is 0.
 * fee_quote (POST {address, session, token_id, amount,
 *   market_id, side, require_full}) -> {ok, fee, price,
 *   shares, max_price, fillable_shares, fully_fillable,
 *   cost}. side is BUY and require_full asks for a quote
 *   that fills the whole amount or says it cannot.
 * profile_link (POST {address, auth_token}, X-Prognos-Session
 *   header) -> {ok, name}. Ties the signed-in account name to
 *   the linked wallet so the board can name the trader.
 *
 * Any 401 / 403 / unreachable reply means trading is locked: the UI
 * shows "Trading opens soon", never a raw error and never fake data.
 */

data class LinkNonceResponse(val nonce: String? = null)
data class LinkStatusResponse(val linked: Boolean? = null, val address: String? = null)
data class LinkWalletResponse(val linked: Boolean? = null, val address: String? = null, val session: String? = null)
data class LinkClaimResponse(val claimed: Boolean? = null, val linked: Boolean? = null, val address: String? = null, val session: String? = null)

interface TradingApi {
    @GET("api.php")
    suspend fun linkNonce(@Query("action") action: String = "link_nonce"): Response<LinkNonceResponse>

    @GET("api.php")
    suspend fun linkStatus(
        @Query("action") action: String = "link_status",
        @Query("address") address: String
    ): Response<LinkStatusResponse>

    @POST("api.php")
    suspend fun linkWallet(
        @Query("action") action: String = "link_wallet",
        @Body body: Map<String, String>
    ): Response<LinkWalletResponse>

    @POST("api.php")
    suspend fun linkClaim(
        @Query("action") action: String = "link_claim",
        @Body body: Map<String, String>
    ): Response<LinkClaimResponse>

    @GET("api.php")
    suspend fun registerStatus(
        @Query("action") action: String = "register_status",
        @Query("address") address: String,
        @Header("X-Prognos-Session") session: String
    ): Response<JsonObject>

    @GET("api.php")
    suspend fun registerMessage(
        @Query("action") action: String = "register_message",
        @Query("address") address: String,
        @Header("X-Prognos-Session") session: String
    ): Response<JsonObject>

    @POST("api.php")
    suspend fun registerSubmit(
        @Query("action") action: String = "register_submit",
        @Body body: Map<String, String>
    ): Response<JsonObject>

    @GET("api.php")
    suspend fun transferBalance(
        @Query("action") action: String = "transfer_balance",
        @Query("address") address: String,
        @Header("X-Prognos-Session") session: String
    ): Response<JsonObject>

    @POST("api.php")
    suspend fun transferToTrading(
        @Query("action") action: String = "transfer_to_trading",
        @Body body: Map<String, String>
    ): Response<JsonObject>

    @POST("api.php")
    suspend fun transferToVault(
        @Query("action") action: String = "transfer_to_vault",
        @Body body: Map<String, String>
    ): Response<JsonObject>

    @POST("api.php")
    suspend fun withdrawSign(
        @Query("action") action: String = "withdraw_sign",
        @Body body: Map<String, String>
    ): Response<JsonObject>

    @GET("api.php")
    suspend fun sessionStatus(
        @Query("action") action: String = "session_status",
        @Query("address") address: String,
        @Header("X-Prognos-Session") session: String
    ): Response<JsonObject>

    @GET("api.php")
    suspend fun balance(
        @Query("action") action: String = "balance",
        @Query("address") address: String,
        @Header("X-Prognos-Session") session: String
    ): Response<JsonObject>

    @GET("api.php")
    suspend fun orders(
        @Query("action") action: String = "orders",
        @Query("address") address: String,
        @Header("X-Prognos-Session") session: String,
        @Query("limit") limit: Int = 50
    ): Response<JsonObject>

    @GET("api.php")
    suspend fun positions(
        @Query("action") action: String = "positions",
        @Query("address") address: String,
        @Header("X-Prognos-Session") session: String,
        @Query("limit") limit: Int = 50
    ): Response<JsonObject>

    @POST("api.php")
    suspend fun placeOrder(
        @Query("action") action: String = "place_order",
        @Body body: Map<String, Any>
    ): Response<JsonObject>

    // v1.1.51: the Daily PnL board. The address and session are
    // optional: without them the board is public and no row is
    // marked as the reader. Retrofit omits null query and header
    // values, so one endpoint serves both cases.
    @GET("api.php")
    suspend fun leaderboard(
        @Query("action") action: String = "leaderboard",
        @Query("address") address: String? = null,
        @Header("X-Prognos-Session") session: String? = null
    ): Response<JsonObject>

    @GET("api.php")
    suspend fun points(
        @Query("action") action: String = "points",
        @Query("address") address: String,
        @Header("X-Prognos-Session") session: String
    ): Response<JsonObject>

    @GET("api.php")
    suspend fun referralStatus(
        @Query("action") action: String = "referral_status",
        @Query("address") address: String,
        @Header("X-Prognos-Session") session: String
    ): Response<JsonObject>

    @POST("api.php")
    suspend fun referralClick(
        @Query("action") action: String = "referral_click",
        @Body body: Map<String, String>
    ): Response<JsonObject>

    @POST("api.php")
    suspend fun cancelOrder(
        @Query("action") action: String = "cancel_order",
        @Body body: Map<String, String>
    ): Response<JsonObject>

    @GET("api.php")
    suspend fun claimsAvailable(
        @Query("action") action: String = "claims_available",
        @Query("address") address: String,
        @Header("X-Prognos-Session") session: String
    ): Response<JsonObject>

    @POST("api.php")
    suspend fun claim(
        @Query("action") action: String = "claim",
        @Header("X-Prognos-Session") session: String,
        @Body body: Map<String, String>
    ): Response<JsonObject>

    @POST("api.php")
    suspend fun feeQuote(
        @Query("action") action: String = "fee_quote",
        @Header("X-Prognos-Session") session: String,
        @Body body: Map<String, String>
    ): Response<JsonObject>

    @POST("api.php")
    suspend fun profileLink(
        @Query("action") action: String = "profile_link",
        @Header("X-Prognos-Session") session: String,
        @Body body: Map<String, String>
    ): Response<JsonObject>
}

fun createTradingApi(baseUrl: String = AppConfig.TRADING_BASE_URL): TradingApi {
    // v1.1.2: 8s connect / 10s read (was 20s / 30s). Same reason as
    // the market client: fail fast, let the cache cover the gap.
    // v1.1.52: the client comes from the shared pool in
    // HttpClients, with those timeouts and the certificate pins
    // carried over unchanged.
    val client = HttpClients.apiClient()
    val root = baseUrl.substringBeforeLast("/") + "/"
    return Retrofit.Builder()
        .baseUrl(root)
        .client(client)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(TradingApi::class.java)
}

/** Which side of a market the trade panel has picked. */
enum class TradeSide { UP, DOWN }

/**
 * The colour a side button shows. Buy Up is green, Buy Down is red,
 * and the colour stays on the side that was tapped until the other
 * side is tapped. Unselected sides show no colour.
 */
fun tradeSideColour(selected: TradeSide?, side: TradeSide): String {
    if (selected != side) return "none"
    return if (side == TradeSide.UP) "green" else "red"
}

/** Picking a side keeps it picked; the other side loses its colour. */
fun selectTradeSide(current: TradeSide?, tapped: TradeSide): TradeSide = tapped

/** Client-side order check. Returns a plain error, or null when fine. */
fun orderAmountError(amount: String): String? {
    val raw = amount.trim()
    if (raw.isEmpty()) return "Enter an amount."
    val v = raw.toDoubleOrNull() ?: return "Enter an amount in numbers only."
    // "NaN" and "Infinity" parse as doubles. Neither is an amount,
    // and NaN slips past a plain <= 0 check.
    if (!v.isFinite()) return "Enter an amount in numbers only."
    if (v <= 0) return "Enter an amount above zero."
    // The server amount check takes plain decimals only.
    if (!Regex("^\\d+(\\.\\d+)?$").matches(raw)) return "Enter an amount in numbers only."
    val decimals = raw.substringAfter(".", "").length
    if (raw.contains(".") && decimals > 6) return "Enter at most 6 decimal places."
    return null
}

/** The minimum buy, in USDT. Sells are exempt. */
const val MIN_BUY_USDT = 3.0
const val MIN_DEPOSIT_USDT = 3.0
const val MIN_QUOTE_SHARES = 6

/** v1.1.57: exact minimum counts. At a high quote price the whole-share
 * quote can cost under 3 USDT (3 USDT at 99c = 3 shares = 2.97 USDT);
 * the entered amount is what the minimum checks, not the quoted cost. */
/** Smallest entered amount that clears both the 3 USDT floor and the
 * 6-share quote minimum (limit_buy_min_shares) at [price]. At 99c that
 * is 6 x 0.99 = 5.94 USDT, so an exact 3 USDT is blocked there. */
fun minimumTradeAmount(price: Double? = null): Double {
    val byShares = if (price != null && price > 0.0 && price < 1.0) MIN_QUOTE_SHARES * price else 0.0
    val raw = maxOf(MIN_BUY_USDT, byShares)
    return kotlin.math.ceil(raw * 100.0 - 1e-9) / 100.0
}

fun formatUsdtAmount(amount: Double): String =
    String.format(java.util.Locale.US, "%.2f", amount).trimEnd('0').trimEnd('.')

fun tradeAmountMeetsMinimum(amountUsd: Double, price: Double? = null): Boolean =
    amountUsd >= minimumTradeAmount(price) - 1e-9

fun depositAmountError(amountUsd: Double?): String? = when {
    amountUsd == null || amountUsd.isNaN() -> "Enter a deposit amount."
    amountUsd < MIN_DEPOSIT_USDT - 1e-9 -> "Minimum deposit is 3 USDT."
    else -> null
}

/**
 * The full pre-trade amount check: shape, the 3 USDT minimum for
 * buys, and the trading balance when it is known. Runs before the
 * biometric prompt, so an amount that cannot trade never costs
 * the user a fingerprint. Close orders sell shares, so the
 * minimum and the balance check do not apply to them.
 */
fun orderAmountErrorForBalance(
    amount: String,
    tradingBalance: Double?,
    isClose: Boolean = false,
    price: Double? = null
): String? {
    orderAmountError(amount)?.let { return it }
    if (isClose) return null
    val v = amount.trim().toDouble()
    if (!tradeAmountMeetsMinimum(v, price)) return "Minimum trade is ${formatUsdtAmount(minimumTradeAmount(price))} USDT."
    if (tradingBalance != null && tradingBalance.isFinite() && v > tradingBalance) {
        return "That amount is above your trading balance."
    }
    return null
}

/**
 * One client order id per confirmed order intent. A retry of the
 * same intent (same market, token, side and amount) reuses the
 * id, so the server and broker dedupe it instead of placing a
 * second order after an ambiguous failure. Any change to the
 * intent, or [clear] after a definitive answer, starts a new id.
 */
class ClientOrderIds(
    private val newId: () -> String = { "prognos-" + UUID.randomUUID().toString() }
) {
    private var intentKey: String? = null
    private var currentId: String? = null

    fun idFor(key: String): String {
        if (intentKey != key || currentId == null) {
            intentKey = key
            currentId = newId()
        }
        return currentId!!
    }

    fun clear() {
        intentKey = null
        currentId = null
    }
}

/** Body for a market order: buy one side for a USDT amount. Both the
 *  Buy Up and the Buy Down buttons buy the chosen outcome's token
 *  (buying the Down token is the down bet), exactly as the website
 *  trade panel does: side is always BUY, order_mode MARKET. */
fun buildPlaceOrderBody(
    address: String,
    session: String,
    tokenId: String,
    // The outcome the user picked. Direction rides on the token
    // id (the caller passes the Up or Down token), so the wire
    // side is always BUY: buying the Down token is the down bet.
    outcomeSide: TradeSide,
    totalCost: String,
    clientOrderId: String? = null,
    marketId: String? = null
): Map<String, Any> {
    val body = mutableMapOf<String, Any>(
        "address" to address,
        "session" to session,
        "token_id" to tokenId,
        "side" to "BUY",
        "order_mode" to "MARKET",
        "order_type" to "GTC",
        "total_cost" to totalCost
    )
    if (!clientOrderId.isNullOrBlank()) body["client_order_id"] = clientOrderId
    // v1.1.56: sports orders carry the market id as well. The
    // server rechecks the token, market type, closed state,
    // book and end time for that market before it accepts.
    if (!marketId.isNullOrBlank()) body["market_id"] = marketId
    return body
}

/** Body for cancelling one open order. */
fun buildCancelOrderBody(
    address: String,
    session: String,
    orderId: String
): Map<String, String> = mapOf(
    "address" to address,
    "session" to session,
    "order_id" to orderId
)

/** Body for claiming one set of winnings. The server names it by event. */
fun buildClaimBody(
    address: String,
    session: String,
    eventId: String
): Map<String, String> = mapOf(
    "address" to address,
    "session" to session,
    "event_id" to eventId
)

/**
 * Body for a fee quote for one outcome and amount: a buy
 * that must fill in full.
 */
fun buildFeeQuoteBody(
    address: String,
    session: String,
    tokenId: String,
    amount: String,
    marketId: String? = null
): Map<String, String> {
    val body = mutableMapOf(
        "address" to address,
        "session" to session,
        "token_id" to tokenId,
        "amount" to amount,
        "side" to "BUY",
        "require_full" to "1"
    )
    if (!marketId.isNullOrBlank()) body["market_id"] = marketId
    return body
}

/** Body for counting one referral link open. */
fun buildReferralClickBody(code: String): Map<String, String> =
    mapOf("code" to code)

/** v1.1.33: body for closing a position: sells the position's own
 * token for its size (shares), at the market price. The server
 * accepts side SELL and forwards size to the broker. */
fun buildCloseOrderBody(
    address: String,
    session: String,
    tokenId: String,
    quantity: String,
    clientOrderId: String? = null
): Map<String, Any> {
    val body = mutableMapOf<String, Any>(
        "address" to address,
        "session" to session,
        "token_id" to tokenId,
        "side" to "SELL",
        "order_mode" to "MARKET",
        "order_type" to "GTC",
        "size" to quantity
    )
    if (!clientOrderId.isNullOrBlank()) body["client_order_id"] = clientOrderId
    return body
}

/** One open position, read leniently: the service reply shape is not fixed. */
data class PositionItem(
    val label: String,
    val detail: String,
    val quantity: String?,
    /** v1.1.33: the token this position holds, so the voice can sell it. */
    val tokenId: String? = null,
    /** The outcome name as the server sent it, for the formatted row. */
    val outcome: String? = null,
    /** The average price as the server sent it, for the formatted row. */
    val averagePrice: String? = null
)

data class OrderItem(
    val label: String,
    val detail: String,
    val side: String? = null,
    val tokenId: String? = null,
    val status: String? = null,
    val price: String? = null,
    val size: String? = null,
    val orderId: String? = null,
    val title: String? = null
)

/** True when an order status means the order is still open. */
fun isOpenOrderStatus(status: String?): Boolean =
    status?.trim()?.lowercase() in setOf(
        "open", "pending", "live", "active", "working",
        "unfilled", "partial", "partially_filled"
    )

/**
 * A short order reference for user messages, e.g. "Ref ...a91f".
 * The full order id stays in history; messages never carry it raw.
 */
fun shortOrderRef(orderId: String?): String? {
    val id = orderId?.trim().orEmpty()
    if (id.isEmpty()) return null
    return "Ref ..." + id.takeLast(4)
}

/** A plain title for a notification kind, never the raw server word. */
fun notificationKindTitle(kind: String?): String {
    val k = kind?.trim()?.lowercase().orEmpty()
    return when {
        k.contains("price") || k.contains("move") -> "Price move"
        k.contains("clos") || k.contains("end") -> "Market closing"
        k.contains("resol") || k.contains("settl") -> "Market settled"
        k.contains("vol") -> "Volume spike"
        k.contains("news") -> "News alert"
        else -> "Alert"
    }
}

fun jsonString(obj: JsonObject, vararg keys: String): String? {
    for (k in keys) {
        val el = obj.get(k) ?: continue
        if (el.isJsonPrimitive) {
            val s = el.asString.trim()
            if (s.isNotEmpty()) return s
        }
    }
    return null
}

fun jsonNumber(obj: JsonObject, vararg keys: String): Double? {
    for (k in keys) {
        val el = obj.get(k) ?: continue
        if (el.isJsonPrimitive) {
            try {
                val v = el.asDouble
                if (v.isFinite()) return v
            } catch (e: Exception) {
            }
        }
    }
    return null
}

/** Finds the first list of objects under any of the usual wrapper keys. */
fun jsonObjectList(root: JsonObject, vararg keys: String): List<JsonObject> {
    for (k in keys) {
        val el = root.get(k) ?: continue
        if (el.isJsonArray) {
            return el.asJsonArray.filter { it.isJsonObject }.map { it.asJsonObject }
        }
    }
    return emptyList()
}

/** Balance in USDT from a passed-through balance reply, or null. */
fun balanceFromJson(root: JsonObject?): Double? {
    if (root == null) return null
    val direct = jsonNumber(root, "available", "available_balance", "balance", "total", "usdt", "amount")
    if (direct != null) return direct
    val data = root.get("data")
    if (data != null && data.isJsonObject) {
        return jsonNumber(data.asJsonObject, "available", "available_balance", "balance", "total", "usdt", "amount")
    }
    return null
}

/** Trading and Vault balances in USDT from a balance reply. */
data class Balances(val trading: Double?, val vault: Double?)

/**
 * Balances from a passed-through balance reply. The trading balance is
 * what buys spend; the Vault balance is what deposits credit and
 * withdrawals pay from. The reply's available figure is the Vault
 * balance, kept for older app versions, so it stands in for the Vault
 * figure when vault_balance is absent. Either may be null when the
 * reply lacks it.
 */
fun balancesFromJson(root: JsonObject?): Balances {
    if (root == null) return Balances(null, null)
    val data = root.get("data")?.takeIf { it.isJsonObject }?.asJsonObject
    val trading = (if (data != null) jsonNumber(data, "trading_balance", "spot_usdt_balance") else null)
        ?: jsonNumber(root, "trading_balance", "spot_usdt_balance")
    val vault = (if (data != null) jsonNumber(data, "vault_balance") else null)
        ?: jsonNumber(root, "vault_balance")
        ?: balanceFromJson(root)
    return Balances(trading, vault)
}

fun positionsFromJson(root: JsonObject?): List<PositionItem> {
    if (root == null) return emptyList()
    val items = jsonObjectList(root, "positions", "data", "items")
    return items.map { p ->
        val qty = jsonString(p, "quantity", "size")
        val tok = jsonString(p, "token_id", "tokenId") ?: ""
        val out = jsonString(p, "outcome", "outcome_label") ?: ""
        val avg = jsonString(p, "average_price", "avg_price")
        val ev = jsonString(p, "event_id", "condition_id") ?: ""
        val label = if (out.isNotEmpty()) "$out · ${qty ?: ""}".trim().trimEnd('·').trim() else tok
        val detail = listOf(ev, avg?.let { "AVG $it" }).filterNotNull().filter { it.isNotEmpty() }.joinToString(" · ")
        PositionItem(label = label.ifBlank { tok.ifBlank { "Position" } }, detail = detail, quantity = qty, tokenId = tok.ifBlank { null }, outcome = out.ifBlank { null }, averagePrice = avg)
    }
}

fun ordersFromJson(root: JsonObject?): List<OrderItem> {
    if (root == null) return emptyList()
    val items = jsonObjectList(root, "orders", "data", "items")
    return items.map { o ->
        val side = jsonString(o, "side") ?: ""
        val tok = jsonString(o, "token_id", "tokenId") ?: ""
        val status = jsonString(o, "status") ?: ""
        val price = jsonString(o, "price")
        val size = jsonString(o, "size", "quantity")
        val title = jsonString(o, "market_title", "title", "question", "outcome")
        OrderItem(
            label = title ?: listOf(side, tok).filter { it.isNotEmpty() }
                .joinToString(" · ").ifBlank { "Order" },
            detail = listOf(
                side.ifBlank { null }, status.ifBlank { null },
                price?.let { "at $it" }, size?.let { "size $it" }
            ).filterNotNull().filter { it.isNotEmpty() }.joinToString(" · "),
            side = side.ifBlank { null },
            tokenId = tok.ifBlank { null },
            status = status.ifBlank { null },
            price = price,
            size = size,
            orderId = jsonString(o, "order_id", "id"),
            title = title
        )
    }
}

fun orderIdFromJson(root: JsonObject?): String? {
    if (root == null) return null
    val direct = jsonString(root, "order_id")
    if (direct != null) return direct
    val data = root.get("data")
    if (data != null && data.isJsonObject) return jsonString(data.asJsonObject, "order_id")
    return null
}

/** The filled size in an order reply, or null when the reply
 * carries no filled figure. Only explicit filled keys count: a
 * plain size field is the requested size, not a fill. */
fun filledSizeFromJson(root: JsonObject?): Double? {
    if (root == null) return null
    val keys = arrayOf(
        "filled_size", "filled_quantity", "executed_size",
        "deal_size", "filled_amount", "filled"
    )
    jsonNumber(root, *keys)?.let { return it }
    val data = root.get("data")
    if (data != null && data.isJsonObject) return jsonNumber(data.asJsonObject, *keys)
    return null
}

/** The order status in a reply, or null when it carries none. */
fun orderStatusFromJson(root: JsonObject?): String? {
    if (root == null) return null
    jsonString(root, "status")?.let { return it }
    val data = root.get("data")
    if (data != null && data.isJsonObject) return jsonString(data.asJsonObject, "status")
    return null
}

/**
 * What one order call proved. [ambiguous] is true when the order
 * may or may not exist (a network failure, or a 2xx reply with no
 * recognised order id): the same client order id must be reused
 * on retry so the retry cannot place a second order.
 */
data class OrderResult(
    val orderId: String?,
    val error: String?,
    val filledSize: Double? = null,
    val status: String? = null,
    val ambiguous: Boolean = false
)

/** How an accepted order ended, for the words shown to the user. */
enum class OrderFillOutcome { FILLED, PARTIAL, NO_FILL, ACCEPTED_UNCONFIRMED, FAILED }

/**
 * Reads an order reply strictly. A 2xx body with an error field,
 * or with no recognised order id, is a failure, never a placed
 * order: the server passes the broker reply through, so an
 * unrecognised success shape must not read as success.
 */
fun orderResultFromJson(root: JsonObject?): OrderResult {
    if (root == null) {
        return OrderResult(
            null,
            "The order could not be confirmed. Check your positions before trying again.",
            ambiguous = true
        )
    }
    val serverError = jsonString(root, "error")
    if (!serverError.isNullOrBlank()) return OrderResult(null, serverError)
    val id = orderIdFromJson(root)
    if (id.isNullOrBlank()) {
        return OrderResult(
            null,
            "The order could not be confirmed. Check your positions before trying again.",
            ambiguous = true
        )
    }
    return OrderResult(
        orderId = id,
        error = null,
        filledSize = filledSizeFromJson(root),
        status = orderStatusFromJson(root)
    )
}

/** The fill outcome an order result proves, before any position
 * polling. A zero filled size, or a cancelled status with no
 * fill, is a plain no-fill: fill-and-kill orders can fill
 * nothing at the current price. */
fun orderFillOutcome(result: OrderResult): OrderFillOutcome {
    if (result.error != null || result.orderId.isNullOrBlank()) return OrderFillOutcome.FAILED
    val status = result.status?.trim()?.lowercase()
    val filled = result.filledSize
    if (filled != null) {
        if (filled <= 0.0) return OrderFillOutcome.NO_FILL
        return if (status in setOf("cancelled", "canceled", "expired", "partial", "partially_filled")) {
            OrderFillOutcome.PARTIAL
        } else OrderFillOutcome.FILLED
    }
    return when (status) {
        "filled", "executed", "complete", "completed", "success" -> OrderFillOutcome.FILLED
        "cancelled", "canceled", "rejected", "expired", "failed" -> OrderFillOutcome.NO_FILL
        else -> OrderFillOutcome.ACCEPTED_UNCONFIRMED
    }
}

/**
 * One row of the Daily PnL board. [pnlPct] is null when the
 * server cannot state a percentage (for example no starting
 * balance to measure against); the row then shows the money
 * figure only. [tied] marks a shared rank; [you] marks the
 * signed-in trader's own row.
 */
data class BoardRow(
    val rank: Int,
    val name: String,
    val pnl: Double,
    val pnlPct: Double?,
    val tied: Boolean,
    val you: Boolean
)

/** The reader's own standing on the board, when the server knows it. */
data class BoardMe(
    val pnl: Double,
    val pnlPct: Double?,
    val rank: Int?,
    val side: String?,
    val inTop: Boolean
)

/** The Daily PnL board for one Lagos day. */
data class LeaderboardData(
    val day: String?,
    val updatedAtEpochSec: Long?,
    val empty: Boolean,
    val winners: List<BoardRow>,
    val losers: List<BoardRow>,
    val me: BoardMe?
)

/** One filled trade that earned points, newest first. */
data class RecentPoint(
    val marketTitle: String,
    val side: String?,
    val amount: String,
    val pointsDelta: Int,
    val atEpochSec: Long?
)

/** Prognos Points for one wallet. Money figures stay decimal
 * strings, exactly as the server sent them, so no rounding
 * creeps in between the server figure and the screen. */
data class PointsData(
    val pointsTotal: Int,
    val carryUsdt: String,
    val toGoUsdt: String,
    val tradedTotal: String,
    val filledTrades: Int,
    val pointsThisWeek: Int,
    val recent: List<RecentPoint>,
    val ownPoints: Int = 0,
    val referralPoints: Int = 0
)

/** Referral link and stats for one linked wallet. Recent rows
 * arrive masked from the server and stay masked on screen. */
data class ReferralData(
    val code: String,
    val link: String,
    val clicks: Int,
    val registered: Int,
    val joined: Int,
    val traded: Int,
    val referredVolume: String,
    val referralPoints: Int,
    val recent: List<String>
)

/** One set of winnings that may be claimable. */
data class ClaimItem(
    val id: String,
    val title: String,
    val amount: String,
    val status: String? = null
) {
    val claimable: Boolean
        get() = status.isNullOrBlank() || status.trim().lowercase() in
            setOf("available", "claimable", "ready", "unclaimed")
}

/** What a cancel or claim call proved, in plain words. */
data class MoneyActionResult(
    val ok: Boolean,
    val message: String,
    val status: String? = null
)

/** A referral code is short and uses safe characters only. */
fun cleanReferralCode(raw: String?): String? {
    val code = raw?.trim().orEmpty()
    return code.takeIf { Regex("^[A-Za-z0-9_-]{3,64}$").matches(it) }
}

/** The ref code in a Prognos Labs link, or null. */
fun referralCodeFromUrl(url: String?): String? {
    if (url.isNullOrBlank()) return null
    val query = url.substringAfter("?", "").substringBefore("#")
    for (part in query.split("&")) {
        val kv = part.split("=", limit = 2)
        if (kv.size == 2 && kv[0].equals("ref", ignoreCase = true)) {
            val decoded = try {
                java.net.URLDecoder.decode(kv[1], "UTF-8")
            } catch (e: Exception) {
                kv[1]
            }
            return cleanReferralCode(decoded)
        }
    }
    return null
}

/** The share link: the server link when it sent one. */
fun referralShareLink(code: String, link: String?): String =
    link?.trim()?.takeIf { it.isNotEmpty() }
        ?: "https://prognoslabs.xyz/?ref=" + code

/** What profile_link proved: the account name now tied to the
 * wallet, and the account creation time when the server sends it. */
data class ProfileLinkData(
    val name: String?,
    val createdAtEpochSec: Long?
)

private fun jsonBoolean(obj: JsonObject, vararg keys: String): Boolean? {
    for (k in keys) {
        val el = obj.get(k) ?: continue
        if (el.isJsonPrimitive && el.asJsonPrimitive.isBoolean) return el.asBoolean
    }
    return null
}

private fun boardRowFromJson(o: JsonObject): BoardRow? {
    val pnl = jsonNumber(o, "pnl") ?: return null
    return BoardRow(
        rank = jsonNumber(o, "rank")?.toInt() ?: 0,
        name = jsonString(o, "name") ?: "",
        pnl = pnl,
        // A JSON null percentage reads as no percentage: the row
        // shows the money figure only, never a made-up percent.
        pnlPct = jsonNumber(o, "pnl_pct"),
        tied = jsonBoolean(o, "tied") == true,
        you = jsonBoolean(o, "you") == true
    )
}

/**
 * The Daily PnL board from a leaderboard reply, or null when the
 * reply is missing or not ok. Rows with no money figure are
 * dropped rather than shown with a guessed figure. The server
 * orders both tables; the app keeps that order.
 */
fun leaderboardFromJson(root: JsonObject?): LeaderboardData? {
    if (root == null) return null
    if (jsonBoolean(root, "ok") == false) return null
    val winners = jsonObjectList(root, "winners").mapNotNull { boardRowFromJson(it) }
    val losers = jsonObjectList(root, "losers").mapNotNull { boardRowFromJson(it) }
    val meObj = root.get("me")?.takeIf { it.isJsonObject }?.asJsonObject
    val me = meObj?.let {
        val pnl = jsonNumber(it, "pnl") ?: return@let null
        BoardMe(
            pnl = pnl,
            pnlPct = jsonNumber(it, "pnl_pct"),
            rank = jsonNumber(it, "rank")?.toInt(),
            side = jsonString(it, "side"),
            inTop = jsonBoolean(it, "in_top") == true
        )
    }
    return LeaderboardData(
        day = jsonString(root, "day"),
        updatedAtEpochSec = jsonNumber(root, "updated_at")?.toLong(),
        empty = jsonBoolean(root, "empty") == true || (winners.isEmpty() && losers.isEmpty()),
        winners = winners,
        losers = losers,
        me = me
    )
}

/** A money figure as a decimal string, from a string or a number. */
private fun moneyString(obj: JsonObject, vararg keys: String): String {
    jsonString(obj, *keys)?.let { return it }
    val n = jsonNumber(obj, *keys) ?: return "0.00"
    return String.format(java.util.Locale.US, "%.2f", n)
}

/** Prognos Points from a points reply, or null when missing or not ok. */
fun pointsFromJson(root: JsonObject?): PointsData? {
    if (root == null) return null
    if (jsonBoolean(root, "ok") == false) return null
    val recent = jsonObjectList(root, "recent").map { r ->
        RecentPoint(
            marketTitle = jsonString(r, "market_title", "title") ?: "Market",
            side = jsonString(r, "side"),
            amount = moneyString(r, "amount"),
            pointsDelta = jsonNumber(r, "points_delta")?.toInt() ?: 0,
            atEpochSec = jsonNumber(r, "at")?.toLong()
        )
    }
    val ownPoints = jsonNumber(root, "own_points")?.toInt() ?: 0
    val referralPoints = jsonNumber(root, "referral_points")?.toInt() ?: 0
    return PointsData(
        pointsTotal = jsonNumber(root, "points_total")?.toInt()
            ?: (ownPoints + referralPoints),
        carryUsdt = moneyString(root, "carry_usdt"),
        toGoUsdt = moneyString(root, "to_go_usdt"),
        tradedTotal = moneyString(root, "traded_total"),
        filledTrades = jsonNumber(root, "filled_trades")?.toInt() ?: 0,
        pointsThisWeek = jsonNumber(root, "points_this_week")?.toInt() ?: 0,
        recent = recent,
        ownPoints = ownPoints,
        referralPoints = referralPoints
    )
}

/** Referral stats from a referral_status reply, or null. */
fun referralFromJson(root: JsonObject?): ReferralData? {
    if (root == null) return null
    if (jsonBoolean(root, "ok") == false) return null
    val data = root.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root
    val code = cleanReferralCode(jsonString(data, "code", "referral_code")) ?: return null
    val recentRaw = data.get("recent")
    val recent = if (recentRaw != null && recentRaw.isJsonArray) {
        recentRaw.asJsonArray.mapNotNull { item ->
            when {
                item.isJsonPrimitive -> item.asString.trim().takeIf { it.isNotEmpty() }
                item.isJsonObject -> {
                    val row = item.asJsonObject
                    val who = jsonString(row, "wallet", "masked_wallet", "wallet_masked", "masked", "name", "address", "label")
                    val detail = listOfNotNull(
                        jsonString(row, "status"),
                        if (jsonBoolean(row, "traded") == true) "traded" else null,
                        moneyString(row, "volume", "referred_volume", "traded_volume")
                            .takeIf { it != "0" }
                            ?.let { "volume " + it + " USDT" },
                        jsonNumber(row, "points", "referral_points")
                            ?.let { it.toInt().toString() + " pts" }
                    ).joinToString(" · ")
                    listOfNotNull(who, detail.takeIf { it.isNotEmpty() })
                        .joinToString(" · ").takeIf { it.isNotEmpty() }
                }
                else -> null
            }
        }
    } else emptyList()
    return ReferralData(
        code = code,
        link = referralShareLink(code, jsonString(data, "link", "referral_link", "url")),
        clicks = jsonNumber(data, "clicks", "link_opens", "opens")?.toInt() ?: 0,
        registered = jsonNumber(data, "registered", "signups")?.toInt() ?: 0,
        joined = jsonNumber(data, "joined", "linked_wallets", "linked")?.toInt() ?: 0,
        traded = jsonNumber(data, "traded", "traded_count", "referrals_traded", "traded_referrals")?.toInt() ?: 0,
        referredVolume = moneyString(data, "referred_volume", "volume"),
        referralPoints = jsonNumber(data, "referral_points", "points")?.toInt() ?: 0,
        recent = recent
    )
}

/** Claimable winnings reply: the events and the total still to claim. */
data class ClaimsData(
    val claims: List<ClaimItem>,
    val totalClaimableAmount: String,
    val sessionExpired: Boolean = false
) {
    /** True when nothing is left to claim. */
    val settled: Boolean
        get() = claims.isEmpty() || (totalClaimableAmount.toDoubleOrNull() ?: 0.0) <= 0.0
}

/**
 * Parses a claims_available reply in its live shape: an events
 * list, each with event_id and claimable_amount, plus
 * total_claimable_amount. Older list names still parse.
 */
fun claimsDataFromJson(root: JsonObject?): ClaimsData {
    if (root == null) return ClaimsData(emptyList(), "0")
    if (jsonBoolean(root, "ok") == false) return ClaimsData(emptyList(), "0")
    val data = root.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root
    val items = jsonObjectList(data, "events", "claims", "items")
    val claims = items.mapNotNull { row ->
        val id = jsonString(row, "event_id", "claim_id", "id") ?: return@mapNotNull null
        ClaimItem(
            id = id,
            title = jsonString(row, "event_title", "market_title", "title", "question", "outcome", "name")
                ?: "Winnings",
            amount = moneyString(row, "claimable_amount", "amount", "payout", "value"),
            status = jsonString(row, "status")
        )
    }
    val total = moneyString(data, "total_claimable_amount", "total_amount", "total")
    val totalText = if (total == "0" && claims.isNotEmpty()) {
        val sum = claims.sumOf { it.amount.toDoubleOrNull() ?: 0.0 }
        String.format(java.util.Locale.US, "%.2f", sum)
    } else total
    return ClaimsData(claims, totalText)
}

/** Claimable winnings from a claims_available reply. */
fun claimsFromJson(root: JsonObject?): List<ClaimItem> = claimsDataFromJson(root).claims

/** Fee quote for one sports order, in the live reply shape. */
data class FeeQuote(
    val fee: String,
    val price: String,
    val shares: String,
    val maxPrice: String,
    val fillableShares: String,
    val cost: String = "",
    val fullyFillable: Boolean? = null
) {
    /**
     * True when the quote fills in full: the server says so
     * (or, on older replies, the fillable shares cover the
     * quoted shares) and any cost it names is real.
     */
    val fillable: Boolean
        get() {
            val want = shares.toDoubleOrNull() ?: return false
            if (want <= 0.0) return false
            val full = fullyFillable == true
            if (!full) return false
            if (cost.isBlank()) return false; if (cost.isNotBlank()) {
                val paid = cost.toDoubleOrNull() ?: return false
                if (paid <= 0.0) return false
            }
            return true
        }
}

/**
 * Parses a fee_quote reply: fee, price, shares, max_price,
 * fillable_shares, fully_fillable and cost. Null when the
 * reply carries no quote.
 */
fun feeQuoteFromJson(root: JsonObject?): FeeQuote? {
    if (root == null) return null
    if (jsonBoolean(root, "ok") == false) return null
    val data = root.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root
    val quote = FeeQuote(
        fee = moneyString(data, "fee"),
        price = moneyString(data, "price"),
        shares = moneyString(data, "shares"),
        maxPrice = moneyString(data, "max_price"),
        fillableShares = moneyString(data, "fillable_shares"),
        cost = jsonString(data, "fillable_cost") ?: jsonString(data, "cost")
            ?: (jsonNumber(data, "fillable_cost") ?: jsonNumber(data, "cost"))?.let {
                String.format(java.util.Locale.US, "%.2f", it)
            } ?: "",
        fullyFillable = jsonBoolean(data, "fully_fillable")
    )
    if ((quote.shares.toDoubleOrNull() ?: 0.0) <= 0.0) return null
    if ((quote.price.toDoubleOrNull() ?: 0.0) <= 0.0) return null
    return quote
}

/** Plain words for a session the server no longer accepts. */
const val SESSION_EXPIRED_MESSAGE = "Your session has expired. Link your wallet again."

/**
 * Reads a cancel_order reply. Canceled is success. Matched or
 * already filled is a failure. Processing means keep checking.
 */
fun cancelResultFromJson(root: JsonObject?): MoneyActionResult {
    if (root == null) {
        return MoneyActionResult(false, "The order could not be cancelled. Try again.")
    }
    val status = jsonString(root, "status")?.trim()?.lowercase()
    val error = jsonString(root, "error", "message")
    val filledText = (error ?: "").lowercase()
    return when {
        status in setOf("canceled", "cancelled") ->
            MoneyActionResult(true, "Order cancelled.", status)
        status in setOf("matched", "filled", "already_filled") ||
            "filled" in filledText || "matched" in filledText ->
            MoneyActionResult(
                false,
                "This order already filled. It cannot be cancelled.",
                status
            )
        status in setOf("processing", "pending", "cancelling", "canceling") ->
            MoneyActionResult(true, "Cancelling your order.", "processing")
        status in setOf("failed", "failure", "error", "rejected", "denied") ->
            MoneyActionResult(false, "The order could not be cancelled. Try again.", status)
        jsonBoolean(root, "ok") == false || error != null ->
            MoneyActionResult(false, "The order could not be cancelled. Try again.", status)
        else -> MoneyActionResult(true, "Order cancelled.", status)
    }
}

/** Reads a claim reply. Processing means keep checking. */
fun claimResultFromJson(root: JsonObject?): MoneyActionResult {
    if (root == null) {
        return MoneyActionResult(false, "The claim could not be sent. Try again.")
    }
    val status = jsonString(root, "status")?.trim()?.lowercase()
    return when {
        status in setOf("processing", "pending", "claiming") ->
            MoneyActionResult(true, "Claim is processing.", "processing")
        status in setOf("claimed", "paid", "complete", "completed", "done") ->
            MoneyActionResult(true, "Winnings claimed.", status)
        jsonBoolean(root, "ok") == false ->
            MoneyActionResult(false, "The claim could not be sent. Try again.", status)
        else -> MoneyActionResult(true, "Claim is processing.", "processing")
    }
}

/** Reads a cancel or claim reply strictly. A reply with an
 * error, or ok false, is a failure in plain words. */
fun moneyActionFromJson(root: JsonObject?, successMessage: String): MoneyActionResult {
    if (root == null) {
        return MoneyActionResult(
            false,
            "That could not be confirmed. Check again in a moment."
        )
    }
    val status = jsonString(root, "status")
        ?: root.get("data")?.takeIf { it.isJsonObject }
            ?.let { jsonString(it.asJsonObject, "status") }
    val error = jsonString(root, "error", "message")
    if (jsonBoolean(root, "ok") == false || !jsonString(root, "error").isNullOrBlank()) {
        return MoneyActionResult(
            false,
            error?.takeIf { it.isNotBlank() }
                ?: "That did not go through. Try again in a moment.",
            status
        )
    }
    return MoneyActionResult(true, successMessage, status)
}

/** The profile_link result, or null when missing or not ok. */
fun profileLinkFromJson(root: JsonObject?): ProfileLinkData? {
    if (root == null) return null
    if (jsonBoolean(root, "ok") == false) return null
    val created = jsonNumber(root, "created_at")?.toLong()
        ?: parseCreatedAt(jsonString(root, "created_at"))
    return ProfileLinkData(name = jsonString(root, "name"), createdAtEpochSec = created)
}

/**
 * The board handle for a trader name: "@" plus the name in
 * lowercase letters and numbers only, at most 15 characters.
 * A name with nothing usable reads "@trader".
 */
fun handleForName(name: String?): String {
    val slug = (name ?: "").lowercase().filter { it in 'a'..'z' || it in '0'..'9' }.take(15)
    return "@" + slug.ifBlank { "trader" }
}

/**
 * The board label for a server display name. The server sends
 * account names as entered, so a spaced name shows as given
 * and a single-token name gains the @ prefix. The website
 * renders the same rule, so both boards read identically.
 */
fun boardDisplayName(name: String?): String {
    val clean = (name ?: "").trim().replace(Regex("\\s+"), " ")
    if (clean.isEmpty()) return "@trader"
    if (clean.startsWith("@") || clean.contains(" ")) return clean
    return "@" + clean
}

/** The avatar letter for a trader name: its first usable letter. */
fun avatarInitialForName(name: String?): String {
    val slug = (name ?: "").filter { it.isLetterOrDigit() }
    return slug.take(1).uppercase().ifBlank { "T" }
}

/**
 * Which pastel the avatar circle wears. Deterministic from the
 * name, so the same trader keeps the same colour on every
 * screen and every refresh. The palette itself lives with the
 * design tokens; this only picks the slot.
 */
fun avatarPastelIndex(name: String?, paletteSize: Int): Int {
    if (paletteSize <= 0) return 0
    val key = handleForName(name)
    var hash = 0
    for (ch in key) hash = hash * 31 + ch.code
    return ((hash % paletteSize) + paletteSize) % paletteSize
}

/** A PnL money figure with its sign: "+$84.20", "-$52.30", "$0.00". */
fun formatPnl(pnl: Double): String {
    val abs = String.format(java.util.Locale.US, "%,.2f", kotlin.math.abs(pnl))
    return when {
        pnl > 0 -> "+$" + abs
        pnl < 0 -> "-$" + abs
        else -> "$" + abs
    }
}

/** A PnL percentage with its sign, or empty when the server sent none. */
fun formatPnlPct(pnlPct: Double?): String {
    if (pnlPct == null || !pnlPct.isFinite()) return ""
    val sign = if (pnlPct < 0) "-" else "+"
    return sign + String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(pnlPct)) + "%"
}

/**
 * The quiet own-standing line under the tables, shown only when
 * the reader has a rank but is outside the top rows. Null hides
 * the line: in the top rows the highlighted row already says it,
 * and with no rank there is nothing true to say.
 */
fun ownStandingText(me: BoardMe?): String? {
    if (me == null || me.inTop) return null
    val rank = me.rank ?: return null
    val pct = formatPnlPct(me.pnlPct)
    val pctPart = if (pct.isEmpty()) "" else " ($pct)"
    return "Your day: " + formatPnl(me.pnl) + pctPart + " · Rank " + rank
}

/** "1 pt" for one point, "2 pts" otherwise, with the plus the
 * recent list shows: "+1 pt", "+2 pts". */
fun pointsDeltaText(delta: Int): String =
    (if (delta >= 0) "+" else "") + delta + if (delta == 1 || delta == -1) " pt" else " pts"

/** The points total with its word: "1 point", "128 points". */
fun pointsTotalText(total: Int): String =
    total.toString() + if (total == 1) " point" else " points"

/**
 * A whole-dollar figure for the points card: "$4" for "4.00",
 * "$1,284" for "1284.00", "$4.50" when cents matter. The card
 * speaks in whole dollars wherever the server figure is whole.
 */
fun fmtUsdWhole(amount: String): String {
    val v = amount.trim().toDoubleOrNull() ?: return "$0"
    if (!v.isFinite()) return "$0"
    return if (v == kotlin.math.floor(v)) {
        "$" + String.format(java.util.Locale.US, "%,.0f", v)
    } else {
        "$" + String.format(java.util.Locale.US, "%,.2f", v)
    }
}

/**
 * How far the carry is towards the next point, 0 to 1, for the
 * progress bar. The next point needs carry plus to-go; a to-go
 * of zero means the bar is full.
 */
fun pointsProgressFraction(carryUsdt: String, toGoUsdt: String): Float {
    val carry = carryUsdt.trim().toDoubleOrNull() ?: return 0f
    val toGo = toGoUsdt.trim().toDoubleOrNull() ?: return 0f
    if (!carry.isFinite() || !toGo.isFinite()) return 0f
    if (toGo <= 0.0) return 1f
    if (carry <= 0.0) return 0f
    return (carry / (carry + toGo)).toFloat().coerceIn(0f, 1f)
}

/** The asset code a market title names, for its logo. Null when
 * the title names no known asset; the row then shows a letter. */
fun assetCodeForMarketTitle(title: String): String? {
    val t = title.lowercase()
    return when {
        "bitcoin" in t || t.contains("btc") -> "BTC"
        "ethereum" in t || t.contains("eth") -> "ETH"
        "solana" in t || t.contains("sol") -> "SOL"
        "xrp" in t || "ripple" in t -> "XRP"
        "dogecoin" in t || "doge" in t -> "DOGE"
        "bnb" in t -> "BNB"
        "hype" in t || "hyperliquid" in t -> "HYPE"
        "zcash" in t || "zec" in t -> "ZEC"
        else -> null
    }
}

/** The board day runs on Lagos time; every board and points
 * time on screen is read in that zone. */
val LAGOS_ZONE: java.time.ZoneId = java.time.ZoneId.of("Africa/Lagos")

/** "Updated 12:41" for the board header, in Lagos time. */
fun boardUpdatedText(updatedAtEpochSec: Long?): String? {
    if (updatedAtEpochSec == null) return null
    val time = java.time.Instant.ofEpochSecond(updatedAtEpochSec)
        .atZone(LAGOS_ZONE).toLocalTime()
    return "Updated " + String.format(java.util.Locale.US, "%02d:%02d", time.hour, time.minute)
}

/** "7 Dec, 11:58" for a recent points row, in Lagos time. */
fun recentPointDateText(atEpochSec: Long?): String {
    if (atEpochSec == null) return ""
    val dt = java.time.Instant.ofEpochSecond(atEpochSec).atZone(LAGOS_ZONE)
    val month = dt.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.UK)
    return dt.dayOfMonth.toString() + " " + month + ", " +
        String.format(java.util.Locale.US, "%02d:%02d", dt.hour, dt.minute)
}

/** "Trading since December 2026" for the profile header, or
 * null when the account creation time is unknown. */
fun tradingSinceText(createdAtEpochSec: Long?): String? {
    if (createdAtEpochSec == null || createdAtEpochSec <= 0) return null
    val dt = java.time.Instant.ofEpochSecond(createdAtEpochSec).atZone(LAGOS_ZONE)
    val month = dt.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.UK)
    return "Trading since " + month + " " + dt.year
}

/**
 * Trading availability, decided from what the server actually said.
 * Unreachable covers a dead server, a lock page (401/403) and any
 * 5xx: the app cannot tell those apart and must not guess.
 */
sealed class TradingState {
    /** api.php cannot be reached, or it answered 401/403/5xx.
     * knownAddress is the wallet already linked on this device,
     * so one failed check never erases a linked identity. */
    data class Unreachable(val knownAddress: String? = null) : TradingState()

    /** Reachable, but no wallet is linked on this device yet. */
    object NotLinked : TradingState()

    /** Wallet linked, but the app holds no trading session for it. */
    data class Linked(val address: String) : TradingState()

    /** Linked wallet with a live session: balance, orders and trades work. */
    data class Ready(val address: String) : TradingState()
}

fun tradingStateFor(serverReachable: Boolean, linked: Boolean, address: String?, hasSession: Boolean): TradingState {
    if (!serverReachable) return TradingState.Unreachable(address?.takeIf { it.isNotBlank() })
    if (!linked || address.isNullOrBlank()) return TradingState.NotLinked
    if (!hasSession) return TradingState.Linked(address)
    return TradingState.Ready(address)
}

/**
 * v1.1.77: one identity source for every screen. The trading
 * state address wins: Ready and Linked carry it, Unreachable
 * carries the wallet already linked on this device. The saved
 * link address is only a fallback when an unreachable check
 * carries no address. NotLinked is the server saying no wallet
 * is linked, so a stale saved address must not bring a linked
 * wallet back on screen. Two fields disagreeing is what sent a
 * linked wallet into the Choose wallet dialog and the Link
 * wallet buttons in Daniel's videos.
 */
fun knownWalletAddress(state: TradingState, linkedAddress: String?): String? =
    when (state) {
        is TradingState.Ready -> state.address.takeIf { it.isNotBlank() }
        is TradingState.Linked -> state.address.takeIf { it.isNotBlank() }
        is TradingState.Unreachable ->
            state.knownAddress?.takeIf { it.isNotBlank() }
                ?: linkedAddress?.takeIf { it.isNotBlank() }
        is TradingState.NotLinked -> null
    }

/** Every place wallet state turns into words or a button. */
enum class WalletSurface {
    HOME_HEADER, HOME_BALANCE, REFERRAL, POINTS,
    TRADE, BASKET, SETTINGS, WALLET_CONNECT
}

/** What a tap on that surface does. */
enum class WalletAction {
    CONNECT, LINK, RELINK, RETRY, OPEN_MENU,
    TRADE, PLACE, CHOOSE_WALLET, UNAVAILABLE, CONTENT
}

data class WalletSurfaceDecision(
    val label: String,
    val action: WalletAction,
    val enabled: Boolean = true
)

/**
 * v1.1.77: the one state table every surface reads. A wallet
 * that is known but unreachable reads unavailable with a retry
 * on Home, Points, Settings, Trade and Basket. It never reads
 * Link wallet or Finish linking: telling a linked wallet to
 * link again is wrong and starts a re-link loop. Trade and
 * Basket retry inside the app, enabled, never the website.
 */
fun walletSurfaceDecision(
    surface: WalletSurface,
    state: TradingState,
    linkedAddress: String? = null
): WalletSurfaceDecision {
    val known = knownWalletAddress(state, linkedAddress)
    val unreachableKnown = state is TradingState.Unreachable && known != null
    return when (surface) {
        WalletSurface.HOME_HEADER -> when {
            state is TradingState.Ready ->
                WalletSurfaceDecision(known ?: "", WalletAction.OPEN_MENU)
            state is TradingState.Linked ->
                WalletSurfaceDecision("Link wallet", WalletAction.LINK)
            unreachableKnown ->
                WalletSurfaceDecision("Try again", WalletAction.RETRY)
            else -> WalletSurfaceDecision("Connect", WalletAction.CONNECT)
        }
        WalletSurface.HOME_BALANCE -> when {
            state is TradingState.NotLinked ->
                WalletSurfaceDecision("Link wallet", WalletAction.LINK)
            state is TradingState.Linked ->
                WalletSurfaceDecision("Finish linking", WalletAction.LINK)
            unreachableKnown ->
                WalletSurfaceDecision(
                    "Wallet linked, balance unavailable", WalletAction.RETRY
                )
            state is TradingState.Unreachable ->
                WalletSurfaceDecision("Balance unavailable", WalletAction.RETRY)
            else ->
                WalletSurfaceDecision("Balance unavailable", WalletAction.RETRY)
        }
        WalletSurface.REFERRAL -> when {
            state is TradingState.Ready ->
                WalletSurfaceDecision("", WalletAction.CONTENT)
            known != null ->
                WalletSurfaceDecision(
                    "Referral unavailable. Check your connection.",
                    WalletAction.RETRY
                )
            else -> WalletSurfaceDecision("Link wallet", WalletAction.LINK)
        }
        WalletSurface.POINTS -> when {
            state is TradingState.Ready ->
                WalletSurfaceDecision("", WalletAction.CONTENT)
            known != null ->
                WalletSurfaceDecision("Unavailable", WalletAction.RETRY)
            else -> WalletSurfaceDecision("Link wallet", WalletAction.LINK)
        }
        WalletSurface.TRADE -> when {
            state is TradingState.Ready ->
                WalletSurfaceDecision("Buy", WalletAction.TRADE)
            state is TradingState.NotLinked ->
                WalletSurfaceDecision("Connect wallet", WalletAction.CONNECT)
            state is TradingState.Linked ->
                WalletSurfaceDecision("Link wallet", WalletAction.LINK)
            else -> WalletSurfaceDecision(
                "Trading unavailable. Try again", WalletAction.RETRY
            )
        }
        WalletSurface.BASKET -> when {
            state is TradingState.Ready ->
                WalletSurfaceDecision("Place", WalletAction.PLACE)
            state is TradingState.NotLinked ->
                WalletSurfaceDecision("Connect wallet", WalletAction.CONNECT)
            state is TradingState.Linked ->
                WalletSurfaceDecision("Link wallet", WalletAction.LINK)
            else -> WalletSurfaceDecision(
                "Trading unavailable. Try again", WalletAction.RETRY
            )
        }
        WalletSurface.SETTINGS -> when {
            known != null && state is TradingState.Unreachable ->
                WalletSurfaceDecision(
                    "Wallet linked. Trading unavailable.", WalletAction.RETRY
                )
            known != null ->
                WalletSurfaceDecision(known, WalletAction.CONTENT)
            state is TradingState.Unreachable ->
                WalletSurfaceDecision("Unavailable", WalletAction.RETRY)
            else -> WalletSurfaceDecision("Not linked", WalletAction.LINK)
        }
        WalletSurface.WALLET_CONNECT -> when {
            state is TradingState.Ready ->
                WalletSurfaceDecision("", WalletAction.CONTENT)
            state is TradingState.Linked ->
                WalletSurfaceDecision("Link wallet", WalletAction.RELINK)
            unreachableKnown ->
                WalletSurfaceDecision("Link wallet", WalletAction.RELINK)
            else ->
                WalletSurfaceDecision("Choose wallet", WalletAction.CHOOSE_WALLET)
        }
    }
}

/**
 * v1.1.77: last good money data kept through a failed check is
 * labelled with when it loaded, in Lagos time. Null when
 * nothing has loaded yet, so no made-up time shows.
 */
fun balanceAsOfText(updatedAtMs: Long?): String? {
    if (updatedAtMs == null || updatedAtMs <= 0L) return null
    val time = java.time.Instant.ofEpochMilli(updatedAtMs)
        .atZone(LAGOS_ZONE).toLocalTime()
    return "As of " + String.format(
        java.util.Locale.US, "%02d:%02d", time.hour, time.minute
    ) + ". May be out of date."
}

/** One API call outcome: the parsed data, or the server error with its HTTP code. */
sealed interface ApiResult<out T> {
    data class Success<T>(val data: T) : ApiResult<T>
    data class Error(val code: Int?, val message: String, val body: JsonObject? = null) : ApiResult<Nothing>
}

fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Success -> ApiResult.Success(transform(data))
    is ApiResult.Error -> this
}

class TradingRepository(
    private val api: TradingApi = createTradingApi(),
    private val tokens: TokenStore? = null
) {
    fun sessionToken(): String? = tokens?.tradingSession

    /** Runs one call and keeps the server error text with its HTTP code. */
    private suspend fun call(block: suspend () -> Response<JsonObject>): ApiResult<JsonObject?> =
        try {
            val response = block()
            if (response.isSuccessful) {
                ApiResult.Success(response.body())
            } else {
                val raw = try { response.errorBody()?.string() } catch (e: Exception) { null }
                val parsed = raw?.let {
                    try { com.google.gson.JsonParser.parseString(it).asJsonObject } catch (e: Exception) { null }
                }
                val message = parsed?.let { jsonString(it, "error") ?: jsonString(it, "message") }
                    ?: "The server could not do that. Try again."
                ApiResult.Error(response.code(), message, parsed)
            }
        } catch (e: Exception) {
            ApiResult.Error(null, "Could not reach the server. Check your connection and try again.")
        }

    /** Current trading state. Never throws; trouble means Unreachable. */
    suspend fun tradingState(serverReachable: Boolean): TradingState {
        val address = tokens?.linkedWallet
        if (address.isNullOrBlank()) return tradingStateFor(serverReachable, false, null, false)
        return try {
            val r = api.linkStatus(address = address)
            if (!r.isSuccessful) return TradingState.Unreachable(address)
            val linked = r.body()?.linked == true
            var hasSession = tokens?.tradingSession?.isNotBlank() == true
            if (hasSession && sessionStatusCode(address, tokens.tradingSession ?: "") == 403) {
                // An expired session is dropped at once, so Link
                // wallet shows and a fresh link stores a new session.
                tokens.clearTradingSession()
                hasSession = false
            }
            tradingStateFor(serverReachable, linked, address, hasSession)
        } catch (e: Exception) {
            TradingState.Unreachable(address)
        }
    }

    /** Asks the server for a fresh single-use link nonce. Null on trouble. */
    suspend fun requestLinkNonce(): String? {
        return try {
            val r = api.linkNonce()
            if (!r.isSuccessful) null else r.body()?.nonce?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * v1.1.81: collect the app session for a link this device
     * started, by its nonce. The browser redirect back can fail
     * and leave Finish linking forever. Null means not claimed
     * yet or trouble; the caller keeps polling while pending.
     */
    suspend fun claimLinkSession(nonce: String): LinkClaimResponse? {
        return try {
            val r = api.linkClaim(body = mapOf("nonce" to nonce.lowercase()))
            if (!r.isSuccessful) null else r.body()?.takeIf {
                it.claimed == true && !it.address.isNullOrBlank() &&
                    !it.session.isNullOrBlank()
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Whether the given wallet is linked on the server. Null on trouble. */
    suspend fun isWalletLinked(address: String): Boolean? {
        return try {
            val r = api.linkStatus(address = address)
            if (!r.isSuccessful) null else r.body()?.linked
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Checks with the server whether a session token belongs to a
     * wallet, without touching the broker and without trusting the
     * caller: only a 2xx from session_status counts. False covers a
     * wrong session, an expired one, and a dead server alike; the
     * caller must treat all three as "do not store".
     */
    /** The session_status HTTP code, or null when the read failed. */
    suspend fun sessionStatusCode(address: String, session: String): Int? {
        return try {
            api.sessionStatus(address = address, session = session).code()
        } catch (e: Exception) {
            null
        }
    }

    suspend fun validateSession(address: String, session: String): Boolean {
        if (!isValidTradingSession(session)) return false
        return try {
            val r = api.sessionStatus(address = address, session = session)
            r.isSuccessful
        } catch (e: Exception) {
            false
        }
    }

    suspend fun loadBalance(address: String, session: String): Double? {
        return try {
            val r = api.balance(address = address, session = session)
            if (!r.isSuccessful) null else balanceFromJson(r.body())
        } catch (e: Exception) {
            null
        }
    }

    suspend fun loadBalances(address: String, session: String): Balances? {
        return try {
            val r = api.balance(address = address, session = session)
            if (!r.isSuccessful) null else balancesFromJson(r.body())
        } catch (e: Exception) {
            null
        }
    }

    /** Setup registration state for a linked wallet. */
    suspend fun registerStatus(address: String, session: String): ApiResult<RegisterStatus> =
        call { api.registerStatus(address = address, session = session) }.map { registerStatusFromJson(it) }

    /** The plain setup message the wallet signs once. No transaction, no gas. */
    suspend fun registerMessage(address: String, session: String): ApiResult<RegisterMessage> =
        call { api.registerMessage(address = address, session = session) }.map { registerMessageFromJson(it) }

    /** Sends the signed setup message back to the server. */
    suspend fun registerSubmit(address: String, session: String, signature: String, timestamp: String): ApiResult<Boolean> =
        call { api.registerSubmit(body = buildRegisterSubmitBody(address, session, signature, timestamp)) }.map { okFromJson(it) }

    /** Trading, Vault and move-to-Vault amounts for the move and withdraw screens. */
    suspend fun transferBalance(address: String, session: String): ApiResult<TransferBalances> =
        call { api.transferBalance(address = address, session = session) }.map { transferBalancesFromJson(it) }

    /** Moves USDT between the Vault and trading under one idempotency key. */
    suspend fun transfer(
        address: String,
        session: String,
        amount: String,
        idempotencyKey: String,
        direction: TransferDirection
    ): ApiResult<TransferOutcome> =
        when (val r = call {
            val body = buildTransferBody(address, session, amount, idempotencyKey, direction)
            if (direction == TransferDirection.ToVault) api.transferToVault(body = body)
            else api.transferToTrading(body = body)
        }) {
            is ApiResult.Success -> ApiResult.Success(transferOutcomeFromJson(r.data))
            // 202 and 409 already-processing are not settled: the
            // outcome stays processing, the key is kept and Check
            // move shows.
            is ApiResult.Error -> if (transferErrorIsProcessing(r.code, r.message, r.body)) {
                ApiResult.Success(TransferOutcome(ok = false, processing = true, message = r.message))
            } else r
        }

    /** Asks the server for withdrawal sign data. The reply is checked before any signing. */
    suspend fun withdrawSign(address: String, session: String, chainId: Int, amount: String): ApiResult<WithdrawSignReply> =
        when (val r = call { api.withdrawSign(body = buildWithdrawSignBody(address, session, chainId, amount)) }) {
            is ApiResult.Success -> ApiResult.Success(withdrawSignFromJson(r.data))
            // A Vault-short refusal is HTTP 400 with action and
            // move_amount in the body. Keep it as a reply so the
            // server move amount renders and wins.
            is ApiResult.Error -> {
                val reply = r.body?.let { withdrawSignFromJson(it) }
                if (reply != null && (reply.action.isNotBlank() || reply.moveAmount.isNotBlank())) {
                    ApiResult.Success(reply.copy(message = reply.message.ifBlank { r.message }))
                } else r
            }
        }

    suspend fun loadPositions(address: String, session: String): List<PositionItem>? {
        return try {
            val r = api.positions(address = address, session = session)
            if (!r.isSuccessful) null else positionsFromJson(r.body())
        } catch (e: Exception) {
            null
        }
    }

    suspend fun loadOrders(address: String, session: String): List<OrderItem>? {
        return try {
            val r = api.orders(address = address, session = session)
            if (!r.isSuccessful) null else ordersFromJson(r.body())
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Places a market order. The result carries the order id and
     * any filled size the reply proves, or a plain error. A 2xx
     * reply with no recognised order id is an error, never a
     * placed order.
     */
    suspend fun placeOrder(
        address: String,
        session: String,
        tokenId: String,
        side: TradeSide,
        totalCost: String,
        clientOrderId: String? = null,
        marketId: String? = null
    ): OrderResult {
        // Balance is null here on purpose: the repository does not
        // hold the live balance, so the ceiling check runs in the
        // ViewModel before the biometric prompt. The minimum and
        // shape checks still run here.
        val amountErr = orderAmountErrorForBalance(totalCost, null)
        if (amountErr != null) return OrderResult(null, amountErr)
        if (tokenId.isBlank()) return OrderResult(null, "This market has no tradeable token for that side yet.")
        return try {
            val r = api.placeOrder(
                body = buildPlaceOrderBody(
                    address, session, tokenId, side, totalCost,
                    clientOrderId, marketId
                )
            )
            if (r.code() == 403) {
                MoneyActionResult(false, SESSION_EXPIRED_MESSAGE)
            } else if (!r.isSuccessful) {
                val serverMsg = r.errorBody()?.string()?.let { authErrorFromJson(it) }
                val msg = when {
                    r.code() == 401 || r.code() == 403 -> "Please link your wallet to Prognos Labs first."
                    !serverMsg.isNullOrBlank() -> serverMsg
                    else -> "Trading is not available right now. Please try again later."
                }
                return OrderResult(null, msg)
            }
            orderResultFromJson(r.body())
        } catch (e: Exception) {
            OrderResult(
                null,
                "Trading is not available right now. Please try again later.",
                ambiguous = true
            )
        }
    }

    /**
     * v1.1.33: sells an open position. The result carries the
     * order id and any filled size the reply proves, or a plain
     * error.
     */
    suspend fun closePosition(
        address: String,
        session: String,
        tokenId: String,
        quantity: String,
        clientOrderId: String? = null
    ): OrderResult {
        val qty = quantity.toDoubleOrNull()
        if (qty == null || !qty.isFinite() || qty <= 0) return OrderResult(null, "That position has no size to sell.")
        if (tokenId.isBlank()) return OrderResult(null, "This position has no tradeable token.")
        return try {
            val r = api.placeOrder(body = buildCloseOrderBody(address, session, tokenId, quantity, clientOrderId))
            if (r.code() == 403) {
                MoneyActionResult(false, SESSION_EXPIRED_MESSAGE)
            } else if (!r.isSuccessful) {
                val serverMsg = r.errorBody()?.string()?.let { authErrorFromJson(it) }
                val msg = when {
                    r.code() == 401 || r.code() == 403 -> "Please link your wallet to Prognos Labs first."
                    !serverMsg.isNullOrBlank() -> serverMsg
                    else -> "Trading is not available right now. Please try again later."
                }
                return OrderResult(null, msg)
            }
            orderResultFromJson(r.body())
        } catch (e: Exception) {
            OrderResult(
                null,
                "Trading is not available right now. Please try again later.",
                ambiguous = true
            )
        }
    }

    /**
     * The Daily PnL board. With a wallet and session the server
     * can mark the reader's row and standing; without them the
     * board is public. Null on trouble: the caller keeps the
     * last board it showed rather than blanking it.
     */
    suspend fun loadLeaderboard(address: String?, session: String?): LeaderboardData? {
        return try {
            val r = api.leaderboard(
                address = address?.takeIf { it.isNotBlank() },
                session = session?.takeIf { it.isNotBlank() }
            )
            if (!r.isSuccessful) null else leaderboardFromJson(r.body())
        } catch (e: Exception) {
            null
        }
    }

    /** Prognos Points for a linked wallet. Null on trouble. */
    suspend fun loadPoints(address: String, session: String): PointsData? {
        return try {
            val r = api.points(address = address, session = session)
            if (!r.isSuccessful) null else pointsFromJson(r.body())
        } catch (e: Exception) {
            null
        }
    }

    /** Referral link and stats for a linked wallet. */
    suspend fun loadReferral(address: String, session: String): ReferralData? {
        return try {
            val r = api.referralStatus(address = address, session = session)
            if (!r.isSuccessful) null else referralFromJson(r.body())
        } catch (e: Exception) {
            null
        }
    }

    /** Counts one referral link open. Silent on trouble. */
    suspend fun referralClick(code: String) {
        try {
            api.referralClick(body = buildReferralClickBody(code))
        } catch (e: Exception) {
        }
    }

    /** Fee quote for one outcome and amount. Null on trouble. */
    suspend fun loadFeeQuote(
        address: String,
        session: String,
        tokenId: String,
        amount: String,
        marketId: String? = null
    ): FeeQuote? {
        return try {
            val r = api.feeQuote(
                session = session,
                body = buildFeeQuoteBody(address, session, tokenId, amount, marketId)
            )
            if (!r.isSuccessful) null else feeQuoteFromJson(r.body())
        } catch (e: Exception) {
            null
        }
    }

    /** Cancels one open order. The server is the judge. */
    suspend fun cancelOrder(
        address: String,
        session: String,
        orderId: String
    ): MoneyActionResult {
        if (orderId.isBlank()) {
            return MoneyActionResult(false, "That order cannot be cancelled here.")
        }
        return try {
            val r = api.cancelOrder(body = buildCancelOrderBody(address, session, orderId))
            if (r.code() == 403) {
                MoneyActionResult(false, SESSION_EXPIRED_MESSAGE)
            } else if (!r.isSuccessful) {
                val serverMsg = r.errorBody()?.string()?.let { authErrorFromJson(it) }
                MoneyActionResult(
                    false,
                    serverMsg?.takeIf { it.isNotBlank() }
                        ?: "That order could not be cancelled. Try again in a moment."
                )
            } else {
                cancelResultFromJson(r.body())
            }
        } catch (e: Exception) {
            MoneyActionResult(
                false,
                "That order could not be cancelled. Check your orders in a moment."
            )
        }
    }

    /** Winnings that may be claimable. Null on trouble. */
    suspend fun loadClaims(address: String, session: String): ClaimsData? {
        return try {
            val r = api.claimsAvailable(address = address, session = session)
            when {
                r.code() == 403 -> ClaimsData(emptyList(), "0", sessionExpired = true)
                r.isSuccessful -> claimsDataFromJson(r.body())
                else -> null
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Claims one set of winnings. The server is the judge. */
    suspend fun claim(
        address: String,
        session: String,
        eventId: String
    ): MoneyActionResult {
        if (eventId.isBlank()) {
            return MoneyActionResult(false, "Those winnings cannot be claimed here.")
        }
        return try {
            val r = api.claim(session = session, body = buildClaimBody(address, session, eventId))
            if (r.code() == 403) {
                MoneyActionResult(false, SESSION_EXPIRED_MESSAGE)
            } else if (!r.isSuccessful) {
                val serverMsg = r.errorBody()?.string()?.let { authErrorFromJson(it) }
                MoneyActionResult(
                    false,
                    serverMsg?.takeIf { it.isNotBlank() }
                        ?: "Those winnings could not be claimed. Try again in a moment."
                )
            } else {
                claimResultFromJson(r.body())
            }
        } catch (e: Exception) {
            MoneyActionResult(
                false,
                "That claim could not be confirmed. Check again in a moment."
            )
        }
    }

    /**
     * Ties the signed-in account to the linked wallet on the
     * server, so the board can name the trader. The account
     * token proves the account; the session header proves the
     * wallet link. Null on trouble; the caller retries on a
     * later refresh, and nothing on screen depends on it.
     */
    suspend fun profileLink(address: String, session: String, authToken: String): ProfileLinkData? {
        return try {
            val r = api.profileLink(
                session = session,
                body = mapOf("address" to address, "auth_token" to authToken)
            )
            if (!r.isSuccessful) null else profileLinkFromJson(r.body())
        } catch (e: Exception) {
            null
        }
    }
}

// ---- Setup registration (v1.1.59) ----

/** Whether a linked wallet finished the one-time setup signature. */
data class RegisterStatus(val registered: Boolean)

/** The setup message and timestamp the wallet signs once. */
data class RegisterMessage(val message: String, val timestamp: String)

fun buildRegisterSubmitBody(
    address: String,
    session: String,
    signature: String,
    timestamp: String
): Map<String, String> = linkedMapOf(
    "address" to address,
    "session" to session,
    "sign" to signature,
    "timestamp" to timestamp
)

/** Reads register_status: a registered flag or a plain status word. */
fun registerStatusFromJson(root: JsonObject?): RegisterStatus {
    val data = root?.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root ?: return RegisterStatus(false)
    val flag = jsonBoolean(data, "registered")
    if (flag != null) return RegisterStatus(flag)
    val status = (jsonString(data, "register_status") ?: jsonString(data, "status") ?: "").lowercase()
    return RegisterStatus(status == "registered")
}

/** Reads the setup message from register_message. */
fun registerMessageFromJson(root: JsonObject?): RegisterMessage {
    val data = root?.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root
        ?: return RegisterMessage("", "")
    val timestamp = jsonString(data, "timestamp")
        ?: jsonNumber(data, "timestamp")?.toLong()?.toString() ?: ""
    return RegisterMessage(
        message = jsonString(data, "message") ?: jsonString(data, "register_message") ?: "",
        timestamp = timestamp
    )
}

fun okFromJson(root: JsonObject?): Boolean {
    val data = root?.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root ?: return false
    if (jsonBoolean(data, "ok") == true) return true
    // A register reply of {"registered":true} is a success.
    if (jsonBoolean(data, "registered") == true) return true
    if (jsonBoolean(data, "success") == true) return true
    if (jsonString(data, "status")?.lowercase() == "ok") return true
    return root?.let { jsonNumber(it, "code") }?.toInt() == 0 || jsonNumber(data, "code")?.toInt() == 0
}

// ---- Move between Vault and trading (v1.1.59) ----

/** Which way a move runs. The server payload hash binds this direction. */
enum class TransferDirection(val wire: String) {
    ToVault("SPOT_TO_PERPETUAL"),
    ToTrading("PERPETUAL_TO_SPOT")
}

/** Balances for the move and withdraw screens. Null means the read failed. */
data class TransferBalances(
    val trading: Double?,
    val vault: Double?,
    val transferableToVault: Double?
)

/** One move result. Processing means the outcome is not settled yet. */
data class TransferOutcome(val ok: Boolean, val processing: Boolean, val message: String)

/** Body for a move: wallet address, amount, idempotency key and direction. */
fun buildTransferBody(
    address: String,
    session: String,
    amount: String,
    idempotencyKey: String,
    direction: TransferDirection
): Map<String, String> = linkedMapOf(
    "address" to address,
    "session" to session,
    "amount" to amount,
    "idempotency_key" to idempotencyKey,
    "direction" to direction.wire
)

/**
 * Reads transfer_balance. A missing transferable_to_vault_amount stays
 * null: the reverse read failed, so the app must not guess a move cap.
 */
fun transferBalancesFromJson(root: JsonObject?): TransferBalances {
    val data = root?.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root
        ?: return TransferBalances(null, null, null)
    fun amount(name: String): Double? {
        val el = data.get(name) ?: return null
        if (el.isJsonNull) return null
        return jsonString(data, name)?.toDoubleOrNull() ?: jsonNumber(data, name)
    }
    return TransferBalances(
        trading = amount("trading_balance") ?: amount("trading"),
        vault = amount("vault_balance") ?: amount("vault"),
        transferableToVault = amount("transferable_to_vault_amount")
    )
}

/** True only for an already-processing conflict, never a settled 409. */
fun transferErrorIsProcessing(code: Int?, message: String, body: JsonObject?): Boolean {
    if (code == 202) return true
    if (code != 409) return false
    if (message.contains("processing", ignoreCase = true)) return true
    if (body == null) return false
    val data = body.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: body
    val status = (jsonString(data, "status") ?: "").lowercase()
    val errorText = jsonString(data, "error") ?: jsonString(body, "error") ?: ""
    return jsonBoolean(data, "processing") == true ||
        status == "processing" || status == "pending" ||
        errorText.contains("processing", ignoreCase = true)
}

fun transferOutcomeFromJson(root: JsonObject?): TransferOutcome {
    val data = root?.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root
        ?: return TransferOutcome(false, false, "")
    val code = jsonNumber(data, "code")?.toInt() ?: root?.let { jsonNumber(it, "code")?.toInt() }
    val status = (jsonString(data, "status") ?: "").lowercase()
    val errorText = jsonString(data, "error") ?: root?.let { jsonString(it, "error") } ?: ""
    val message = jsonString(data, "message") ?: errorText
    // A 409 counts as processing only when the reply says the
    // transfer is already processing. A settled conflict is a
    // settled answer: the key clears and the server text shows.
    val processing = jsonBoolean(data, "processing") == true ||
        status == "processing" || status == "pending" ||
        code == 202 ||
        message.contains("processing", ignoreCase = true) ||
        errorText.contains("processing", ignoreCase = true)
    val hasBalances = listOf("trading_balance", "vault_balance", "trading", "vault")
        .any { name -> data.get(name)?.isJsonNull == false }
    // Live success is code 0 with balances only: no ok flag, no
    // status word. Balances with no error also prove success.
    val ok = !processing && (jsonBoolean(data, "ok") == true || code == 0 ||
        status == "ok" || status == "done" || status == "settled" || status == "success" ||
        (hasBalances && errorText.isBlank()))
    return TransferOutcome(ok = ok, processing = processing, message = message)
}

// ---- Withdrawal sign pin (v1.1.59) ----

/** The one EIP-712 verifying contract withdrawals may name. */
const val WITHDRAW_VERIFYING_CONTRACT: String = "0x00000000820Bfd255230197C39DA5f7eFbe8fF46"

/** Chains a withdrawal may run on. */
val WITHDRAW_CHAIN_IDS: Set<Int> = setOf(56, 1, 42161)

/** Sign data from withdraw_sign, plus any server guard refusal. */
data class WithdrawSignReply(
    val ok: Boolean,
    val chainId: Int?,
    val verifyingContract: String,
    val contractAddress: String,
    val receiver: String,
    val amount18: String,
    val action: String,
    val moveAmount: String,
    val vaultBalance: String,
    val tradingBalance: String,
    val message: String
)

/** The chain word the server reads in withdraw_sign. */
fun withdrawChainWord(chainId: Int): String = when (chainId) {
    56 -> "bsc"
    1 -> "ethereum"
    42161 -> "arbitrum"
    else -> chainId.toString()
}

fun buildWithdrawSignBody(address: String, session: String, chainId: Int, amount: String): Map<String, String> =
    linkedMapOf(
        "address" to address,
        "session" to session,
        "chain" to withdrawChainWord(chainId),
        "token_amount" to amount
    )

/** Decodes hex text (with or without 0x) to a JSON object, or null. */
fun decodeHexJson(hex: String): JsonObject? {
    val clean = hex.trim().removePrefix("0x").removePrefix("0X")
    if (clean.isEmpty() || clean.length % 2 != 0) return null
    val bytes = try {
        ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    } catch (e: NumberFormatException) { return null }
    val text = String(bytes, Charsets.UTF_8)
    return try {
        com.google.gson.JsonParser.parseString(text).takeIf { it.isJsonObject }?.asJsonObject
    } catch (e: Exception) { null }
}

fun withdrawSignFromJson(root: JsonObject?): WithdrawSignReply {
    val data = root?.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root
        ?: return WithdrawSignReply(false, null, "", "", "", "", "", "", "", "", "")
    fun text(obj: JsonObject?, vararg names: String): String {
        if (obj == null) return ""
        for (name in names) {
            val el = obj.get(name) ?: continue
            if (el.isJsonNull || !el.isJsonPrimitive) continue
            val prim = el.asJsonPrimitive
            return when {
                prim.isString -> prim.asString
                prim.isNumber -> prim.asBigDecimal.toPlainString()
                else -> prim.asString
            }
        }
        return ""
    }
    fun obj(obj: JsonObject?, name: String): JsonObject? =
        obj?.get(name)?.takeIf { it.isJsonObject }?.asJsonObject
    // Live shape: data.data is the EIP-712 typed data as hex JSON.
    val typedElement = data.get("data")
    val typed = when {
        typedElement == null || typedElement.isJsonNull -> null
        typedElement.isJsonObject -> typedElement.asJsonObject
        typedElement.isJsonPrimitive && typedElement.asJsonPrimitive.isString ->
            decodeHexJson(typedElement.asString)
        else -> null
    }
    val domain = obj(typed, "domain")
    val messageObj = obj(typed, "message")
    val chainText = text(domain, "chainId", "chain_id", "chain")
        .ifBlank { text(data, "chain_id", "chain") }
    val chain = chainText.removePrefix("0x").toIntOrNull(if (chainText.startsWith("0x")) 16 else 10)
    val guardMessage = text(data, "message", "error")
        .ifBlank { root?.let { text(it, "message", "error") } ?: "" }
    return WithdrawSignReply(
        ok = typed != null || jsonBoolean(data, "ok") == true ||
            root?.let { jsonNumber(it, "code")?.toInt() } == 0,
        chainId = chain,
        verifyingContract = text(domain, "verifyingContract", "verifying_contract")
            .ifBlank { text(data, "verifying_contract", "verifyingContract") },
        contractAddress = text(data, "contract_address", "contractAddress")
            .ifBlank { root?.let { text(it, "contract_address", "contractAddress") } ?: "" },
        receiver = text(messageObj, "receiver", "to_address", "to", "wallet", "address", "user", "recipient")
            .ifBlank { text(data, "receiver", "to_address", "to") },
        amount18 = text(messageObj, "amount", "value", "token_amount", "amount_18", "amount18")
            .ifBlank { text(data, "amount_18", "amount18") },
        action = text(data, "action").ifBlank { root?.let { text(it, "action") } ?: "" },
        moveAmount = text(data, "move_amount").ifBlank { root?.let { text(it, "move_amount") } ?: "" },
        vaultBalance = text(data, "vault_balance")
            .ifBlank { root?.let { text(it, "vault_balance") } ?: "" },
        tradingBalance = text(data, "trading_balance")
            .ifBlank { root?.let { text(it, "trading_balance") } ?: "" },
        message = guardMessage
    )
}

/** The 18-decimal integer for a USDT amount, or null when it cannot be exact. */
fun usdtTo18(amount: String): String? {
    val value = try { java.math.BigDecimal(amount.trim()) } catch (e: NumberFormatException) { return null }
    if (value.signum() <= 0) return null
    return try {
        value.movePointRight(18).setScale(0, java.math.RoundingMode.UNNECESSARY).toPlainString()
    } catch (e: ArithmeticException) { null }
}

/**
 * Checks withdrawal sign data before any signing. The verifying
 * contract is pinned to [WITHDRAW_VERIFYING_CONTRACT]. It is never
 * required to equal the reply contract address: they differ by design
 * on BSC, Ethereum and Arbitrum.
 */
fun withdrawSignDataError(
    reply: WithdrawSignReply,
    expectedChainId: Int,
    walletAddress: String,
    amount: String
): String? {
    if (expectedChainId !in WITHDRAW_CHAIN_IDS) return "This chain is not supported."
    if (reply.chainId != expectedChainId) return "The sign data is for a different chain."
    if (!reply.verifyingContract.equals(WITHDRAW_VERIFYING_CONTRACT, ignoreCase = true)) {
        return "The sign data does not match the withdrawal contract."
    }
    if (!reply.receiver.equals(walletAddress, ignoreCase = true)) {
        return "The sign data pays a different wallet."
    }
    val expected18 = usdtTo18(amount) ?: return "Enter an amount."
    if (reply.amount18 != expected18) return "The sign data amount does not match."
    return null
}
