package xyz.prognoslabs.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import xyz.prognoslabs.app.model.BookResponse
import xyz.prognoslabs.app.model.ChartResponse
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.MarketsResponse
import xyz.prognoslabs.app.model.NewsFeed
import xyz.prognoslabs.app.model.SportsEvent
import xyz.prognoslabs.app.model.SportsMarket
import xyz.prognoslabs.app.model.sportsEventsFromJson
import xyz.prognoslabs.app.model.sportsEventsToJson
import xyz.prognoslabs.app.model.toSportsEvent
import xyz.prognoslabs.app.model.toSportsMarket
import xyz.prognoslabs.app.model.TickerAsset
import xyz.prognoslabs.app.model.TickerResponse
import xyz.prognoslabs.app.model.WatchFlag
import xyz.prognoslabs.app.model.toDto
import xyz.prognoslabs.app.model.toMarket

// v1.1.54: internal so PriceAlertStore reuses this one prognos
// DataStore instead of creating a second store for the same file.
internal val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "prognos")

class Repository(
    private val api: PrognosApi = createApi(),
    private val diskCache: MarketDiskCache? = null,
    private val memory: MemoryMarketCache = MemoryMarketCache(),
    private val detailCache: DetailCache = DetailCache()
) {

    /**
     * Last markets, from memory or disk, fresh or stale. Null only
     * when the app has never fetched them. This is what the home
     * screen shows instantly on start while a refresh runs.
     */
    suspend fun cachedMarkets(): List<Market>? {
        memory.staleMarkets()?.let { return it }
        val disk = diskCache?.loadMarkets() ?: return null
        memory.putMarkets(disk)
        return disk
    }

    /**
     * Last ticker, from memory or disk, fresh or stale. Null only
     * when the app has never fetched it.
     */
    suspend fun cachedTicker(): List<TickerAsset>? {
        memory.staleTicker()?.let { return it }
        val disk = diskCache?.loadTicker() ?: return null
        memory.putTicker(disk)
        return disk
    }

    /**
     * Markets, fast. A fresh memory entry answers without touching
     * the network. Otherwise the network is tried; on any failure
     * the last real data (memory, then disk) is returned instead of
     * throwing, so a slow or dead server never blanks the screen.
     * It throws only when no data exists anywhere.
     *
     * v1.1.8: the mapping and the disk save used to run on the
     * caller's thread, which is the main thread on every screen;
     * they now run on IO.
     */
    suspend fun loadMarkets(forceRefresh: Boolean = false): List<Market> {
        if (!forceRefresh) memory.freshMarkets()?.let { return it }
        return try {
            val items = api.markets(100).items ?: emptyList()
            val parsed = withContext(Dispatchers.IO) {
                items.mapNotNull { it.toMarket() }
            }
            if (parsed.isEmpty()) {
                // v1.1.53 cache guard. An empty reply is a server
                // fault, not a real empty list. It must never
                // overwrite the memory or disk cache, and it must
                // never blank the screen. Serve the last real list
                // instead, stale if that is all there is. Staleness
                // is bounded by the next successful refresh, and
                // the screen keeps its last updated time, so old
                // data is never presented as fresh. Only when no
                // cache exists anywhere is the empty list returned.
                memory.staleMarkets() ?: cachedMarkets() ?: parsed
            } else {
                withContext(Dispatchers.IO) {
                    memory.putMarkets(parsed)
                    diskCache?.saveMarkets(parsed)
                }
                parsed
            }
        } catch (e: Exception) {
            memory.staleMarkets() ?: cachedMarkets() ?: throw e
        }
    }

    /**
     * Ticker, fast. Same rule as [loadMarkets]: fresh memory first,
     * then the network, then the last real data on failure.
     *
     * v1.1.8: mapping and disk save on IO, as above.
     */
    suspend fun loadTicker(forceRefresh: Boolean = false): List<TickerAsset> {
        if (!forceRefresh) memory.freshTicker()?.let { return it }
        return try {
            val assets = api.ticker().assets ?: emptyList()
            withContext(Dispatchers.IO) {
                memory.putTicker(assets)
                diskCache?.saveTicker(assets)
            }
            assets
        } catch (e: Exception) {
            memory.staleTicker() ?: cachedTicker() ?: throw e
        }
    }

    // Sports has its own disk-cache keys for cold-start paint,
    // separate from the crypto markets cache.
    private val sportsEventsCache = mutableMapOf<String, Pair<Long, List<SportsEvent>>>()
    private val sportsMarketsCache = mutableMapOf<String, Pair<Long, List<SportsMarket>>>()

    /**
     * Sports events for one tag, sports or esports. Fresh memory
     * first (30 seconds), then network, then the last real list on
     * failure or on an empty reply. Throws only when no data exists
     * anywhere, same rule as loadMarkets.
     */
    /** Last sports list from disk, for cold-start paint. Empty if none. */
    suspend fun cachedSportsEvents(tag: String): List<SportsEvent> =
        try { diskCache?.loadSports(tag).orEmpty() } catch (e: Exception) { emptyList() }

    suspend fun loadSportsEvents(tag: String): List<SportsEvent> {
        val now = System.currentTimeMillis()
        sportsEventsCache[tag]?.let { (at, list) ->
            if (now - at < 30_000 && list.isNotEmpty()) return list
        }
        return try {
            val items = api.sportsEvents(tag, 20).items ?: emptyList()
            val parsed = withContext(Dispatchers.IO) {
                items.mapNotNull { it.toSportsEvent() }
                    .filter { !it.ended }
            }
            if (parsed.isEmpty()) {
                sportsEventsCache[tag]?.second ?: parsed
            } else {
                sportsEventsCache[tag] = System.currentTimeMillis() to parsed
                try { diskCache?.saveSports(tag, parsed) } catch (e: Exception) { }
                parsed
            }
        } catch (e: Exception) {
            sportsEventsCache[tag]?.second ?: throw e
        }
    }

    /**
     * Markets for one sports event. Moneyline, child moneyline and
     * totals only. The mapper drops every other type.
     */
    suspend fun loadSportsMarkets(
        eventId: String,
        forceRefresh: Boolean = false
    ): List<SportsMarket> {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            sportsMarketsCache[eventId]?.let { (at, list) ->
                if (now - at < 30_000 && list.isNotEmpty()) return list
            }
        }
        return try {
            val items = api.sportsMarkets(eventId).items ?: emptyList()
            val parsed = withContext(Dispatchers.IO) {
                items.mapNotNull { it.toSportsMarket() }
            }
            if (parsed.isEmpty()) {
                sportsMarketsCache[eventId]?.second ?: parsed
            } else {
                sportsMarketsCache[eventId] = System.currentTimeMillis() to parsed
                parsed
            }
        } catch (e: Exception) {
            sportsMarketsCache[eventId]?.second ?: throw e
        }
    }

    suspend fun loadMarket(id: String): Market? {
        return try { api.market(id).toMarket() } catch (e: Exception) { null }
    }

    /**
     * Last book for a token, or null. Only the first paint of the
     * detail screen reads this: the 5-second live polling always
     * fetches fresh, so ticking stays live.
     */
    fun cachedBook(tokenId: String): BookResponse? =
        if (tokenId.isBlank()) null else detailCache.book(tokenId)

    /** Last chart for a market, or null. First paint only, as above. */
    fun cachedChart(marketId: String): ChartResponse? = detailCache.chart(marketId)

    suspend fun loadBook(tokenId: String): BookResponse? {
        if (tokenId.isBlank()) return null
        return try {
            api.book(tokenId, 20).also { detailCache.putBook(tokenId, it) }
        } catch (e: Exception) { null }
    }

    suspend fun loadChart(marketId: String): ChartResponse? {
        return try {
            api.chart(marketId).also { detailCache.putChart(marketId, it) }
        } catch (e: Exception) { null }
    }

    suspend fun loadNews(): NewsFeed {
        return try {
            val r = api.news()
            NewsFeed(items = r.items ?: emptyList(), mood = r.mood)
        } catch (e: Exception) {
            NewsFeed()
        }
    }

    suspend fun loadWatchdog(): List<WatchFlag> {
        return try { api.watchdog().flags ?: emptyList() } catch (e: Exception) { emptyList() }
    }

    suspend fun loadLearningScored(): Int? {
        return try { api.learning().scored } catch (e: Exception) { null }
    }

    suspend fun recordForecasts(markets: List<Market>) {
        // v1.1.9: at most once a minute. The home refresh runs every
        // 30s and used to recompute the forecast for all 100 markets
        // and POST them each time; the recorded values only change
        // once a minute (minutes left), so the extra runs were pure
        // CPU and network. A failed call does not count as recorded.
        val nowMs = System.currentTimeMillis()
        if (!shouldRecordForecasts(lastForecastRecordMs, nowMs)) return
        try {
            val now = nowMs / 1000
            val items = markets.mapNotNull { m ->
                val fc = forecastFor(m, now) ?: return@mapNotNull null
                val p = m.p0 ?: return@mapNotNull null
                mapOf<String, Any>(
                    "id" to m.id,
                    "asset" to (m.asset ?: ""),
                    "label0" to m.outcomes[0].label,
                    "p" to fc.p,
                    "price" to p,
                    "spread" to (if (m.bid != null && m.ask != null) m.ask - m.bid else 0.0),
                    "mins" to if (m.end > 0) maxOf(0L, (m.end - now) / 60) else 0L,
                    "vol" to (xyz.prognoslabs.app.model.parseNum(m.vol24) ?: 0.0),
                    "end" to m.end,
                    "win" to 300
                )
            }
            if (items.isNotEmpty()) api.recordForecasts(mapOf("items" to items))
            lastForecastRecordMs = nowMs
        } catch (e: Exception) {
            // Recording must never break the app.
        }
    }

    // Last successful forecast record, for the once-a-minute rule.
    private var lastForecastRecordMs: Long = 0
}

