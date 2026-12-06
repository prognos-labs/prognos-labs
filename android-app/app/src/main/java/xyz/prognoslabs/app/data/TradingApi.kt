package xyz.prognoslabs.app.data

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.UUID
import java.util.concurrent.TimeUnit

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
 *
 * Any 401 / 403 / unreachable reply means trading is locked: the UI
 * shows "Trading opens soon", never a raw error and never fake data.
 */

data class LinkNonceResponse(val nonce: String? = null)
data class LinkStatusResponse(val linked: Boolean? = null, val address: String? = null)
data class LinkWalletResponse(val linked: Boolean? = null, val address: String? = null, val session: String? = null)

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
}

fun createTradingApi(baseUrl: String = AppConfig.TRADING_BASE_URL): TradingApi {
    // v1.1.2: 8s connect / 10s read (was 20s / 30s). Same reason as
    // the market client: fail fast, let the cache cover the gap.
    val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .certificatePinner(CertificatePins.pinner())
        .build()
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
const val MIN_BUY_USDT = 5.0

/**
 * The full pre-trade amount check: shape, the 5 USDT minimum for
 * buys, and the trading balance when it is known. Runs before the
 * biometric prompt, so an amount that cannot trade never costs
 * the user a fingerprint. Close orders sell shares, so the
 * minimum and the balance check do not apply to them.
 */
fun orderAmountErrorForBalance(
    amount: String,
    tradingBalance: Double?,
    isClose: Boolean = false
): String? {
    orderAmountError(amount)?.let { return it }
    if (isClose) return null
    val v = amount.trim().toDouble()
    if (v < MIN_BUY_USDT) return "Minimum trade is 5 USDT."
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
    clientOrderId: String? = null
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
    return body
}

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
    val size: String? = null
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
        OrderItem(
            label = listOf(side, tok).filter { it.isNotEmpty() }.joinToString(" · ").ifBlank { "Order" },
            detail = listOf(status, price?.let { "at $it" }, size?.let { "size $it" }).filterNotNull().filter { it.isNotEmpty() }.joinToString(" · "),
            side = side.ifBlank { null },
            tokenId = tok.ifBlank { null },
            status = status.ifBlank { null },
            price = price,
            size = size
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
 * Trading availability, decided from what the server actually said.
 * Unreachable covers a dead server, a lock page (401/403) and any
 * 5xx: the app cannot tell those apart and must not guess.
 */
sealed class TradingState {
    /** api.php cannot be reached, or it answered 401/403/5xx. */
    object Unreachable : TradingState()

    /** Reachable, but no wallet is linked on this device yet. */
    object NotLinked : TradingState()

    /** Wallet linked, but the app holds no trading session for it. */
    data class Linked(val address: String) : TradingState()

    /** Linked wallet with a live session: balance, orders and trades work. */
    data class Ready(val address: String) : TradingState()
}

fun tradingStateFor(serverReachable: Boolean, linked: Boolean, address: String?, hasSession: Boolean): TradingState {
    if (!serverReachable) return TradingState.Unreachable
    if (!linked || address.isNullOrBlank()) return TradingState.NotLinked
    if (!hasSession) return TradingState.Linked(address)
    return TradingState.Ready(address)
}

class TradingRepository(
    private val api: TradingApi = createTradingApi(),
    private val tokens: TokenStore? = null
) {
    /** Current trading state. Never throws; trouble means Unreachable. */
    suspend fun tradingState(serverReachable: Boolean): TradingState {
        val address = tokens?.linkedWallet
        if (address.isNullOrBlank()) return tradingStateFor(serverReachable, false, null, false)
        return try {
            val r = api.linkStatus(address = address)
            if (!r.isSuccessful) return TradingState.Unreachable
            val linked = r.body()?.linked == true
            tradingStateFor(serverReachable, linked, address, tokens.tradingSession?.isNotBlank() == true)
        } catch (e: Exception) {
            TradingState.Unreachable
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
        clientOrderId: String? = null
    ): OrderResult {
        // Balance is null here on purpose: the repository does not
        // hold the live balance, so the ceiling check runs in the
        // ViewModel before the biometric prompt. The minimum and
        // shape checks still run here.
        val amountErr = orderAmountErrorForBalance(totalCost, null)
        if (amountErr != null) return OrderResult(null, amountErr)
        if (tokenId.isBlank()) return OrderResult(null, "This market has no tradeable token for that side yet.")
        return try {
            val r = api.placeOrder(body = buildPlaceOrderBody(address, session, tokenId, side, totalCost, clientOrderId))
            if (!r.isSuccessful) {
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
            if (!r.isSuccessful) {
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
}