/**
 * Last markets and ticker on disk, so a cold start still shows the
 * last real data instantly instead of a spinner. Only real server
 * replies are stored, verbatim JSON, with the time they were fetched.
 * A corrupt or unreadable entry is ignored, never shown as data.
 *
 * v1.1.8: the JSON work and the DataStore calls run on IO. They
 * used to run on the caller's thread, which is the main thread on
 * every screen, so every refresh did disk IO and a 100-market JSON
 * build on the thread that draws the screen.
 */
class MarketDiskCache(private val context: Context) {
    private val marketsJsonKey = stringPreferencesKey("cached_markets_json")
    private val marketsAtKey = longPreferencesKey("cached_markets_at_ms")
    private val tickerJsonKey = stringPreferencesKey("cached_ticker_json")
    private val tickerAtKey = longPreferencesKey("cached_ticker_at_ms")
    private fun sportsJsonKey(tag: String) = stringPreferencesKey("cached_sports_" + tag + "_json")

    suspend fun saveMarkets(markets: List<Market>) = withContext(Dispatchers.IO) {
        val json = marketsResponseToJson(MarketsResponse(markets.map { it.toDto() }))
        context.dataStore.edit { it[marketsJsonKey] = json; it[marketsAtKey] = System.currentTimeMillis() }
    }

    suspend fun loadMarkets(): List<Market>? = withContext(Dispatchers.IO) {
        val prefs = context.dataStore.data.first()
        val items = marketsResponseFromJson(prefs[marketsJsonKey])?.items ?: return@withContext null
        items.mapNotNull { it.toMarket() }.ifEmpty { null }
    }

    suspend fun saveSports(tag: String, events: List<SportsEvent>) = withContext(Dispatchers.IO) {
        context.dataStore.edit { it[sportsJsonKey(tag)] = sportsEventsToJson(events) }
    }

    suspend fun loadSports(tag: String): List<SportsEvent> = withContext(Dispatchers.IO) {
        val prefs = context.dataStore.data.first()
        sportsEventsFromJson(prefs[sportsJsonKey(tag)])
    }

    suspend fun saveTicker(ticker: List<TickerAsset>) = withContext(Dispatchers.IO) {
        val json = tickerResponseToJson(TickerResponse(ticker))
        context.dataStore.edit { it[tickerJsonKey] = json; it[tickerAtKey] = System.currentTimeMillis() }
    }

    suspend fun loadTicker(): List<TickerAsset>? = withContext(Dispatchers.IO) {
        val prefs = context.dataStore.data.first()
        tickerResponseFromJson(prefs[tickerJsonKey])?.assets?.ifEmpty { null }
    }
}

/**
 * v1.1.77: the watchlist is picked coin symbols, saved in
 * picked order as one comma list. Nothing saved yet means the
 * default coins. An empty list means every coin was removed.
 * The old watchlist_ids set held 5 minute market ids that died
 * with their window. It is read once so dead ids can be pruned
 * on load, and nothing new is saved into it.
 */
class WatchlistStore(private val context: Context) {
    private val assetsKey = stringPreferencesKey("watchlist_assets")
    private val legacyIdsKey = stringSetPreferencesKey("watchlist_ids")

    /** Picked coins in picked order. Default BTC, ETH, XRP. */
    val assets: Flow<List<String>> = context.dataStore.data.map { prefs ->
        val raw = prefs[assetsKey]
        if (raw == null) {
            DEFAULT_WATCHLIST_ASSETS
        } else {
            normalizeWatchlistAssets(raw.split(","))
        }
    }

    /** Old saved market ids, for prune-on-load only. */
    val ids: Flow<Set<String>> = context.dataStore.data.map { it[legacyIdsKey] ?: emptySet() }

    suspend fun setAssets(assets: List<String>) {
        val clean = normalizeWatchlistAssets(assets)
        context.dataStore.edit { it[assetsKey] = clean.joinToString(",") }
    }

    suspend fun toggleAsset(asset: String, available: Collection<String>) {
        context.dataStore.edit { prefs ->
            val raw = prefs[assetsKey]
            val cur = if (raw == null) {
                DEFAULT_WATCHLIST_ASSETS
            } else {
                normalizeWatchlistAssets(raw.split(","))
            }
            val next = toggleWatchlistAsset(cur, asset, available)
            prefs[assetsKey] = next.joinToString(",")
        }
    }

    /** Drops old market ids whose window has ended. Live ids
     * stay until their window ends, then they go too. */
    suspend fun pruneLegacyIds(liveMarketIds: Set<String>) {
        context.dataStore.edit { prefs ->
            val cur = prefs[legacyIdsKey] ?: return@edit
            val kept = pruneWatchlistIds(cur, liveMarketIds)
            if (kept != cur) prefs[legacyIdsKey] = kept
        }
    }
}

data class AuthState(
    val loading: Boolean = true,
    val loggedIn: Boolean = false,
    val name: String = "",
    val email: String = "",
    /** When the account was created, epoch seconds, when the
     * server has said. Null hides the "Trading since" line. */
    val createdAtEpochSec: Long? = null
)

/** An OTP step the auth screen is waiting on, if any. */
data class OtpPending(val email: String, val purpose: String)

/**
 * The notice shown after signup verifies. When the password is still
 * held in memory the app signs in and a login code really is sent;
 * when the app restarted between signup and verify, the password kept
 * only in memory is gone, no code is sent, and the notice must say to
 * log in instead of claiming a code was sent.
 */
fun registrationCompleteNotice(email: String, passwordPresent: Boolean): String =
    if (passwordPresent) "Registration complete. We sent a sign-in code to $email."
    else "Registration complete. Log in to get your sign-in code."

/**
 * The line at the top of the code screen. A login code is only
 * promised after the server confirms the send, so that line can
 * say the code was sent. Verify and reset answers are generic by
 * design: the server replies the same way whether or not the
 * email has an account, so it never reveals which emails are
 * registered. Those lines must stay conditional and name the way
 * out, instead of claiming a code was sent to an address that may
 * never receive one.
 */
fun otpScreenMessage(email: String, purpose: String): String = when (purpose) {
    "login" -> "Code sent to $email. Check spam if needed."
    "reset" -> "If an account exists for $email, a code is on its way."
    else -> "If $email needs verification, a code is on its way."
}

/**
 * Server auth against auth.php on prognoslabs.xyz (see AuthApi.kt for
 * the fixed contract). The token lives in TokenStore (encrypted when
 * the device allows it); no password is ever stored. Until the server
 * answers, every auth call fails plainly with "Accounts are not ready
 * yet. Please try again later." and nothing crashes.
 */
class AuthStore(
    context: Context,
    private val authRepo: AuthRepository = AuthRepository(),
    private val tokens: TokenStore = TokenStore(context)
) {
    private val _state = MutableStateFlow(AuthState())
    val state: Flow<AuthState> = _state.asStateFlow()

    private val _otpPending = MutableStateFlow<OtpPending?>(null)
    val otpPending: StateFlow<OtpPending?> = _otpPending.asStateFlow()

    /** Email waiting for a new password after a reset OTP was verified. */
    private val _resetStep = MutableStateFlow<String?>(null)
    val resetStep: StateFlow<String?> = _resetStep.asStateFlow()

    /**
     * A one-off green notice for the auth screen, e.g. "Registration
     * complete". Set when a step finishes; cleared when the next step
     * starts or the user dismisses it.
     */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    /**
     * When the last code was sent (epoch ms). The OTP screen counts a
     * 60-second resend cooldown from this, so the "Send a new code" link
     * is never live right after a code went out. The server also caps
     * sends at 5 per email per hour and stays silent past that, so the
     * UI must not encourage rapid taps.
     */
    private val _lastCodeSentAt = MutableStateFlow(0L)
    val lastCodeSentAt: StateFlow<Long> = _lastCodeSentAt.asStateFlow()

    /** Clears the one-off auth notice. */
    fun clearNotice() { _notice.value = null }

    private var pendingResetToken: String? = null
    private var pendingPassword: String? = null
    private var resetEmail: String? = null

    /**
     * Runs on app start: restores the session or signs out. Never throws.
     *
     * v1.1.2: the old flow refreshed the token first when it was older
     * than 20 hours, then called me(), then on any failure refreshed
     * AGAIN and called me() a second time: up to 4 slow calls before
     * the app showed anything. Now it tries me() with the saved token
     * first (one call when the token is still good) and refreshes only
     * once, only when the server rejects the token. At most 3 calls,
     * usually 1.
     */
    suspend fun restore() {
        val savedToken = tokens.authToken
        if (savedToken.isNullOrBlank()) {
            _state.value = AuthState(loading = false)
            return
        }
        when (val me = authRepo.me(savedToken)) {
            is AuthCall.Ok -> {
                val u = me.response.user
                tokens.saveAuth(savedToken, u?.name ?: tokens.authName, u?.email ?: tokens.authEmail)
                rememberCreated(u)
                _state.value = AuthState(
                    loading = false, loggedIn = true,
                    name = u?.name ?: tokens.authName ?: "",
                    email = u?.email ?: tokens.authEmail ?: "",
                    createdAtEpochSec = storedCreated()
                )
            }
            is AuthCall.ServerError -> {
                // Token rejected: one refresh attempt, then sign out.
                val refreshed = authRepo.refresh(savedToken)
                val newToken = (refreshed as? AuthCall.Ok)?.response?.token
                var ok = false
                if (!newToken.isNullOrBlank()) {
                    val retry = authRepo.me(newToken)
                    if (retry is AuthCall.Ok) {
                        val u = retry.response.user
                        tokens.saveAuth(newToken, u?.name ?: tokens.authName, u?.email ?: tokens.authEmail)
                        rememberCreated(u)
                        _state.value = AuthState(
                            loading = false, loggedIn = true,
                            name = u?.name ?: tokens.authName ?: "",
                            email = u?.email ?: tokens.authEmail ?: "",
                            createdAtEpochSec = storedCreated()
                        )
                        ok = true
                    }
                }
                if (!ok) signOutLocal()
            }
            AuthCall.NotReady -> {
                // Server unreachable: stay signed in with the stored
                // details so markets still work. Any server call will
                // say accounts are not ready yet when it is tried.
                _state.value = AuthState(
                    loading = false, loggedIn = true,
                    name = tokens.authName ?: "", email = tokens.authEmail ?: "",
                    createdAtEpochSec = storedCreated()
                )
            }
        }
    }

    /** Stores the account creation time when the server sent one. */
    private fun rememberCreated(user: AuthUser?) {
        parseCreatedAt(user?.createdAt)?.let { tokens.authCreatedAt = it }
    }

    /** The stored account creation time, or null when unknown. */
    private fun storedCreated(): Long? = tokens.authCreatedAt.takeIf { it > 0 }

    private fun signOutLocal() {
        tokens.clearAuth()
        tokens.clearTrading()
        _otpPending.value = null
        _resetStep.value = null
        pendingResetToken = null
        pendingPassword = null
        resetEmail = null
        _state.value = AuthState(loading = false)
    }

    /** Returns a plain error message, or null on success (OTP sent). */
    suspend fun signUp(name: String, email: String, password: String): String? {
        val err = authError(name, email, password, true)
        if (err != null) return err
        return when (val r = authRepo.signup(name.trim(), email.trim(), password)) {
            is AuthCall.Ok -> {
                pendingPassword = password
                // The server sent the verification code with signup.
                _lastCodeSentAt.value = System.currentTimeMillis()
                _otpPending.value = OtpPending(email.trim(), "verify")
                null
            }
            is AuthCall.ServerError -> r.message
            AuthCall.NotReady -> AppConfig.SIGNUP_NOT_READY
        }
    }

    /** Returns a plain error message, or null on success (OTP sent). */
    suspend fun logIn(email: String, password: String): String? {
        val err = authError("", email, password, false)
        if (err != null) return err
        return when (val r = authRepo.login(email.trim(), password)) {
            is AuthCall.Ok -> {
                val token = r.response.token
                if (!token.isNullOrBlank()) {
                    val u = r.response.user
                    tokens.saveAuth(token, u?.name, u?.email ?: email.trim())
                    rememberCreated(u)
                    _state.value = AuthState(
                        loading = false, loggedIn = true,
                        name = u?.name ?: "", email = u?.email ?: email.trim(),
                        createdAtEpochSec = storedCreated()
                    )
                    null
                } else {
                    // The server already sent the code with this
                    // response. Do NOT send another one here: the server
                    // invalidates all earlier unused codes for the email
                    // when a new code is issued, so a second send would
                    // kill the code the user just received and loop them
                    // back to "send a new code". An unverified account
                    // gets a verify code (verify_email: true), so the
                    // pending step must carry that purpose or the code
                    // from the email can never match.
                    pendingPassword = password
                    _lastCodeSentAt.value = System.currentTimeMillis()
                    _otpPending.value = OtpPending(email.trim(), loginOtpPurpose(r.response.verifyEmail))
                    null
                }
            }
            is AuthCall.ServerError -> userFacingLoginError(r.message)
            AuthCall.NotReady -> AppConfig.AUTH_SEND_NOT_READY
        }
    }

    /** Verifies the pending OTP code. Returns a plain error, or null. */
    suspend fun verifyOtp(code: String): String? {
        val pending = _otpPending.value ?: return "No code was requested. Try again."
        if (!isValidOtpCode(code)) return "Enter the 6-digit code."
        return when (val r = authRepo.verifyOtp(pending.email, code.trim(), pending.purpose)) {
            is AuthCall.Ok -> when (pending.purpose) {
                "login" -> {
                    val token = r.response.token
                    if (token.isNullOrBlank()) return "Something went wrong. Please try again."
                    val u = r.response.user
                    tokens.saveAuth(token, u?.name, u?.email ?: pending.email)
                    rememberCreated(u)
                    _otpPending.value = null
                    pendingPassword = null
                    _state.value = AuthState(
                        loading = false, loggedIn = true,
                        name = u?.name ?: "", email = u?.email ?: pending.email,
                        createdAtEpochSec = storedCreated()
                    )
                    null
                }
                "reset" -> {
                    val resetToken = r.response.resetToken
                    if (resetToken.isNullOrBlank()) return "Something went wrong. Please try again."
                    pendingResetToken = resetToken
                    resetEmail = pending.email
                    _otpPending.value = null
                    _resetStep.value = pending.email
                    null
                }
                else -> {
                    // v1.1.10: the account is created. Log it for
                    // Analytics (coarse only: just that a signup
                    // happened, never the email or anything
                    // identifying).
                    Analytics.logEvent(
                        AnalyticsEvents.SIGN_UP,
                        mapOf(AnalyticsEvents.PARAM_METHOD to "email")
                    )
                    // Signup verified. Tell the user plainly that
                    // registration is complete, then sign in with the
                    // password just used, which sends the login code.
                    // The login code is a separate step: verify_otp for
                    // "verify" returns no token by design, so a single
                    // signup code cannot land on the dashboard.
                    _otpPending.value = null
                    val pw = pendingPassword
                    pendingPassword = null
                    if (pw.isNullOrBlank()) {
                        // The app restarted between signup and verify,
                        // so the password kept only in memory is gone
                        // and no code was sent. Say to log in, instead
                        // of claiming a code was sent.
                        _notice.value = registrationCompleteNotice(pending.email, passwordPresent = false)
                        return null
                    }
                    _notice.value = registrationCompleteNotice(pending.email, passwordPresent = true)
                    logIn(pending.email, pw)
                }
            }
            // v1.1.5: a wrong code used to surface as "Accounts are not
            // ready yet" because the server's 400 threw inside Retrofit
            // and was swallowed as NotReady. The server message now
            // reaches here; say the code is wrong, in the app's words.
            is AuthCall.ServerError -> userFacingVerifyOtpError(r.message)
            AuthCall.NotReady -> AppConfig.ACCOUNTS_NOT_READY
        }
    }

    /** Sends a fresh code for the pending step. Returns an error, or null. */
    suspend fun resendOtp(): String? {
        val pending = _otpPending.value ?: return "No code was requested. Try again."
        return when (val r = authRepo.sendOtp(pending.email, pending.purpose)) {
            is AuthCall.Ok -> {
                _lastCodeSentAt.value = System.currentTimeMillis()
                null
            }
            is AuthCall.ServerError -> r.message
            AuthCall.NotReady -> AppConfig.AUTH_SEND_NOT_READY
        }
    }

    /** Starts a password reset: sends a code to the email. */
    suspend fun requestPasswordReset(email: String): String? {
        if (!isValidEmail(email)) return "Enter a valid email address."
        return when (val r = authRepo.resetRequest(email.trim())) {
            is AuthCall.Ok -> {
                _lastCodeSentAt.value = System.currentTimeMillis()
                _otpPending.value = OtpPending(email.trim(), "reset")
                null
            }
            is AuthCall.ServerError -> r.message
            AuthCall.NotReady -> AppConfig.AUTH_SEND_NOT_READY
        }
    }

    /** Finishes a password reset with the new password. */
    suspend fun confirmPasswordReset(newPassword: String): String? {
        val email = resetEmail ?: return "Start the reset again."
        val resetToken = pendingResetToken ?: return "Start the reset again."
        if (!isValidNewPassword(newPassword)) return "New password needs at least 8 characters."
        return when (val r = authRepo.resetConfirm(email, resetToken, newPassword)) {
            is AuthCall.Ok -> {
                pendingResetToken = null
                resetEmail = null
                _resetStep.value = null
                null
            }
            is AuthCall.ServerError -> r.message
            AuthCall.NotReady -> AppConfig.ACCOUNTS_NOT_READY
        }
    }

    /** Clears the pending OTP / reset step without signing out. */
    fun clearPending() {
        _otpPending.value = null
        _resetStep.value = null
        _notice.value = null
        pendingResetToken = null
        resetEmail = null
    }

    suspend fun logOut() {
        val token = tokens.authToken
        if (!token.isNullOrBlank()) {
            try { authRepo.logout(token) } catch (e: Exception) { /* best effort */ }
        }
        signOutLocal()
    }
}

/** Price-alerts preference, toggled from Settings. Defaults to on. */
class AlertsStore(private val context: Context) {
    private val enabledKey = booleanPreferencesKey("price_alerts_enabled")

    val enabled: Flow<Boolean> = context.dataStore.data.map { it[enabledKey] ?: true }

    suspend fun setEnabled(enabled: Boolean) {
        context.dataStore.edit { it[enabledKey] = enabled }
    }
}

/** Anonymous voice-feedback opt-in, toggled from voice settings.
 * Off by default: nothing is sent while it is off. */
class VoiceFeedbackStore(private val context: Context) {
    private val enabledKey = booleanPreferencesKey("voice_feedback_enabled")

    val enabled: Flow<Boolean> = context.dataStore.data.map { it[enabledKey] ?: false }

    suspend fun setEnabled(enabled: Boolean) {
        context.dataStore.edit { it[enabledKey] = enabled }
    }
}

class ThemeStore(private val context: Context) {
    private val darkKey = booleanPreferencesKey("dark_mode")
    val darkMode: Flow<Boolean> = context.dataStore.data.map { it[darkKey] ?: false }

    suspend fun setDark(dark: Boolean) {
        context.dataStore.edit { it[darkKey] = dark }
    }
}

/**
 * v1.1.52: where the voice mic lives. Exactly one mic shows at a
 * time: the centred raised button in the tab bar, or the header
 * button. Tab bar is the default (Daniel, 2026-12-08).
 */
enum class MicPosition(val code: String, val label: String) {
    TAB_BAR("tab_bar", "Tab bar"),
    HEADER("header", "Header");

    companion object {
        fun fromCode(code: String?): MicPosition =
            entries.firstOrNull { it.code == code } ?: TAB_BAR
    }
}

class MicPositionStore(private val context: Context) {
    private val positionKey = stringPreferencesKey("mic_position")
    val position: Flow<MicPosition> = context.dataStore.data.map {
        MicPosition.fromCode(it[positionKey])
    }

    suspend fun setPosition(position: MicPosition) {
        context.dataStore.edit { it[positionKey] = position.code }
    }
}

/** Display currency for balances. USD is the default; a choice only
 *  changes how a figure is shown, never its value. */
class CurrencyStore(private val context: Context) {
    private val codeKey = stringPreferencesKey("display_currency")
    val code: Flow<String> = context.dataStore.data.map { it[codeKey] ?: DisplayCurrency.USD.code }

    suspend fun setCode(code: String) {
        context.dataStore.edit { it[codeKey] = DisplayCurrency.fromCode(code).code }
    }
}

/**
 * Default amount for a new trade, in USD. The market screen starts its
 * amount field from this instead of a hardcoded number.
 */
class TradeSizeStore(private val context: Context) {
    private val amountKey = stringPreferencesKey("default_trade_amount")
    val amount: Flow<String> = context.dataStore.data.map { it[amountKey] ?: "10.00" }

    /** Saves the amount only when it is a valid order amount. */
    suspend fun setAmount(amount: String): Boolean {
        if (orderAmountError(amount) != null) return false
        context.dataStore.edit { it[amountKey] = amount.trim() }
        return true
    }
}

/** Cached FX rates (raw JSON + fetch time) so the app does not fetch on
 *  every open. Rates older than FX_RATES_MAX_AGE_MS are refetched. */
class FxRatesStore(private val context: Context) {
    private val jsonKey = stringPreferencesKey("fx_rates_json")
    private val atKey = longPreferencesKey("fx_rates_at_ms")

    val json: Flow<String?> = context.dataStore.data.map { it[jsonKey] }
    val fetchedAtMs: Flow<Long> = context.dataStore.data.map { it[atKey] ?: 0L }

    suspend fun save(json: String, atMs: Long) {
        context.dataStore.edit { it[jsonKey] = json; it[atKey] = atMs }
    }
}

/** Once a minute at most: the recorded forecast values only change
 * once a minute (minutes left), so a record less than a minute after
 * the last one is pure CPU and network. Pure, so the tests can check
 * the rule without a network call. */
fun shouldRecordForecasts(lastRecordMs: Long, nowMs: Long): Boolean =
    nowMs - lastRecordMs >= 60_000

/** Markets tab category. Crypto is the default, always. */
enum class MarketCategory(val code: String, val label: String) {
    CRYPTO("crypto", "Crypto"),
    SPORTS("sports", "Sports");

    companion object {
        fun fromCode(code: String?): MarketCategory =
            entries.firstOrNull { it.code == code } ?: CRYPTO
    }
}

/** The referral code this phone arrived with, if any. It is
 * kept until the wallet link sends it to the server, so a
 * link opened before sign up still counts for the referrer. */
class ReferralRefStore(private val context: Context) {
    private val key = stringPreferencesKey("referral_ref")
    val ref: Flow<String?> = context.dataStore.data.map { it[key] }

    suspend fun save(code: String) {
        context.dataStore.edit { it[key] = code }
    }
}

class MarketCategoryStore(private val context: Context) {
    private val key = stringPreferencesKey("market_category")
    val category: Flow<MarketCategory> =
        context.dataStore.data.map { MarketCategory.fromCode(it[key]) }

    suspend fun setCategory(category: MarketCategory) {
        context.dataStore.edit { it[key] = category.code }
    }
}

/**
 * Cache guard rule as a pure function, so it can be unit tested.
 * A non empty parsed list wins. An empty parsed list never replaces
 * a cached list.
 */
fun <T> nonEmptyOrCached(parsed: List<T>, cached: List<T>?): List<T> =
    if (parsed.isNotEmpty()) parsed else (cached ?: parsed)
