package xyz.prognoslabs.app.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import xyz.prognoslabs.app.BuildConfig
import xyz.prognoslabs.app.data.AlertsStore
import xyz.prognoslabs.app.data.Analytics
import xyz.prognoslabs.app.data.AnalyticsEvents
import xyz.prognoslabs.app.data.AppConfig
import xyz.prognoslabs.app.data.AuthState
import xyz.prognoslabs.app.data.AuthStore
import xyz.prognoslabs.app.data.CurrencyStore
import xyz.prognoslabs.app.data.MicPosition
import xyz.prognoslabs.app.data.MicPositionStore
import xyz.prognoslabs.app.data.cleanRecognizedText
import xyz.prognoslabs.app.data.isNoiseTranscript
import xyz.prognoslabs.app.voice.CloudAsrProvider
import xyz.prognoslabs.app.data.DisplayCurrency
import xyz.prognoslabs.app.data.FX_RATES_MAX_AGE_MS
import xyz.prognoslabs.app.data.FxRates
import xyz.prognoslabs.app.data.FxRatesStore
import xyz.prognoslabs.app.data.GREETING_HELLO_ANSWER
import xyz.prognoslabs.app.data.GREETING_HOW_ARE_YOU_ANSWER
import xyz.prognoslabs.app.data.IGBO_CANNOT_HEAR_YET
import xyz.prognoslabs.app.data.LeaderboardData
import xyz.prognoslabs.app.data.LinkedReturn
import xyz.prognoslabs.app.data.RegisterMessage
import xyz.prognoslabs.app.data.WalletSetupStep
import xyz.prognoslabs.app.data.setupPageUrl
import xyz.prognoslabs.app.data.walletSetupStep
import xyz.prognoslabs.app.data.MarketCategory
import xyz.prognoslabs.app.data.TradingLock
import xyz.prognoslabs.app.data.MarketCategoryStore
import xyz.prognoslabs.app.data.MarketDiskCache
import xyz.prognoslabs.app.model.SportsEvent
import xyz.prognoslabs.app.model.sportsBestAsk
import xyz.prognoslabs.app.model.sportsBestBid
import xyz.prognoslabs.app.model.SportsMarket
import xyz.prognoslabs.app.model.BasketAddOutcome
import xyz.prognoslabs.app.model.BasketPick
import xyz.prognoslabs.app.model.basketAdd
import xyz.prognoslabs.app.model.basketSlipAmountError
import xyz.prognoslabs.app.model.basketSlipQuoteFillable
import xyz.prognoslabs.app.model.basketPickTradeable
import xyz.prognoslabs.app.model.basketRemove
import xyz.prognoslabs.app.model.BasketQuoteBlock
import xyz.prognoslabs.app.model.basketFirstQuoteBlockIndex
import xyz.prognoslabs.app.model.basketMinimumTotalUsdt
import xyz.prognoslabs.app.model.basketPlacedBeforeStop
import xyz.prognoslabs.app.model.basketToggle
import xyz.prognoslabs.app.model.sportsLiveBookUsable
import xyz.prognoslabs.app.model.sportsEventHasPricedMarket
import xyz.prognoslabs.app.model.sportsEventIsLive
import xyz.prognoslabs.app.data.WalletAction
import xyz.prognoslabs.app.data.WalletSurface
import xyz.prognoslabs.app.data.isLiveMarket
import xyz.prognoslabs.app.data.knownWalletAddress
import xyz.prognoslabs.app.data.walletSurfaceDecision
import xyz.prognoslabs.app.data.watchlistSeriesKey
import xyz.prognoslabs.app.data.ClaimItem
import xyz.prognoslabs.app.data.FeeQuote
import xyz.prognoslabs.app.data.SESSION_EXPIRED_MESSAGE
import xyz.prognoslabs.app.data.OrderItem
import xyz.prognoslabs.app.data.ReferralData
import xyz.prognoslabs.app.data.ReferralRefStore
import xyz.prognoslabs.app.data.referralCodeFromUrl
import xyz.prognoslabs.app.data.OtpPending
import xyz.prognoslabs.app.data.PointsData
import xyz.prognoslabs.app.data.PositionItem
import xyz.prognoslabs.app.data.Repository
import xyz.prognoslabs.app.data.resolvePlatformAnswer
import xyz.prognoslabs.app.data.ThemeStore
import xyz.prognoslabs.app.data.TokenStore
import xyz.prognoslabs.app.model.serverMoveAmount
import xyz.prognoslabs.app.model.moveKeyOutcome
import xyz.prognoslabs.app.model.basketSplitAmounts
import xyz.prognoslabs.app.model.MoveKeyOutcome
import xyz.prognoslabs.app.model.MoveIntent
import xyz.prognoslabs.app.data.withdrawSignDataError
import xyz.prognoslabs.app.data.WithdrawSignReply
import xyz.prognoslabs.app.data.TransferDirection
import xyz.prognoslabs.app.data.TransferBalances
import xyz.prognoslabs.app.data.ApiResult
import xyz.prognoslabs.app.data.TradeSizeStore
import xyz.prognoslabs.app.data.TradingRepository
import xyz.prognoslabs.app.data.TradingState
import xyz.prognoslabs.app.data.TradeSide
import xyz.prognoslabs.app.data.TradeVerb
import xyz.prognoslabs.app.data.VoiceConfirmation
import xyz.prognoslabs.app.data.VoiceFeedbackReporter
import xyz.prognoslabs.app.data.VoiceFeedbackStore
import xyz.prognoslabs.app.data.VoiceLanguage
import xyz.prognoslabs.app.data.VoiceHistoryEntry
import xyz.prognoslabs.app.data.VoiceHistoryOutcome
import xyz.prognoslabs.app.data.PendingDisambiguation
import xyz.prognoslabs.app.data.VoiceOrder
import xyz.prognoslabs.app.data.assetMention
import xyz.prognoslabs.app.data.VoiceParseResult
import xyz.prognoslabs.app.data.VoiceQuestion
import xyz.prognoslabs.app.data.VoiceStore
import xyz.prognoslabs.app.data.WatchlistStore
import xyz.prognoslabs.app.data.addVoiceHistory
import xyz.prognoslabs.app.data.buildVoiceFeedbackReport
import xyz.prognoslabs.app.data.changePasswordError
import android.os.SystemClock
import xyz.prognoslabs.app.data.LanguageVocab
import xyz.prognoslabs.app.data.fill
import xyz.prognoslabs.app.data.fetchFxRatesJson
import xyz.prognoslabs.app.data.forecastFor
import xyz.prognoslabs.app.data.formatPnl
import xyz.prognoslabs.app.data.formatVoiceAmount
import xyz.prognoslabs.app.data.isAcceptableLinkedReturn
import xyz.prognoslabs.app.data.isValidWalletAddress
import xyz.prognoslabs.app.data.latestNewsFor
import xyz.prognoslabs.app.data.linkMessageText
import xyz.prognoslabs.app.data.linkPageUrl
import xyz.prognoslabs.app.data.marketShortLabel
import xyz.prognoslabs.app.data.ClientOrderIds
import xyz.prognoslabs.app.data.MIN_BUY_USDT
import xyz.prognoslabs.app.data.OrderFillOutcome
import xyz.prognoslabs.app.data.normalizedWalletAddress
import xyz.prognoslabs.app.data.estimatedShares
import xyz.prognoslabs.app.data.fmtMoney
import xyz.prognoslabs.app.data.fmtOutcomePrice
import xyz.prognoslabs.app.data.fmtShares
import xyz.prognoslabs.app.data.orderAmountError
import xyz.prognoslabs.app.data.orderAmountErrorForBalance
import xyz.prognoslabs.app.data.formatUsdtAmount
import xyz.prognoslabs.app.data.minimumTradeAmount
import xyz.prognoslabs.app.data.tradeAmountMeetsMinimum
import xyz.prognoslabs.app.data.shortOrderRef
import xyz.prognoslabs.app.data.orderFillOutcome
import xyz.prognoslabs.app.data.parseConfirmationForOrder
import xyz.prognoslabs.app.data.walletAddressEquals
import xyz.prognoslabs.app.data.parseBestVoiceUtterance
import xyz.prognoslabs.app.data.parseBestVoiceUtteranceMulti
import xyz.prognoslabs.app.data.parseConfirmation
import xyz.prognoslabs.app.data.parseFxRates
import xyz.prognoslabs.app.data.parseLinkedReturn
import xyz.prognoslabs.app.data.buildReadback
import xyz.prognoslabs.app.data.parseVoiceUtterance
import xyz.prognoslabs.app.data.resendSecondsLeft as resendSecondsLeftFn
import xyz.prognoslabs.app.data.shouldReportVoiceFeedback
import xyz.prognoslabs.app.data.selectTradeSide
import xyz.prognoslabs.app.data.vocabFor
import xyz.prognoslabs.app.data.voiceQuestionParams
import xyz.prognoslabs.app.data.walletAddressType
import xyz.prognoslabs.app.model.ASSET_LABELS
import xyz.prognoslabs.app.model.BookResponse
import xyz.prognoslabs.app.model.ChartResponse
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.NewsFeed
import xyz.prognoslabs.app.model.TickerAsset
import xyz.prognoslabs.app.model.WatchFlag
import xyz.prognoslabs.app.model.parseNum
import java.util.Locale

data class SportsState(
    val loading: Boolean = false,
    val error: Boolean = false,
    val events: List<SportsEvent> = emptyList(),
    val selected: SportsEvent? = null,
    val markets: List<SportsMarket> = emptyList(),
    val marketsLoading: Boolean = false,
    /** v1.1.77: detail markets failed to load. The detail says
     * so with Try again, never a blank page. */
    val marketsError: Boolean = false,
    /** v1.1.77: live events checked for a priced open market,
     * by event id. False labels the card No prices yet. An
     * event not in the map was not checked yet. */
    val pricedByEventId: Map<String, Boolean> = emptyMap(),
    val lastUpdatedMs: Long? = null
)

data class HomeState(
    val loading: Boolean = true,
    val error: Boolean = false,
    val markets: List<Market> = emptyList(),
    val ticker: List<TickerAsset> = emptyList(),
    val flags: List<WatchFlag> = emptyList(),
    val prevPrices: Map<String, Double?> = emptyMap(),
    val learnedScored: Int? = null,
    val news: NewsFeed = NewsFeed(),
    /** When the markets last loaded, for the "Updated" line. */
    val lastUpdatedMs: Long? = null
)

data class DetailState(
    val loading: Boolean = true,
    val market: Market? = null,
    val bookUp: BookResponse? = null,
    val bookDown: BookResponse? = null,
    val chart: ChartResponse? = null,
    /** v1.1.74: true only after a chart load really failed, so the
     * screen shows unavailable with retry, never a skeleton loop. */
    val chartFailed: Boolean = false
)

/** Move and withdraw screen state. */
data class MoneyFlowState(
    val transferBalances: TransferBalances? = null,
    val balancesLoading: Boolean = false,
    val moveIntent: MoveIntent? = null,
    val moveBusy: Boolean = false,
    val moveProcessing: Boolean = false,
    val moveMessage: String? = null,
    val withdrawBusy: Boolean = false,
    val withdrawMessage: String? = null,
    val serverMoveAmount: String? = null,
    val signReply: WithdrawSignReply? = null,
    val signError: String? = null,
    val withdrawReviewReady: Boolean = false
)

data class WalletLinkState(
    val address: String = "",
    val linkedAddress: String? = null,
    val checking: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
    // v1.1.32: the link the app asked the server for. The user opens
    // it in their own wallet browser or copies it; the app never
    // opens a wallet for them.
    val linkUrl: String? = null,
    // v1.1.32: the address the app is waiting to verify. Shown on
    // screen so a mismatch with the signing wallet is visible.
    val pendingAddress: String? = null,
    val setupNeeded: Boolean = false,
    val setupMessage: String? = null,
    val setupTimestamp: String? = null,
    // A register read error is unknown, never registered: setup
    // stays needed with a retry path.
    val setupUnknown: Boolean = false
)

/**
 * The Daily PnL board on the home screen (v1.1.51). Loading
 * shows skeleton rows; Error shows a plain retry. A failed
 * silent refresh keeps the last board instead of dropping to
 * Error, so the board never blanks under the reader.
 */
sealed class LeaderboardUiState {
    object Loading : LeaderboardUiState()
    data class Content(val data: LeaderboardData) : LeaderboardUiState()
    object Error : LeaderboardUiState()
}

/**
 * Prognos Points on the home row and the profile (v1.1.51).
 * NotLinked means no wallet session yet: points need a linked
 * wallet, and the card says so plainly instead of showing a
 * made-up zero.
 */
sealed class PointsUiState {
    object Loading : PointsUiState()
    object NotLinked : PointsUiState()
    data class Content(val data: PointsData) : PointsUiState()
    object Error : PointsUiState()
}

/** The referral card on the profile (v1.1.56). Same shape as
 * points: a linked wallet is needed before a link exists. */
sealed class ReferralUiState {
    object Loading : ReferralUiState()
    object NotLinked : ReferralUiState()
    data class Content(val data: ReferralData) : ReferralUiState()
    object Error : ReferralUiState()
}

/**
 * Voice trading (v1.1.7). What the voice sheet is showing, if
 * anything. The sheet is hosted once, above every screen, so the
 * mic works the same from the markets list and from a market.
 */
sealed class VoiceSheet {
    /** Listening sheet: the words live as the user speaks. */
    object Listening : VoiceSheet()

    /**
     * v1.1.52: capture ended and transcription is running. The
     * sheet switches here the moment the engine reports
     * Transcribing, so the app reacts inside 300 ms of the last
     * word instead of freezing on Listening for the whole ASR
     * wait. [stillWorking] turns true at five seconds.
     * [previousText] keeps the last conversational answer on
     * screen while its follow-up transcribes, so a failed
     * follow-up never throws the answer away (v1.1.14 rule).
     */
    data class Processing(
        val stillWorking: Boolean = false,
        val previousText: String? = null
    ) : VoiceSheet()

    /** Read-back: the order in plain words, answered by voice.
     * v1.1.16: no Confirm / Cancel buttons: you say yes or no out
     * loud, and hanging up cancels. v1.1.48: [contextLines] shows
     * the price, the estimated shares and the trading balance
     * under the read-back, so the yes is an informed one.
     * [note] is a plain extra line under the read-back. */
    data class Confirm(
        val order: VoiceOrder,
        val tradingReady: Boolean,
        val note: String? = null,
        val contextLines: List<String> = emptyList()
    ) : VoiceSheet()

    /** v1.1.14: the order is being placed, visibly inside the sheet:
     * the order card stays on screen with a spinner while the same
     * placeOrder the tap buttons use runs. The sheet never closes
     * mid-execution. */
    data class Executing(val order: VoiceOrder) : VoiceSheet()

    /** v1.1.14: the filled state, still inside the sheet: the order
     * placed (or the plain reason it could not), with the order card
     * above it. No navigating away. v1.1.48: [fillConfirmed] is
     * true only when a fill is proven, by the order reply or by
     * the positions after it; an accepted order with no proven
     * fill says so instead of claiming a fill. */
    data class Executed(
        val order: VoiceOrder,
        val success: Boolean,
        val message: String,
        val fillConfirmed: Boolean = false
    ) : VoiceSheet()

    /** A plain answer, an ask-again, or a refusal. */
    data class Message(val text: String, val isError: Boolean = false) : VoiceSheet()

    /** A conversational answer, with the session still open: the
     * answer shows and the recognizer keeps listening for the
     * follow-up, so the user does not tap the mic again.
     * v1.1.52: [card] carries the big number for balance and
     * price answers, rendered above the answer text. */
    data class Conversation(val text: String, val card: AnswerCard? = null) : VoiceSheet()

    /** No speech recognition on this device. */
    object Unavailable : VoiceSheet()
}

/**
 * v1.1.52: the big-number card above a balance or price answer.
 * The answer text stays the full sentence; the card is the
 * number at a glance. Other answers carry no card.
 */
sealed class AnswerCard {
    data class Balance(val amountText: String) : AnswerCard()
    data class Price(val label: String, val priceText: String) : AnswerCard()
}

/** v1.1.52: coarse per-turn voice timing, buckets only. */
const val VOICE_TIMING_EVENT = "voice_timing"

/**
 * v1.1.52: parameters for the VOICE_TIMING event: the total
 * capture-stop-to-answer bucket and the transcription bucket.
 * Buckets only, never transcript text. Pure.
 */
fun voiceTimingParams(totalMs: Long, transcribeMs: Long): Map<String, String> = mapOf(
    AnalyticsEvents.PARAM_TYPE to "total_" + VoiceEngine.timingBucketMs(totalMs),
    AnalyticsEvents.PARAM_METHOD to "asr_" + VoiceEngine.timingBucketMs(transcribeMs)
)

/**
 * v1.1.52: the one parse-first retry, decided after the first
 * parse. A weak parse (AskAgain or OutOfScope) retries once:
 * as WAV when the first call used Opus, else forced to the
 * Settings language when the detected language differs and the
 * server did not already retry. A clean parse never retries, so
 * a mismatch turn that parses cleanly pays no second call.
 * Pure.
 */
enum class VoiceRetryAction { NONE, FORCE_WAV, FORCE_LANGUAGE }

fun voiceRetryDecision(
    parseIsWeak: Boolean,
    usedOpus: Boolean,
    serverRetried: Boolean,
    detectedLanguage: VoiceLanguage?,
    settingsLanguage: VoiceLanguage
): VoiceRetryAction = when {
    !parseIsWeak -> VoiceRetryAction.NONE
    usedOpus -> VoiceRetryAction.FORCE_WAV
    detectedLanguage != null && detectedLanguage != settingsLanguage && !serverRetried ->
        VoiceRetryAction.FORCE_LANGUAGE
    else -> VoiceRetryAction.NONE
}

/** v1.1.52: a parse weak enough to earn the one retry. Pure. */
fun isWeakVoiceParse(parsed: VoiceParseResult): Boolean =
    parsed is VoiceParseResult.AskAgain || parsed is VoiceParseResult.OutOfScope

/**
 * v1.1.52: data older than this earns an age note on balance
 * and price answers. Under it, the answer stands alone.
 */
const val FRESHNESS_NOTE_AFTER_SECONDS = 15L

/**
 * The age of data stamped at [updatedAtMs], in whole seconds,
 * when it passes the freshness threshold; null when the data
 * is fresh or was never stamped. Pure.
 */
fun freshnessAgeSeconds(updatedAtMs: Long, nowMs: Long): Int? {
    if (updatedAtMs <= 0L) return null
    val ageMs = nowMs - updatedAtMs
    if (ageMs <= FRESHNESS_NOTE_AFTER_SECONDS * 1000L) return null
    return (ageMs / 1000L).toInt()
}

/** Appends the age note to an answer when its data is stale. Pure. */
fun withFreshnessNote(answer: String, updatedAtMs: Long, nowMs: Long, vocab: LanguageVocab): String {
    val age = freshnessAgeSeconds(updatedAtMs, nowMs) ?: return answer
    return answer + " " + fill(vocab.updatedAgoSeconds, "seconds" to age.toString())
}

/** Live per token book state for a sports outcome. */
sealed interface SportsBookState {
    data object Idle : SportsBookState
    data class Loading(val tokenId: String) : SportsBookState
    data class Ready(val tokenId: String, val bestAsk: Double, val fetchedAtMs: Long, val bestBid: Double? = null, val book: BookResponse? = null) : SportsBookState
    data class Unavailable(val tokenId: String) : SportsBookState
}
/** Fee quote state for the sports panel. */
sealed interface FeeQuoteState {
    data object Idle : FeeQuoteState
    data class Loading(val tokenId: String, val amount: String) : FeeQuoteState
    data class Ready(val tokenId: String, val amount: String, val quote: FeeQuote) : FeeQuoteState
    data class Error(val tokenId: String, val amount: String) : FeeQuoteState
}
/**
 * One slip pick's fee quote: the shares it fills, what it
 * costs, and when it was read.
 */
data class SlipQuote(
    val tokenId: String,
    val amount: String,
    val shares: Double?,
    val fillable: Boolean,
    val fetchedAtMs: Long,
    val cost: Double? = null
)
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = Repository(diskCache = MarketDiskCache(app))
    private val marketCategoryStore = MarketCategoryStore(app)
    private val referralRefStore = ReferralRefStore(app)

    /** Crypto or Sports on the Markets tab. Default Crypto. */
    val marketCategory: StateFlow<MarketCategory> = marketCategoryStore.category
        .stateIn(viewModelScope, SharingStarted.Eagerly, MarketCategory.CRYPTO)

    private val _sports = MutableStateFlow(SportsState())
    val sports: StateFlow<SportsState> = _sports.asStateFlow()

    fun setMarketCategory(category: MarketCategory) {
        viewModelScope.launch {
            marketCategoryStore.setCategory(category)
            if (category == MarketCategory.SPORTS) refreshSports()
        }
    }

    /** Loads sports and esports events. Read only, no order calls. */
    fun refreshSports() {
        if (_sports.value.loading) return
        _sports.value = _sports.value.copy(loading = true, error = false)
        viewModelScope.launch {
            try {
                // v1.1.57 cold-start paint: show the disk-cached sports list
                // immediately, then replace it with the network result below.
                if (_sports.value.events.isEmpty()) {
                    val cached = repo.cachedSportsEvents("sports") + repo.cachedSportsEvents("esports")
                    if (cached.isNotEmpty()) {
                        _sports.value = _sports.value.copy(loading = false, error = false, events = cached.distinctBy { it.id })
                    }
                }
                // v1.1.57 first paint: fetch both tags in parallel and publish
                // sports as soon as it lands, instead of waiting for esports.
                val sportsDeferred = async { repo.loadSportsEvents("sports") }
                val esportsDeferred = async {
                    try {
                        repo.loadSportsEvents("esports")
                    } catch (e: Exception) {
                        emptyList()
                    }
                }
                val sports = sportsDeferred.await()
                // v1.1.67: publish once, merged. Publishing sports first
                // and the merged list second made the list reorder
                // twice per refresh: flicker, double text, scroll jump.
                val esports = esportsDeferred.await()
                val merged = (sports + esports)
                    .distinctBy { it.id }
                    .sortedWith(
                        compareByDescending<SportsEvent> { it.live }
                            .thenBy { if (it.startSec > 0) it.startSec else Long.MAX_VALUE }
                    )
                if (merged != _sports.value.events) {
                    _sports.value = _sports.value.copy(
                        loading = false,
                        error = false,
                        events = merged,
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                } else {
                    _sports.value = _sports.value.copy(loading = false, error = false)
                }
                probeLiveSportsPrices(_sports.value.events)
            } catch (e: Exception) {
                _sports.value = _sports.value.copy(
                    loading = false,
                    error = _sports.value.events.isEmpty()
                )
            }
        }
    }

    /**
     * v1.1.77: check each live event for a priced open market,
     * six at a time, so the Live now list can label No prices
     * yet before a tap. The events list carries no prices, so
     * the check reads each live event's markets, the same read
     * the detail makes. A failed check leaves the event
     * unlabelled: unknown is never shown as no prices.
     */
    private suspend fun probeLiveSportsPrices(events: List<SportsEvent>) {
        val nowSec = System.currentTimeMillis() / 1000
        val live = events.filter { sportsEventIsLive(it, nowSec) }
        if (live.isEmpty()) return
        val checked = mutableMapOf<String, Boolean>()
        for (chunk in live.chunked(6)) {
            val results = coroutineScope {
                chunk.map { event ->
                    async {
                        event.id to try {
                            sportsEventHasPricedMarket(
                                repo.loadSportsMarkets(event.id),
                                System.currentTimeMillis() / 1000
                            )
                        } catch (e: Exception) {
                            null
                        }
                    }
                }.map { it.await() }
            }
            for ((id, priced) in results) {
                if (priced != null) checked[id] = priced
            }
            if (checked.isNotEmpty()) {
                _sports.value = _sports.value.copy(
                    pricedByEventId = _sports.value.pricedByEventId + checked
                )
            }
        }
    }

    fun openSportsEvent(event: SportsEvent) {
        _sports.value = _sports.value.copy(
            selected = event,
            markets = emptyList(),
            marketsLoading = true,
            marketsError = false
        )
        loadSportsDetailMarkets(event)
    }

    /** v1.1.77: detail Try again. Reads the markets again in
     * the app. The last markets stay on screen while it loads,
     * so a retry never blanks the page. */
    fun retrySportsEvent() {
        val event = _sports.value.selected ?: return
        _sports.value = _sports.value.copy(
            marketsLoading = true,
            marketsError = false
        )
        loadSportsDetailMarkets(event, forceRefresh = true)
    }

    private fun loadSportsDetailMarkets(
        event: SportsEvent,
        forceRefresh: Boolean = false
    ) {
        viewModelScope.launch {
            try {
                val markets = repo.loadSportsMarkets(event.id, forceRefresh)
                if (_sports.value.selected?.id != event.id) return@launch
                val priced = sportsEventHasPricedMarket(
                    markets, System.currentTimeMillis() / 1000
                )
                _sports.value = _sports.value.copy(
                    markets = markets,
                    marketsLoading = false,
                    marketsError = false,
                    pricedByEventId =
                        _sports.value.pricedByEventId + (event.id to priced)
                )
            } catch (e: Exception) {
                if (_sports.value.selected?.id != event.id) return@launch
                _sports.value = _sports.value.copy(
                    marketsLoading = false,
                    marketsError = true
                )
            }
        }
    }

    fun closeSportsEvent() {
        _sports.value = _sports.value.copy(
            selected = null, markets = emptyList(), marketsError = false
        )
    }

    // v1.1.58 sports basket: picks from several events, one per
    // event, placed as separate trades. No combined odds.
    private val _sportsBasket = MutableStateFlow<List<BasketPick>>(emptyList())
    val sportsBasket: StateFlow<List<BasketPick>> = _sportsBasket.asStateFlow()
    // Fresh fee quotes for the slip picks, keyed by token id.
    private val _sportsSlipQuotes = MutableStateFlow<Map<String, SlipQuote>>(emptyMap())
    val sportsSlipQuotes: StateFlow<Map<String, SlipQuote>> = _sportsSlipQuotes.asStateFlow()
    private var slipQuotesJob: Job? = null

        fun addBasketPick(pick: BasketPick): BasketAddOutcome {
        val result = basketAdd(_sportsBasket.value, pick)
        _sportsBasket.value = result.picks
        return result.outcome
    }

    /** Tapping the picked outcome again takes it off the slip. */
    fun toggleBasketPick(pick: BasketPick): BasketAddOutcome {
        val result = basketToggle(_sportsBasket.value, pick)
        _sportsBasket.value = result.picks
        return result.outcome
    }

    fun removeBasketPick(eventId: String) {
        _sportsBasket.value = basketRemove(_sportsBasket.value, eventId)
    }

    fun clearBasket() {
        _sportsBasket.value = emptyList()
        _sportsSlipQuotes.value = emptyMap()
    }

    /**
     * Loads a fresh fee quote for every slip pick at the one
     * amount, so each win figure comes from a quote that
     * fills in full. A pick that cannot be quoted in full
     * stays on the slip as unavailable.
     */
    fun loadSlipQuotes(amount: String) {
        val picks = _sportsBasket.value
        val state = _tradingState.value
        val session = tokens.tradingSession
        slipQuotesJob?.cancel()
        val splits = basketSplitAmounts(amount, picks.size)
        if (picks.isEmpty() || splits.size != picks.size || state !is TradingState.Ready || session.isNullOrBlank()) {
            _sportsSlipQuotes.value = emptyMap()
            return
        }
        slipQuotesJob = viewModelScope.launch {
            val quotes = picks.mapIndexed { index, pick ->
                async {
                    val amount = String.format(java.util.Locale.US, "%.2f", splits[index])
                    val quote = if (pick.tokenId.isBlank()) {
                        null
                    } else {
                        tradingRepo.loadFeeQuote(
                            state.address, session, pick.tokenId, amount, pick.marketId
                        )
                    }
                    val shares = quote?.shares?.toDoubleOrNull()
                    val cost = quote?.cost?.toDoubleOrNull()
                    SlipQuote(
                        tokenId = pick.tokenId,
                        amount = amount,
                        shares = shares,
                        fillable = basketSlipQuoteFillable(
                            fullyFillable = quote?.fullyFillable,
                            fillableShares = quote?.fillableShares?.toDoubleOrNull(),
                            shares = shares,
                            cost = cost,
                            amount = (amount.toDoubleOrNull() ?: 0.0)
                        ),
                        fetchedAtMs = System.currentTimeMillis(),
                        cost = cost
                    )
                }
            }.map { it.await() }
            _sportsSlipQuotes.value = quotes.associateBy { it.tokenId }
        }
    }

    /**
     * Places the basket after one biometric confirmation. Every
     * pick then trades on its own: its own book check, fee quote
     * and order, at the amount each. Nothing is combined.
     */
    fun requestBasketOrders(totalAmount: String) {
        if (_tradeBusy.value) return
        if (_tradingState.value !is TradingState.Ready) {
            _tradeMessage.value = tradingNotReadyReason(_voiceLanguage.value)
            _tradeMessageIsError.value = true
            return
        }
        if (!TradingLock.sportsTradingOpen) {
            _tradeMessage.value = "Sports trading is closed."
            _tradeMessageIsError.value = true
            return
        }
        val picks = _sportsBasket.value
        val amountError = basketSlipAmountError(
            totalAmount,
            picks.map { minimumTradeAmount(it.price) },
            _balance.value
        )
        if (amountError != null) {
            _tradeMessage.value = amountError
            _tradeMessageIsError.value = true
            return
        }
        val requestId = ++pendingBiometricRequestId
        setPendingBiometricTrade(
            PendingBiometricTrade.Basket(picks = picks, totalAmount = totalAmount)
        )
        _biometricTradeRequest.tryEmit(BiometricTradeRequest(requestId))
    }

        /** One pick's quote-phase result: a block, or clear to place. */
    private data class BasketQuoteResult(
        val block: BasketQuoteBlock?,
        val quote: FeeQuote?,
        val bestAsk: Double
    )

    /**
     * Quotes one pick before anything is placed: live book,
     * fee quote, fillable shares, max price, and the exact
     * quote minimum for this pick's quote price. Any failure
     * blocks the whole slip.
     */
    private suspend fun quoteBasketPick(
        pick: BasketPick,
        totalAmount: String
    ): BasketQuoteResult {
        val failed = BasketQuoteResult(BasketQuoteBlock.QUOTE_FAILED, null, 0.0)
        val state = _tradingState.value
        if (state !is TradingState.Ready) return failed
        val session = tokens.tradingSession
        if (session.isNullOrBlank()) return failed
        if (!TradingLock.sportsTradingOpen) return failed
        if (!basketPickTradeable(pick, System.currentTimeMillis() / 1000)) return failed
        val book = runCatching { repo.loadBook(pick.tokenId) }.getOrNull() ?: return failed
        val bestAsk = book.asks?.let { asks ->
            sportsBestAsk(asks.map { it.price?.toDoubleOrNull() })
        } ?: return failed
        val bestBid = sportsBestBid(book.bids.orEmpty().map { it.price?.toDoubleOrNull() })
        if (!sportsLiveBookUsable(bestBid, bestAsk)) return failed
        val quote = tradingRepo.loadFeeQuote(
            state.address, session, pick.tokenId, totalAmount, pick.marketId
        ) ?: return failed
        val maxPrice = quote.maxPrice.toDoubleOrNull() ?: 0.0
        val amountValue = totalAmount.trim().toDoubleOrNull() ?: return failed
        val fillable = basketSlipQuoteFillable(
            fullyFillable = quote.fullyFillable,
            fillableShares = quote.fillableShares.toDoubleOrNull(),
            shares = quote.shares.toDoubleOrNull(),
            cost = quote.cost.toDoubleOrNull(),
            amount = amountValue
        )
        if (!fillable || (maxPrice > 0.0 && bestAsk > maxPrice)) return failed
        if (!tradeAmountMeetsMinimum(amountValue, quote.price.toDoubleOrNull())) {
            return BasketQuoteResult(BasketQuoteBlock.BELOW_MINIMUM, quote, bestAsk)
        }
        return BasketQuoteResult(null, quote, bestAsk)
    }

    private fun executeBasketOrders(picks: List<BasketPick>, totalAmount: String) {
        if (_tradeBusy.value) return
        _tradeBusy.value = true
        viewModelScope.launch {
            try {
                // Quote every pick first. One blocked quote aborts
                // the whole slip: nothing is placed.
                val splits = basketSplitAmounts(totalAmount, picks.size)
            if (splits.size != picks.size) return@launch
            val splitTexts = splits.map { String.format(java.util.Locale.US, "%.2f", it) }
            val quotes = picks.mapIndexed { index, pick -> quoteBasketPick(pick, splitTexts[index]) }
                val blockIndex = basketFirstQuoteBlockIndex(quotes.map { it.block })
                if (blockIndex >= 0) {
                    val blocked = picks[blockIndex]
                    _tradeMessage.value = when (quotes[blockIndex].block) {
                        BasketQuoteBlock.BELOW_MINIMUM -> {
                            val minimum = minimumTradeAmount(
                                quotes[blockIndex].quote?.price?.toDoubleOrNull()
                            )
                            val minTotal = basketMinimumTotalUsdt(
                                quotes.map { minimumTradeAmount(it.quote?.price?.toDoubleOrNull()) }
                            )
                            "No trades placed. " + blocked.outcomeLabel +
                                " needs at least " + formatUsdtAmount(minimum) +
                                " USDT at its quote price. Stake at least Min total " +
                                formatUsdtAmount(minTotal) + " USDT."
                        }
                        else ->
                            "No trades placed. " + blocked.outcomeLabel +
                                " could not be quoted. Check the prices and try again."
                    }
                    _tradeMessageIsError.value = true
                    return@launch
                }
                // Place in slip order and stop at the first
                // failure. Picks after it are not attempted and
                // stay on the slip.
                val outcomes = mutableListOf<Boolean>()
                for (pick in picks) {
                    val placedPick = placeBasketPick(pick, splitTexts[picks.indexOf(pick)])
                    outcomes += placedPick
                    if (!placedPick) break
                    _sportsBasket.value = basketRemove(_sportsBasket.value, pick.eventId)
                }
                val placed = basketPlacedBeforeStop(outcomes)
                _tradeMessage.value = when {
                    placed == picks.size ->
                        "Slip placed: $placed separate trades. Check your positions for fills."
                    placed == 0 ->
                        "No slip trades placed. Check the prices and try again."
                    else ->
                        "Slip placed $placed of ${picks.size} trades. Stopped at " +
                            picks[placed].outcomeLabel + ". The rest stay on your slip."
                }
                _tradeMessageIsError.value = placed < picks.size
            } finally {
                _tradeBusy.value = false
            }
        }
    }

    /**
     * Places one quoted pick as its own trade. The balance is
     * rechecked first; an accepted order is never retried, so
     * it cannot double. False stops the slip sequence.
     */
    private suspend fun placeBasketPick(pick: BasketPick, totalAmount: String): Boolean {
        val state = _tradingState.value
        if (state !is TradingState.Ready) return false
        val session = tokens.tradingSession
        if (session.isNullOrBlank()) return false
        if (!TradingLock.sportsTradingOpen) return false
        if (orderAmountErrorForBalance(totalAmount, _balance.value) != null) return false
        val clientOrderId = clientOrderIds.idFor(
            "${pick.marketId}|${pick.tokenId}|${TradeSide.UP}|$totalAmount"
        )
        val result = tradingRepo.placeOrder(
            state.address, session, pick.tokenId, TradeSide.UP, totalAmount, clientOrderId,
            marketId = pick.marketId
        )
        if (result.orderId != null || (result.error != null && !result.ambiguous)) {
            clientOrderIds.clear()
        }
        return when (orderFillOutcome(result)) {
            OrderFillOutcome.FAILED, OrderFillOutcome.NO_FILL -> false
            OrderFillOutcome.FILLED,
            OrderFillOutcome.PARTIAL,
            OrderFillOutcome.ACCEPTED_UNCONFIRMED -> {
                loadTradingData(state.address, session)
                true
            }
        }
    }
    val watchlist = WatchlistStore(app)

    /** v1.1.77: picked watchlist coins in picked order.
     * Default BTC, ETH, XRP. Saved on this phone. */
    val watchlistAssets: StateFlow<List<String>> = watchlist.assets
        .stateIn(
            viewModelScope, SharingStarted.Eagerly,
            xyz.prognoslabs.app.data.DEFAULT_WATCHLIST_ASSETS
        )

    /** v1.1.77: coin picked on a Home watchlist card. The
     * Crypto list filters to this coin, open markets first.
     * Null shows every coin. */
    private val _cryptoAssetFilter = MutableStateFlow<String?>(null)
    val cryptoAssetFilter: StateFlow<String?> = _cryptoAssetFilter.asStateFlow()

    fun openCryptoAsset(asset: String) {
        _cryptoAssetFilter.value = asset.trim().uppercase().ifBlank { null }
    }

    fun clearCryptoAssetFilter() {
        _cryptoAssetFilter.value = null
    }
    private val tokens = TokenStore(app)
    private val authStore = AuthStore(app)
    private val tradingRepo = TradingRepository(tokens = tokens)
    private val themeStore = ThemeStore(app)
    private val micPositionStore = MicPositionStore(app)
    private val alertsStore = AlertsStore(app)
    private val currencyStore = CurrencyStore(app)
    private val tradeSizeStore = TradeSizeStore(app)
    private val fxRatesStore = FxRatesStore(app)
    private val voiceFeedbackStore = VoiceFeedbackStore(app)
    // One client for the FX rates fetch and the voice feedback
    // post. The pin set only matches prognoslabs.xyz, so the FX
    // host is unaffected and the feedback post is pinned.
    private val fxClient = OkHttpClient.Builder()
        .certificatePinner(xyz.prognoslabs.app.data.CertificatePins.pinner())
        .build()

    val auth: StateFlow<AuthState> = authStore.state
        .stateIn(viewModelScope, SharingStarted.Eagerly, AuthState())

    val otpPending: StateFlow<OtpPending?> = authStore.otpPending
    val resetStep: StateFlow<String?> = authStore.resetStep

    /** The auth screen's forgot-password form, reachable from Log in. */
    private val _showForgotPassword = MutableStateFlow(false)
    val showForgotPassword: StateFlow<Boolean> = _showForgotPassword.asStateFlow()

    /** Display currency for balances (USD, EUR, GBP, NGN). */
    val displayCurrency: StateFlow<DisplayCurrency> = currencyStore.code
        .map { DisplayCurrency.fromCode(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, DisplayCurrency.USD)

    /** Live FX rates, or null while none have been fetched yet. */
    private val _rates = MutableStateFlow<FxRates?>(null)
    val rates: StateFlow<FxRates?> = _rates.asStateFlow()

    /** Default amount for a new trade, in USD. */
    val defaultTradeAmount: StateFlow<String> = tradeSizeStore.amount
        .stateIn(viewModelScope, SharingStarted.Eagerly, "10.00")

    val darkMode: StateFlow<Boolean> = themeStore.darkMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** v1.1.52: the one visible mic, tab bar or header. */
    val micPosition: StateFlow<MicPosition> = micPositionStore.position
        .stateIn(viewModelScope, SharingStarted.Eagerly, MicPosition.TAB_BAR)

    val alertsEnabled: StateFlow<Boolean> = alertsStore.enabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** The last saved crash report, if the app died on an earlier
     * launch (v1.1.21). Shown in Settings so it can be copied out. */
    private val _lastCrashReport = MutableStateFlow<String?>(null)
    val lastCrashReport: StateFlow<String?> = _lastCrashReport.asStateFlow()

    fun clearCrashReport() {
        CrashReporter.clear(getApplication())
        _lastCrashReport.value = null
    }

    init {
        _lastCrashReport.value = CrashReporter.readLastCrash(getApplication())
    }

    private val _home = MutableStateFlow(HomeState())
    val home: StateFlow<HomeState> = _home.asStateFlow()

    private val _detail = MutableStateFlow(DetailState())
    val detail: StateFlow<DetailState> = _detail.asStateFlow()

    private val _nowSec = MutableStateFlow(System.currentTimeMillis() / 1000)
    val nowSec: StateFlow<Long> = _nowSec.asStateFlow()

    /**
     * v1.1.8: the clock the market screens read, in whole minutes.
     * The per-second clock changes 60 times a minute and every screen
     * collecting it recomposes 60 times a minute; the time-left and
     * forecast text on those screens only changes once a minute, so
     * they read this instead. StateFlow only notifies when the value
     * changes, so collectors recompose at most once a minute. The
     * one-second clock stays for the OTP resend countdown (the one
     * place seconds matter) and for the market countdown text, which
     * reads it through its own small composable so only that one
     * line recomposes each second.
     */
    val nowMinute: StateFlow<Long> = _nowSec
        .map { it / 60 }
        .stateIn(viewModelScope, SharingStarted.Eagerly, System.currentTimeMillis() / 1000 / 60)

    /**
     * Seconds left before "Send a new code" may be tapped again.
     * Counts down from 60 after every code sent (signup, login,
     * reset, resend). 0 means a new code may be asked for.
     */
    val resendSecondsLeft: StateFlow<Long> = combine(
        _nowSec, authStore.lastCodeSentAt
    ) { now, sentAt -> resendSecondsLeftFn(now * 1000, sentAt) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _authBusy = MutableStateFlow(false)
    val authBusy: StateFlow<Boolean> = _authBusy.asStateFlow()

    /** One-off success notes on the auth screens (e.g. password changed). */
    private val _authNotice = MutableStateFlow<String?>(null)
    val authNotice: StateFlow<String?> = _authNotice.asStateFlow()

    /** Settings feedback: a message plus whether it is an error. */
    private val _settingsMessage = MutableStateFlow<String?>(null)
    val settingsMessage: StateFlow<String?> = _settingsMessage.asStateFlow()
    private val _settingsMessageIsError = MutableStateFlow(false)
    val settingsMessageIsError: StateFlow<Boolean> = _settingsMessageIsError.asStateFlow()

    /** The change-password flow finished: the new password is saved. */
    private val _changePasswordDone = MutableStateFlow(false)
    val changePasswordDone: StateFlow<Boolean> = _changePasswordDone.asStateFlow()

    /** Trading availability: locked until the server says otherwise. */
    private val _tradingState = MutableStateFlow<TradingState>(TradingState.Unreachable(tokens.linkedWallet))
    val tradingState: StateFlow<TradingState> = _tradingState.asStateFlow()

    /** When the balance last loaded, for the as-of label on
     * kept data after a failed check. Null until first load. */
    private val _balanceUpdatedAtMs = MutableStateFlow<Long?>(null)
    val balanceUpdatedAtMs: StateFlow<Long?> = _balanceUpdatedAtMs.asStateFlow()

    /** Trading balance in USDT when trading is ready, null otherwise. */
    private val _balance = MutableStateFlow<Double?>(null)
    val balance: StateFlow<Double?> = _balance.asStateFlow()

    /** Vault balance in USDT, shown when it differs from the trading balance. */
    private val _vaultBalance = MutableStateFlow<Double?>(null)
    val vaultBalance: StateFlow<Double?> = _vaultBalance.asStateFlow()

    private val _positions = MutableStateFlow<List<PositionItem>>(emptyList())
    val positions: StateFlow<List<PositionItem>> = _positions.asStateFlow()

    private val _orders = MutableStateFlow<List<OrderItem>>(emptyList())
    val orders: StateFlow<List<OrderItem>> = _orders.asStateFlow()

    /** Plain error when the last trading data load failed. The
     * lists keep their previous values in that case: a failed
     * load must never read as an empty account. */
    private val _tradingDataError = MutableStateFlow<String?>(null)
    val tradingDataError: StateFlow<String?> = _tradingDataError.asStateFlow()

    /** True once the first trading-data load has completed (or the
     * trading state is known to hold no data, e.g. not linked).
     * Empty states wait for this, so loading never reads as empty. */
    private val _tradingDataLoaded = MutableStateFlow(false)
    val tradingDataLoaded: StateFlow<Boolean> = _tradingDataLoaded.asStateFlow()

    /** The Daily PnL board (v1.1.51). */
    private val _leaderboard = MutableStateFlow<LeaderboardUiState>(LeaderboardUiState.Loading)
    val leaderboard: StateFlow<LeaderboardUiState> = _leaderboard.asStateFlow()

    /** Prognos Points (v1.1.51). */
    private val _points = MutableStateFlow<PointsUiState>(PointsUiState.Loading)
    val points: StateFlow<PointsUiState> = _points.asStateFlow()

    private val _referral = MutableStateFlow<ReferralUiState>(ReferralUiState.Loading)
    val referral: StateFlow<ReferralUiState> = _referral.asStateFlow()

    private val _claims = MutableStateFlow<List<ClaimItem>>(emptyList())
    private val _claimsTotal = MutableStateFlow("0")
    val claimsTotal: StateFlow<String> = _claimsTotal
    private val _sportsBook = MutableStateFlow<SportsBookState>(SportsBookState.Idle)
    val sportsBook: StateFlow<SportsBookState> = _sportsBook
    private val _sportsBooks = MutableStateFlow<Map<String, SportsBookState>>(emptyMap())
    val sportsBooks: StateFlow<Map<String, SportsBookState>> = _sportsBooks
    private val _feeQuote = MutableStateFlow<FeeQuoteState>(FeeQuoteState.Idle)
    val feeQuote: StateFlow<FeeQuoteState> = _feeQuote
    val claims: StateFlow<List<ClaimItem>> = _claims.asStateFlow()

    private val _moneyMessage = MutableStateFlow<String?>(null)
    val moneyMessage: StateFlow<String?> = _moneyMessage.asStateFlow()
    private val _moneyMessageIsError = MutableStateFlow(false)
    val moneyMessageIsError: StateFlow<Boolean> = _moneyMessageIsError.asStateFlow()
    private val _moneyBusy = MutableStateFlow(false)
    val moneyBusy: StateFlow<Boolean> = _moneyBusy.asStateFlow()

    /** The account creation time from profile_link, when the
     * auth state does not carry one. Feeds "Trading since". */
    private val _profileLinkCreatedAt = MutableStateFlow<Long?>(null)

    /** When the signed-in account was created, epoch seconds. */
    val tradingSinceEpochSec: StateFlow<Long?> = combine(auth, _profileLinkCreatedAt) { a, linked ->
        a.createdAtEpochSec ?: linked
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Guards the board and points refresh: one at a time. */
    private val boardMutex = Mutex()

    /** The wallet and account pair profile_link last ran for.
     * The link runs once per session for each pair; a new
     * sign-in or a new wallet runs it again. */
    private var profileLinkKey: String? = null
    private var profileLinkInFlight = false

    /** Trade panel: which side is picked per market. The pick stays put. */
    private val _tradeSides = MutableStateFlow<Map<String, TradeSide>>(emptyMap())
    val tradeSides: StateFlow<Map<String, TradeSide>> = _tradeSides.asStateFlow()

    /** Trade feedback on the detail screen: message + whether it is an error. */
    private val _tradeMessage = MutableStateFlow<String?>(null)
    val tradeMessage: StateFlow<String?> = _tradeMessage.asStateFlow()
    private val _tradeMessageIsError = MutableStateFlow(false)
    val tradeMessageIsError: StateFlow<Boolean> = _tradeMessageIsError.asStateFlow()
    private val _tradeBusy = MutableStateFlow(false)
    val tradeBusy: StateFlow<Boolean> = _tradeBusy.asStateFlow()

    private val _link = MutableStateFlow(WalletLinkState(linkedAddress = tokens.linkedWallet))
    val link: StateFlow<WalletLinkState> = _link.asStateFlow()
    // v1.1.65: Connect first asks Link wallet or Create wallet.
    private val _walletChoice = MutableStateFlow(false)
    val walletChoice: StateFlow<Boolean> = _walletChoice.asStateFlow()
    private var walletChoiceAction: String? = null
    private var walletChoiceBasket: String? = null
    fun dismissWalletChoice() { _walletChoice.value = false }
    fun chooseLinkWallet() {
        _walletChoice.value = false
        startWalletConnect(walletChoiceAction, walletChoiceBasket)
    }

    /** URLs the UI should open in the system browser (link page). */
    private val _openBrowser = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val openBrowser: SharedFlow<String> = _openBrowser.asSharedFlow()

    // ---- Voice trading (v1.1.7) ----

    private val voiceStore = VoiceStore(app)
    private val voiceEngine = VoiceEngine(app, CloudAsrProvider())

    /** Voice history: what was said and what happened to each one. */
    private val _voiceHistory = MutableStateFlow(voiceStore.loadHistory())
    val voiceHistory: StateFlow<List<VoiceHistoryEntry>> = _voiceHistory.asStateFlow()

    /** v1.1.12: the voice language, from the phone's language when
     * this build supports it, English otherwise. Recognition and
     * answers follow it. */
    private val _voiceLanguage = MutableStateFlow(voiceEngine.voiceLanguage())
    val voiceLanguage: StateFlow<VoiceLanguage> = _voiceLanguage.asStateFlow()

    /** v1.1.29: the last market the voice showed or traded, so a
     * follow-up ("yes, trade it from there", "trade that one")
     * has a market to trade. The detail screen's market wins when
     * one is open; this is the fallback. Cleared when the call
     * ends, so a later call never trades a stale market. */
    private var lastVoiceMarketId: String? = null

    /** v1.1.31: the question the voice asked when it could not
     * tell two markets apart ("which time?"), so the next thing
     * the user says is parsed as the answer to it instead of
     * starting fresh. Single use: any parse result replaces it,
     * and it is cleared when the call ends. */
    private var voicePendingDisambiguation: PendingDisambiguation? = null

    /** v1.1.33: the last few voice turns, so a follow-up can use
     * the market, side and amount from an earlier turn. Session
     * only: cleared when the call ends. */
    private val voiceMemory = ArrayDeque<VoiceTurnMemory>(5)
    private var lastVoiceSide: TradeSide? = null

    /** v1.1.33: saved sell-on-profit instructions, persisted on
     * the phone so they survive the app closing. */
    private val profitTargets = mutableListOf<ProfitSellTarget>()
    private var pendingProfitSell: ProfitSellTarget? = null
    private var profitSellHit: ProfitSellTarget? = null

    private data class VoiceTurnMemory(
        val userText: String,
        val appAnswer: String,
        val marketId: String?,
        val side: TradeSide?,
        val amountUsd: Double?
    )

    private data class ProfitSellTarget(
        val asset: String,
        val positionLabel: String,
        val marketId: String?,
        val side: TradeSide,
        val targetProfitUsd: Double
    )

    /** True when the phone's language is one this build supports
     * for voice. When false the app says so plainly and listens
     * in English. */
    private val _deviceLanguageSupported = MutableStateFlow(voiceEngine.deviceLanguageSupported())
    val deviceLanguageSupported: StateFlow<Boolean> = _deviceLanguageSupported.asStateFlow()

/** Live mic amplitude (0f..1f) for waveform animation. */
private val _voiceAudioLevel = MutableStateFlow(0f)
val voiceAudioLevel: StateFlow<Float> = _voiceAudioLevel.asStateFlow()

/** Watchdog timer so the sheet never gets stuck on "Listening...". */
private var listenWatchdogJob: Job? = null

/**
 * v1.1.52: the transcription watchdog. At five seconds the
 * Processing sheet gains its still-working note; at fourteen
 * seconds the turn ends on the plain ask-again path instead of
 * hanging on a slow transcription. The capture watchdog above
 * stays 35 seconds.
 */
private var transcriptionWatchdogJob: Job? = null

/** In-app language override, persisted in VoiceStore. */
fun setVoiceLanguage(language: VoiceLanguage, persist: Boolean = true) {
    voiceEngine.setLanguageOverride(language)
    _voiceLanguage.value = language
    _deviceLanguageSupported.value = true
    if (persist) voiceStore.saveVoiceLanguage(language.code)
}

    /** Opt-in anonymous failed-phrase reporting (22 Nov):
     * off by default, one toggle in voice settings. */
    val voiceFeedbackOptIn: StateFlow<Boolean> = voiceFeedbackStore.enabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** The reporter posts failed phrases in the background; the
     * post is plain OkHttp, and any failure is swallowed. */
    private val voiceFeedbackReporter = VoiceFeedbackReporter { url, json ->
        val body = json.toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url(url).post(body).build()
        fxClient.newCall(request).execute().close()
    }

    /** The voice sheet showing now, if any. */
    private val _voiceSheet = MutableStateFlow<VoiceSheet?>(null)
    val voiceSheet: StateFlow<VoiceSheet?> = _voiceSheet.asStateFlow()

    /** The words heard so far, shown live in the listening sheet. */
    private val _voiceListeningText = MutableStateFlow("")
    val voiceListeningText: StateFlow<String> = _voiceListeningText.asStateFlow()

    /** A route the voice asked the app to open (a market or a tab).
     * The activity collects it, navigates, then clears it. */
    private val _voiceNavRequest = MutableStateFlow<String?>(null)
    val voiceNavRequest: StateFlow<String?> = _voiceNavRequest.asStateFlow()

    /** Clears a navigation request after the activity has acted on it. */
    fun clearVoiceNavRequest() {
        _voiceNavRequest.value = null
    }

    /** The activity collects this and asks for the mic permission. */
    private val _voicePermissionNeeded = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val voicePermissionNeeded: SharedFlow<Unit> = _voicePermissionNeeded.asSharedFlow()

    private var voicePendingStart = false

    /** One client order id per confirmed order intent, reused on
     * a retry of the same intent so the retry cannot place a
     * second order. */
    private val clientOrderIds = ClientOrderIds()

    /** Whether the last order call proved a fill. Read by the
     * voice path right after its order call finishes. */
    private var lastOrderFillConfirmed = false

    /** The confirm card is listening for a spoken yes or no. Two
     * unclear tries, then listening stops and the card waits for
     * the user to hang up: there are no tap buttons on the call
     * screen. */
    private var awaitingConfirmation = false
    private var confirmUnclearTries = 0
    private val _confirmListening = MutableStateFlow(false)
    val confirmListening: StateFlow<Boolean> = _confirmListening.asStateFlow()

    /** Guards stale engine events when a new listen starts. */
    private var voiceSession = 0

    /**
     * v1.1.14: silent misses in a row (the recognizer heard nothing)
     * while a voice session is open. A quiet room is not a reason to
     * hang up: the session listens again a few times before it gives
     * the user a message. Reset by anything heard.
     */
    private var voiceSilentErrors = 0

    /**
     * v1.1.25: breath or room-noise transcripts in a row ("The", ".")
     * while a voice session is open. These are not speech, so they
     * listen again quietly instead of showing "say it again" for a
     * breath. After several in a row the message shows once and the
     * session stops, so the mic never restarts forever unheard.
     * Reset by anything really heard.
     */
    private var voiceNoiseRestarts = 0

    private var refreshJob: Job? = null

    /** Guards refreshAll: one refresh at a time, never overlapping. */
    private val refreshMutex = Mutex()

    /** Guards one detail refresh at a time while live polling runs. */
    private val detailMutex = Mutex()

    /** Live polling for the open market detail screen, if any. */
    private var detailPollJob: Job? = null
    private var detailPollId: String? = null

    init {
        voiceStore.loadVoiceLanguage()?.let { setVoiceLanguage(it, persist = false) }
        viewModelScope.launch { authStore.restore() }
        // v1.1.51: tie the account to the linked wallet once
        // both are present, on sign-in and on app start alike.
        // maybeProfileLink throttles itself to once per pair.
        viewModelScope.launch {
            auth.collect { state ->
                if (state.loggedIn) {
                    maybeProfileLink()
                } else if (!state.loading) {
                    profileLinkKey = null
                    _profileLinkCreatedAt.value = null
                }
            }
        }
        // One-off auth notices (e.g. "Registration complete") come
        // from the store; show them on the auth screens.
        viewModelScope.launch {
            authStore.notice.collect { if (it != null) _authNotice.value = it }
        }
        viewModelScope.launch {
            while (true) {
                _nowSec.value = System.currentTimeMillis() / 1000
                delay(1000)
            }
        }
        refreshRates()
        loadProfitTargets()
        // v1.1.2: show the last real data instantly, then refresh in
        // the background. The old code started with a full network
        // refresh and a spinner, so the first screen took 10+ seconds.
        viewModelScope.launch {
            val cachedMarkets = repo.cachedMarkets()
            val cachedTicker = repo.cachedTicker()
            if (!cachedMarkets.isNullOrEmpty() || !cachedTicker.isNullOrEmpty()) {
                _home.value = HomeState(
                    loading = false, error = false,
                    markets = cachedMarkets ?: emptyList(),
                    ticker = cachedTicker ?: emptyList(),
                    flags = emptyList(), prevPrices = emptyMap(), learnedScored = null
                )
            }
            refreshAll()
        }
        refreshJob = viewModelScope.launch {
            while (true) {
                delay(30_000)
                refreshAll(silent = true)
            }
        }
        // v1.1.2: prices tick fast. The ticker call is one small
        // request (~1.5s, under 1 KB), so it refreshes every 10s
        // while the heavy markets list stays on the 30s tick. The
        // price strip on every screen updates without waiting for
        // the slow markets call.
        viewModelScope.launch {
            while (true) {
                delay(10_000)
                val ticker = runCatching { repo.loadTicker() }.getOrNull()
                if (ticker != null) {
                    _home.value = _home.value.copy(ticker = ticker)
                    tickerUpdatedAtMs = System.currentTimeMillis()
                }
                checkProfitTargets()
            }
        }
    }

    // ---- Auth (server) ----

    // v1.1.60: every auth step clears busy in finally and shows a
    // plain error on any unexpected failure. A stuck busy flag made
    // the login button look dead with no message.
    private fun runAuth(block: suspend () -> String?) {
        if (_authBusy.value) return
        _authBusy.value = true
        viewModelScope.launch {
            try {
                _authError.value = block()
            } catch (e: Exception) {
                _authError.value = "We could not reach the account server. Check your connection and try again."
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun signUp(name: String, email: String, password: String) {
        runAuth { authStore.signUp(name, email, password) }
    }

    fun logIn(email: String, password: String) {
        runAuth { authStore.logIn(email, password) }
    }

    fun verifyOtp(code: String) {
        runAuth { authStore.verifyOtp(code) }
    }

    fun resendOtp() {
        runAuth { authStore.resendOtp() }
    }

    fun requestPasswordReset(email: String) {
        runAuth { authStore.requestPasswordReset(email) }
    }

    /** Shows the forgot-password form on the Log in screen. */
    fun showForgotPassword() {
        _showForgotPassword.value = true
        _authError.value = null
        authStore.clearNotice()
        _authNotice.value = null
    }

    /** Hides the forgot-password form, back to Log in. */
    fun hideForgotPassword() {
        _showForgotPassword.value = false
        _authError.value = null
    }

    fun confirmPasswordReset(newPassword: String, confirm: String) {
        viewModelScope.launch {
            if (newPassword != confirm) {
                _authError.value = "New passwords do not match."
                return@launch
            }
            _authBusy.value = true
            try {
                val err = authStore.confirmPasswordReset(newPassword)
                _authError.value = err
                if (err == null) {
                    _authNotice.value = "Password changed. Log in with your new password."
                    _showForgotPassword.value = false
                }
            } catch (e: Exception) {
                _authError.value = "We could not reach the account server. Check your connection and try again."
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun clearAuthNotice() {
        _authNotice.value = null
    }

    fun cancelOtp() {
        authStore.clearPending()
        _authError.value = null
    }

    fun logOut() {
        viewModelScope.launch {
            authStore.logOut()
            _balance.value = null
            _vaultBalance.value = null
            _positions.value = emptyList()
            _orders.value = emptyList()
            _claims.value = emptyList()
            _claimsTotal.value = "0"
            _balanceUpdatedAtMs.value = null
            balanceUpdatedAtMsInternal = 0L
            _tradingState.value = TradingState.Unreachable()
            _tradingDataLoaded.value = false
            _link.value = WalletLinkState()
            // v1.1.51: points belong to the signed-in wallet, so
            // they clear with the session. The board reloads
            // without a reader row.
            _points.value = PointsUiState.NotLinked
            // v1.1.64: referral, money and basket belong to the
            // signed-in user. Clear them so the next sign-in on
            // this phone never sees the last user's state.
            _referral.value = ReferralUiState.NotLinked
            _money.value = MoneyFlowState()
            _moneyScreen.value = null
            _moneyMessage.value = null
            _moneyMessageIsError.value = false
            _sportsBasket.value = emptyList()
            pendingAfterLink = null
            pendingBasketAmount = null
            pendingMoveRetry = null
            pendingMoveFromWithdraw = false
            profileLinkKey = null
            _profileLinkCreatedAt.value = null
            refreshLeaderboardAndPoints()
        }
    }

    /**
     * Change password, as its own request flow (v1.1.12: no longer a
     * section on the profile page). The server has no
     * change-password call, so it goes through the reset flow: a
     * code goes to the signed-in email, then the code step, then
     * the new password. There is no current password check: the
     * code sent to the account email is the check.
     */

    /** Step 1: a code goes to the signed-in email. */
    fun requestChangePasswordCode() {
        viewModelScope.launch {
            val email = auth.value.email
            if (email.isBlank()) {
                _settingsMessage.value = "Please sign in again."
                _settingsMessageIsError.value = true
                return@launch
            }
            _settingsMessage.value = null
            val err = authStore.requestPasswordReset(email)
            if (err != null) {
                _settingsMessage.value = err
                _settingsMessageIsError.value = true
            } else {
                _settingsMessage.value = "A code was sent to $email. Enter it below."
                _settingsMessageIsError.value = false
            }
        }
    }

    /** Step 2: the code from the email. A wrong code is a plain
     * message, not a dead end: the user can try again. */
    fun verifyChangePasswordCode(code: String) {
        viewModelScope.launch {
            _settingsMessage.value = null
            val err = authStore.verifyOtp(code)
            if (err != null) {
                _settingsMessage.value = err
                _settingsMessageIsError.value = true
            }
        }
    }

    /** Step 3: the new password, after the code was verified. */
    fun saveNewPasswordAfterChange(newPassword: String, confirm: String) {
        viewModelScope.launch {
            val err = changePasswordError(true, newPassword, confirm)
            if (err != null) {
                _settingsMessage.value = err
                _settingsMessageIsError.value = true
                return@launch
            }
            val resetErr = authStore.confirmPasswordReset(newPassword)
            if (resetErr != null) {
                _settingsMessage.value = resetErr
                _settingsMessageIsError.value = true
            } else {
                _settingsMessage.value = null
                _changePasswordDone.value = true
            }
        }
    }

    /** Leaves the change-password flow: clears the code state and
     * the done flag, so the next visit starts fresh. */
    fun clearChangePasswordFlow() {
        authStore.clearPending()
        _settingsMessage.value = null
        _changePasswordDone.value = false
    }

    fun clearSettingsMessage() {
        _settingsMessage.value = null
    }

    fun setAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch { alertsStore.setEnabled(enabled) }
    }

    /** Display currency for balances. Only changes how figures are
     *  shown; every amount is still stored in USD. */
    fun setDisplayCurrency(code: String) {
        viewModelScope.launch {
            currencyStore.setCode(code)
            if (DisplayCurrency.fromCode(code) != DisplayCurrency.USD) refreshRates()
        }
    }

    /** Default amount for a new trade. Returns an error, or null. */
    fun setDefaultTradeAmount(amount: String, onDone: (String?) -> Unit = {}) {
        viewModelScope.launch {
            val err = orderAmountError(amount)
            if (err != null) {
                _settingsMessage.value = err
                _settingsMessageIsError.value = true
                onDone(err)
                return@launch
            }
            val ok = tradeSizeStore.setAmount(amount)
            if (ok) {
                _settingsMessage.value = "Default trade size saved."
                _settingsMessageIsError.value = false
                onDone(null)
            } else {
                _settingsMessage.value = "That amount could not be saved."
                _settingsMessageIsError.value = true
                onDone("That amount could not be saved.")
            }
        }
    }

    /**
     * Loads FX rates: cached ones first (they are good for an hour),
     * then a live fetch when the cache is stale or missing. If the
     * fetch fails, the cached rates (if any) stay and balances keep
     * showing in USD rather than a made-up conversion.
     *
     * v1.1.8: the DataStore reads and the JSON parse used to run on
     * the main thread; they now run on IO, and a refresh already
     * running is not started again.
     */
    private var ratesJob: Job? = null

    fun refreshRates() {
        if (ratesJob?.isActive == true) return
        ratesJob = viewModelScope.launch(Dispatchers.IO) {
            val cachedJson = fxRatesStore.json.first()
            val cachedAt = fxRatesStore.fetchedAtMs.first()
            val cached = cachedJson?.let { parseFxRates(it, cachedAt) }
            if (cached != null) _rates.value = cached
            val now = System.currentTimeMillis()
            if (cached != null && now - cached.fetchedAtMs < FX_RATES_MAX_AGE_MS) return@launch
            val json = fetchFxRatesJson(fxClient) ?: return@launch
            val fresh = parseFxRates(json, System.currentTimeMillis()) ?: return@launch
            _rates.value = fresh
            fxRatesStore.save(json, fresh.fetchedAtMs)
        }
    }

    fun clearAuthError() {
        _authError.value = null
    }

    fun toggleDarkMode() {
        viewModelScope.launch { themeStore.setDark(!darkMode.value) }
    }

    /** Sets dark mode to an explicit value. The Settings switch
     * passes its new checked value here instead of toggling:
     * negating the state flow races a persisted value still
     * loading from DataStore and can turn dark back off. */
    fun setDarkMode(dark: Boolean) {
        viewModelScope.launch { themeStore.setDark(dark) }
    }

    fun setMicPosition(position: MicPosition) {
        viewModelScope.launch { micPositionStore.setPosition(position) }
    }

    // ---- Markets ----

    /**
     * v1.1.2: the four home calls used to run one after another
     * (~11s: markets 7s, ticker 1.5s, watchdog 1s, learning 1s) and
     * the first load wiped the screen to a spinner. Now they run in
     * parallel, each piece is published as soon as it arrives (prices
     * first, ~1.5s), the screen is never wiped while it already shows
     * data, and a refresh already running is not started again (the
     * 30s ticker used to pile refreshes up when the server was slow).
     */
    fun refreshAll(silent: Boolean = false) {
        viewModelScope.launch {
            if (!refreshMutex.tryLock()) return@launch
            try {
                val hadData = _home.value.markets.isNotEmpty()
                if (!silent && !hadData) _home.value = _home.value.copy(loading = true, error = false)
                coroutineScope {
                    val marketsJob = async { runCatching { repo.loadMarkets() }.getOrNull() }
                    val tickerJob = async { runCatching { repo.loadTicker() }.getOrNull() }
                    val flagsJob = async { runCatching { repo.loadWatchdog() }.getOrNull() }
                    val scoredJob = async { runCatching { repo.loadLearningScored() }.getOrNull() }
                    // v1.1.3: the forecast reads the headlines and the
                    // mood, so the news loads here too, in parallel.
                    // A failed news fetch leaves the last headlines in
                    // place; the forecast simply skips the news part.
                    val newsJob = async { runCatching { repo.loadNews() }.getOrNull() }
                    // v1.1.51: the Daily PnL board and Prognos
                    // Points ride the same 30s home cadence, in
                    // parallel with the market loads. A failure
                    // keeps the last board on screen.
                    val boardJob = async { runCatching { refreshLeaderboardAndPoints() } }
                    // Prices first: the ticker answers in ~1.5s while
                    // the markets list can take ~7s server-side.
                    tickerJob.await()?.let { ticker ->
                        _home.value = _home.value.copy(ticker = ticker)
                        tickerUpdatedAtMs = System.currentTimeMillis()
                        // v1.1.14: the top movers come from the ticker,
                        // so the dashboard shows them as soon as the
                        // ticker is in. The old code left the
                        // full-screen spinner up until the slow
                        // markets call finished too, hiding the
                        // movers behind it for seconds.
                        _home.value = _home.value.copy(loading = false)
                    }
                    newsJob.await()?.let { news ->
                        _home.value = _home.value.copy(news = news)
                    }
                    val markets = marketsJob.await()
                    if (markets != null) {
                        val prev = _home.value.markets.associate { it.id to it.p0 }
                        _home.value = _home.value.copy(
                            markets = markets,
                            prevPrices = prev,
                            lastUpdatedMs = System.currentTimeMillis()
                        )
                        // v1.1.77: old saved 5 minute market ids
                        // whose window ended are pruned on load.
                        // The watchlist itself is picked coins.
                        val liveIds = markets
                            .filter { isLiveMarket(it, System.currentTimeMillis() / 1000) }
                            .map { it.id }.toSet()
                        viewModelScope.launch {
                            runCatching { watchlist.pruneLegacyIds(liveIds) }
                        }
                        // v1.1.8: the forecast read runs off the main
                        // thread; it used to run on it, one string
                        // build per market on every refresh.
                        viewModelScope.launch(Dispatchers.Default) { repo.recordForecasts(markets) }
                    }
                    flagsJob.await()?.let { flags ->
                        _home.value = _home.value.copy(flags = flags)
                    }
                    scoredJob.await()?.let { scored ->
                        _home.value = _home.value.copy(learnedScored = scored)
                    }
                    boardJob.await()
                    _home.value = _home.value.copy(
                        loading = false,
                        error = markets == null && _home.value.markets.isEmpty()
                    )
                }
                refreshTrading()
            } finally {
                refreshMutex.unlock()
            }
        }
    }

    fun loadDetail(id: String) {
        viewModelScope.launch {
            val listed = _home.value.markets.find { it.id == id }
            // v1.1.8: the books and chart are cached (see Repository),
            // so reopening a market shows the last real data at once
            // instead of a spinner, then refreshes in the background.
            // The market itself comes from the list when it is there:
            // the 30s home refresh keeps it fresh, so opening a market
            // no longer spends a network call on a market the list
            // already has. A deep link with no listed market still
            // fetches it.
            val upToken = listed?.outcomes?.getOrNull(0)?.tokenId
            val downToken = listed?.outcomes?.getOrNull(1)?.tokenId
            val cachedUp = upToken?.let { repo.cachedBook(it) }
            val cachedDown = downToken?.let { repo.cachedBook(it) }
            val cachedChart = repo.cachedChart(id)
            if (listed != null && (cachedUp != null || cachedDown != null || cachedChart != null)) {
                _detail.value = DetailState(
                    loading = false, market = listed,
                    bookUp = cachedUp, bookDown = cachedDown, chart = cachedChart
                )
            } else {
                _detail.value = DetailState(loading = true, market = listed)
            }
            // v1.1.2: market, both books and chart used to load one
            // after another (~4s). They now run in parallel; the
            // books use the listed market's token ids, which are the
            // same ones the fresh market carries.
            coroutineScope {
                val marketJob = async { if (listed == null) repo.loadMarket(id) else null }
                val upJob = async { upToken?.let { repo.loadBook(it) } }
                val downJob = async { downToken?.let { repo.loadBook(it) } }
                val chartJob = async { repo.loadChart(id) }
                val m = marketJob.await() ?: listed
                val loadedChart = chartJob.await()
                _detail.value = DetailState(
                    loading = false, market = m,
                    bookUp = upJob.await() ?: _detail.value.bookUp,
                    bookDown = downJob.await() ?: _detail.value.bookDown,
                    chart = loadedChart ?: _detail.value.chart,
                    chartFailed = loadedChart == null && _detail.value.chart == null
                )
            }
        }
    }

    /**
     * Live ticking for the open market screen. While a market is
     * open, its price, chart and both books re-fetch every 5 seconds
     * and the screen updates as the data arrives. There is no
     * websocket: api.php is plain request/response PHP on shared
     * hosting, so 5-second polling is the fastest real option, and
     * each tick is four parallel calls (~2s worst case). Polling
     * starts when the screen opens and stops the moment it closes,
     * so it never runs in the background or on other screens.
     */
    fun startDetailPolling(id: String) {
        if (detailPollId == id && detailPollJob?.isActive == true) return
        stopDetailPolling()
        detailPollId = id
        detailPollJob = viewModelScope.launch {
            while (true) {
                delay(5_000)
                refreshDetail(id)
            }
        }
    }

    fun stopDetailPolling() {
        detailPollJob?.cancel()
        detailPollJob = null
        detailPollId = null
    }

    /** One live tick: market, chart and both books in parallel. */
    private suspend fun refreshDetail(id: String) {
        if (!detailMutex.tryLock()) return
        try {
            val listed = _home.value.markets.find { it.id == id }
            val curUp = _detail.value.bookUp
            val curDown = _detail.value.bookDown
            coroutineScope {
                val marketJob = async { runCatching { repo.loadMarket(id) }.getOrNull() }
                val chartJob = async { runCatching { repo.loadChart(id) }.getOrNull() }
                val upJob = async {
                    if (listed != null) runCatching { repo.loadBook(listed.outcomes[0].tokenId) }.getOrNull() ?: curUp else curUp
                }
                val downJob = async {
                    if (listed != null) runCatching { repo.loadBook(listed.outcomes[1].tokenId) }.getOrNull() ?: curDown else curDown
                }
                marketJob.await()?.let { m -> _detail.value = _detail.value.copy(market = m) }
                val tickChart = chartJob.await()
                if (tickChart != null) {
                    _detail.value = _detail.value.copy(chart = tickChart, chartFailed = false)
                } else if (_detail.value.chart == null) {
                    _detail.value = _detail.value.copy(chartFailed = true)
                }
                _detail.value = _detail.value.copy(bookUp = upJob.await(), bookDown = downJob.await())
            }
        } finally {
            detailMutex.unlock()
        }
    }

    /**
     * v1.1.77: the star saves the coin, not the 5 minute
     * market id. The next window for that coin stays watched.
     */
    fun toggleWatch(market: Market) {
        val asset = watchlistSeriesKey(market) ?: return
        toggleWatchAsset(asset)
    }

    /** Edit sheet tap: add or remove one picked coin. Only
     * coins the ticker offers can be added. */
    fun toggleWatchAsset(asset: String) {
        val available = _home.value.ticker.map { it.asset }
        viewModelScope.launch { watchlist.toggleAsset(asset, available) }
    }

    // ---- Trading ----

    /**
     * Last trading-state check, so the automatic 30s refresh does not
     * re-check a linked wallet every 30 seconds: trading is closed
     * and the state barely changes. Link and order flows force a
     * fresh check.
     */
    private var lastTradingCheckMs = 0L

    /**
     * v1.1.52: when the balance and the ticker last loaded, so
     * voice answers can label stale data instead of presenting
     * it as current. Set where each load completes.
     */
    private var balanceUpdatedAtMsInternal = 0L
    private var tickerUpdatedAtMs = 0L

    /** Try again means now: force the trading check past the
     * 60s throttle, then refresh the rest. v1.1.76: Try again
     * called refreshAll, which throttled the check it promised. */
    fun retryTrading() {
        refreshTrading(force = true)
        refreshAll()
    }

    fun refreshTrading(force: Boolean = false) {
        // v1.1.81: returning from the browser refreshes trading;
        // claim the app session first if a link is pending.
        pollLinkClaim()
        if (!force) {
            val now = System.currentTimeMillis()
            if (now - lastTradingCheckMs < 60_000) return
            lastTradingCheckMs = now
        } else {
            lastTradingCheckMs = System.currentTimeMillis()
        }
        viewModelScope.launch {
            val reachable = _home.value.markets.isNotEmpty() || !_home.value.error
            val state = tradingRepo.tradingState(serverReachable = reachable)
            _tradingState.value = state
            if (state is TradingState.Ready) {
                loadTradingData(state.address, tokens.tradingSession ?: "")
                // v1.1.51: a fresh wallet link is the other half
                // of the profile link pair.
                maybeProfileLink()
            } else if (state is TradingState.NotLinked) {
                // The server says no wallet is linked. Last data
                // belongs to no wallet here, so it clears.
                _balance.value = null
                _vaultBalance.value = null
                _positions.value = emptyList()
                _orders.value = emptyList()
                _claims.value = emptyList()
                _claimsTotal.value = "0"
                _balanceUpdatedAtMs.value = null
                balanceUpdatedAtMsInternal = 0L
                _tradingDataError.value = null
                _tradingDataLoaded.value = true
            } else {
                // v1.1.77: one failed check, or a linked wallet
                // with no session yet, keeps the last balance,
                // Vault, positions, orders and claims. Clearing
                // them read as an empty account. The screens
                // label kept data with when it loaded.
                _tradingDataError.value =
                    "Trading unavailable. Check your connection and try again."
                _tradingDataLoaded.value = true
            }
        }
    }

    private suspend fun loadTradingData(address: String, session: String) {
        if (session.isBlank()) return
        // v1.1.2: balance, positions and orders used to load one after
        // another; they now run in parallel.
        // v1.1.48: a failed load keeps the previous values and sets
        // a plain error. Showing empty lists for a failed load
        // reads as an empty account, which is false.
        coroutineScope {
            val balanceJob = async { tradingRepo.loadBalances(address, session) }
            val positionsJob = async { tradingRepo.loadPositions(address, session) }
            val ordersJob = async { tradingRepo.loadOrders(address, session) }
            val claimsJob = async { tradingRepo.loadClaims(address, session) }
            val balances = balanceJob.await()
            val positions = positionsJob.await()
            val orders = ordersJob.await()
            if (balances == null || positions == null || orders == null) {
                _tradingDataError.value =
                    "Your trading data could not be loaded. Try again in a moment."
                _tradingDataLoaded.value = true
                return@coroutineScope
            }
            _tradingDataError.value = null
            _balance.value = balances.trading
            balanceUpdatedAtMsInternal = System.currentTimeMillis()
            _balanceUpdatedAtMs.value = balanceUpdatedAtMsInternal
            _vaultBalance.value = balances.vault
            _positions.value = positions
            _orders.value = orders
            // Claims load beside the rest. A failed claims load
            // keeps the last list and never blanks the account.
            claimsJob.await()?.let { data ->
                if (data.sessionExpired) {
                    _moneyMessage.value = SESSION_EXPIRED_MESSAGE
                    _moneyMessageIsError.value = true
                } else {
                    _claims.value = data.claims
                    _claimsTotal.value = data.totalClaimableAmount
                }
            }
            _tradingDataLoaded.value = true
        }
    }

    /**
     * Loads the Daily PnL board and Prognos Points (v1.1.51).
     * Runs on the 30s home cadence and on screen entry. The
     * board loads with the wallet when one is linked, so the
     * reader's row and standing can show; points need the
     * wallet session. A failed load keeps the last content on
     * screen and only reads as an error when nothing has loaded
     * yet. One refresh at a time.
     */
    suspend fun refreshLeaderboardAndPoints() {
        if (!boardMutex.tryLock()) return
        try {
            // v1.1.77: one identity source. A known wallet with
            // no session reads unavailable, never Link wallet.
            val address = knownWalletAddress(
                _tradingState.value, _link.value.linkedAddress
            )
            val session = tokens.tradingSession?.takeIf { it.isNotBlank() }
            coroutineScope {
                val boardJob = async {
                    tradingRepo.loadLeaderboard(
                        address = if (session != null) address else null,
                        session = session
                    )
                }
                val pointsJob = async {
                    if (address != null && session != null) {
                        tradingRepo.loadPoints(address, session)
                    } else null
                }
                val referralJob = async {
                    if (address != null && session != null) {
                        tradingRepo.loadReferral(address, session)
                    } else null
                }
                val board = boardJob.await()
                if (board != null) {
                    _leaderboard.value = LeaderboardUiState.Content(board)
                } else if (_leaderboard.value !is LeaderboardUiState.Content) {
                    _leaderboard.value = LeaderboardUiState.Error
                }
                if (address == null || session == null) {
                    // v1.1.77: known wallet, no session yet:
                    // points and referral are unavailable with a
                    // retry. Link wallet only when no wallet is
                    // known at all.
                    val pointsDecision = walletSurfaceDecision(
                        WalletSurface.POINTS,
                        _tradingState.value,
                        _link.value.linkedAddress
                    )
                    if (_points.value !is PointsUiState.Content) {
                        _points.value =
                            if (pointsDecision.action == WalletAction.RETRY) {
                                PointsUiState.Error
                            } else {
                                PointsUiState.NotLinked
                            }
                    }
                    if (_referral.value !is ReferralUiState.Content) {
                        val referralDecision = walletSurfaceDecision(
                            WalletSurface.REFERRAL,
                            _tradingState.value,
                            _link.value.linkedAddress
                        )
                        _referral.value =
                            if (referralDecision.action == WalletAction.RETRY) {
                                ReferralUiState.Error
                            } else {
                                ReferralUiState.NotLinked
                            }
                    }
                } else {
                    val pts = pointsJob.await()
                    if (pts != null) {
                        _points.value = PointsUiState.Content(pts)
                    } else if (_points.value !is PointsUiState.Content) {
                        _points.value = PointsUiState.Error
                    }
                    val ref = referralJob.await()
                    if (ref != null) {
                        _referral.value = ReferralUiState.Content(ref)
                    } else if (_referral.value !is ReferralUiState.Content) {
                        _referral.value = ReferralUiState.Error
                    }
                }
            }
        } finally {
            boardMutex.unlock()
        }
    }

    /** The home screen opened: the board and points refresh now,
     * not at the next 30s tick. */
    fun onDashboardEntered() {
        viewModelScope.launch { refreshLeaderboardAndPoints() }
    }

    /** The profile opened: points refresh now, and the account
     * and wallet pair is tied if it has not been yet. */
    fun onProfileEntered() {
        maybeProfileLink()
        viewModelScope.launch { refreshLeaderboardAndPoints() }
    }

    /** A plain retry from the board or points error state. */
    fun retryLeaderboardAndPoints() {
        if (_leaderboard.value is LeaderboardUiState.Error) {
            _leaderboard.value = LeaderboardUiState.Loading
        }
        if (_points.value is PointsUiState.Error) {
            _points.value = PointsUiState.Loading
        }
        if (_referral.value is ReferralUiState.Error) {
            _referral.value = ReferralUiState.Loading
        }
        viewModelScope.launch { refreshLeaderboardAndPoints() }
    }

    /**
     * A referral link opened the app. The code is kept on this
     * phone and one link open is counted. The wallet link page
     * later sends the code in the link_wallet body.
     */
    fun captureReferralRef(url: String) {
        val code = referralCodeFromUrl(url) ?: return
        viewModelScope.launch {
            referralRefStore.save(code)
            tradingRepo.referralClick(code)
        }
    }

    /** Loads the live book for one sports token and keeps the best ask. */
    /** Load every outcome book in a market (1X2 third book included). */
    fun loadSportsBooks(tokenIds: List<String>) {
        val ids = tokenIds.filter { it.isNotBlank() }.distinct()
        if (ids.isEmpty()) return
        _sportsBooks.value = _sportsBooks.value + ids.associateWith { SportsBookState.Loading(it) }
        viewModelScope.launch {
            val loaded = ids.map { id ->
                async {
                    id to try {
                        val book = repo.loadBook(id)
                        val prices = book?.let { b -> sportsBestAsk(b.asks.orEmpty().map { it.price?.toDoubleOrNull() }) to sportsBestBid(b.bids.orEmpty().map { it.price?.toDoubleOrNull() }) }
                        if (book == null || prices?.first == null) SportsBookState.Unavailable(id)
                        else SportsBookState.Ready(id, prices.first!!, System.currentTimeMillis(), prices.second, book)
                    } catch (e: Exception) {
                        SportsBookState.Unavailable(id)
                    }
                }
            }.map { it.await() }.toMap()
            _sportsBooks.value = _sportsBooks.value + loaded
        }
    }

    fun loadSportsBook(tokenId: String) {
        if (tokenId.isBlank()) return
        _sportsBook.value = SportsBookState.Loading(tokenId)
        viewModelScope.launch {
            val book = runCatching { repo.loadBook(tokenId) }.getOrNull()
            val bestAsk = book?.asks?.let { asks ->
                sportsBestAsk(asks.map { it.price?.toDoubleOrNull() })
            }
            _sportsBook.value = if (bestAsk == null) {
                SportsBookState.Unavailable(tokenId)
            } else {
                SportsBookState.Ready(tokenId, bestAsk, System.currentTimeMillis(), sportsBestBid(book.bids.orEmpty().map { it.price?.toDoubleOrNull() }), book)
            }
        }
    }
    /** Loads the server fee quote for one sports outcome and amount. */
    fun loadFeeQuote(marketId: String, tokenId: String, amount: String) {
        val state = _tradingState.value
        val session = tokens.tradingSession
        if (state !is TradingState.Ready || session.isNullOrBlank() || tokenId.isBlank()) {
            _feeQuote.value = FeeQuoteState.Error(tokenId, amount)
            return
        }
        _feeQuote.value = FeeQuoteState.Loading(tokenId, amount)
        viewModelScope.launch {
            val quote = tradingRepo.loadFeeQuote(state.address, session, tokenId, amount, marketId)
            _feeQuote.value = if (quote == null) {
                FeeQuoteState.Error(tokenId, amount)
            } else {
                FeeQuoteState.Ready(tokenId, amount, quote)
            }
        }
    }
    /** Cancels one open order after the user taps confirm. */
    fun cancelOrder(order: OrderItem) {
        val orderId = order.orderId?.takeIf { it.isNotBlank() } ?: return
        if (_moneyBusy.value) return
        val state = _tradingState.value
        val session = tokens.tradingSession
        if (state !is TradingState.Ready || session.isNullOrBlank()) {
            _moneyMessage.value = "Link your wallet to Prognos Labs first."
            _moneyMessageIsError.value = true
            return
        }
        _moneyBusy.value = true
        viewModelScope.launch {
            try {
                val result = tradingRepo.cancelOrder(state.address, session, orderId)
                if (result.ok && result.status == "processing") {
                    _moneyMessage.value = "Cancelling your order."
                    _moneyMessageIsError.value = false
                    var settled = false
                    repeat(6) {
                        if (settled) return@repeat
                        delay(2_000)
                        val fresh = tradingRepo.loadOrders(state.address, session) ?: return@repeat
                        _orders.value = fresh
                        val row = fresh.firstOrNull { it.orderId == orderId }
                        val status = row?.status?.trim()?.lowercase()
                        when {
                            row == null || status in setOf("canceled", "cancelled") -> {
                                _moneyMessage.value = "Order cancelled."
                                _moneyMessageIsError.value = false
                                settled = true
                            }
                            status in setOf("matched", "filled", "already_filled") -> {
                                _moneyMessage.value =
                                    "This order already filled. It cannot be cancelled."
                                _moneyMessageIsError.value = true
                                settled = true
                            }
                        }
                    }
                    if (!settled) {
                        _moneyMessage.value =
                            "Cancelling is still processing. Check again soon."
                        _moneyMessageIsError.value = false
                    }
                } else {
                    _moneyMessage.value = result.message
                    _moneyMessageIsError.value = !result.ok
                }
                loadTradingData(state.address, session)
            } finally {
                _moneyBusy.value = false
            }
        }
    }

    /** Claims winnings after the user taps confirm. A
     * processing reply is polled until the claim settles or
     * the checks run out. The words stay plain either way. */
    fun claimWinnings(claim: ClaimItem) {
        if (_moneyBusy.value) return
        val state = _tradingState.value
        val session = tokens.tradingSession
        if (state !is TradingState.Ready || session.isNullOrBlank()) {
            _moneyMessage.value = "Link your wallet to Prognos Labs first."
            _moneyMessageIsError.value = true
            return
        }
        _moneyBusy.value = true
        viewModelScope.launch {
            try {
                val result = tradingRepo.claim(state.address, session, claim.id)
                if (!result.ok) {
                    _moneyMessage.value = result.message
                    _moneyMessageIsError.value = true
                    return@launch
                }
                if (result.status?.trim()?.lowercase() == "processing") {
                    _moneyMessage.value = "Claim is processing."
                    _moneyMessageIsError.value = false
                    repeat(6) {
                        delay(2000)
                        val fresh = tradingRepo.loadClaims(state.address, session)
                        if (fresh != null) {
                            if (fresh.sessionExpired) {
                                _moneyMessage.value = SESSION_EXPIRED_MESSAGE
                                _moneyMessageIsError.value = true
                                return@launch
                            }
                            _claims.value = fresh.claims
                            _claimsTotal.value = fresh.totalClaimableAmount
                            val still = fresh.claims.find { it.id == claim.id }
                            if (fresh.settled || still == null || !still.claimable &&
                                still.status?.trim()?.lowercase() != "processing"
                            ) {
                                _moneyMessage.value = "Winnings claimed."
                                loadTradingData(state.address, session)
                                return@launch
                            }
                        }
                    }
                    _moneyMessage.value =
                        "Claim is still processing. Check again in a moment."
                } else {
                    _moneyMessage.value = result.message
                    _moneyMessageIsError.value = false
                    loadTradingData(state.address, session)
                }
            } finally {
                _moneyBusy.value = false
            }
        }
    }

    /**
     * Ties the signed-in account to the linked wallet on the
     * server (profile_link), once per session for each account
     * and wallet pair. Runs when a sign-in completes, when a
     * wallet link completes, and on app start when both are
     * already present. A failure is silent and retries on the
     * next trigger: nothing on screen waits on it, and the
     * board simply names the trader once the link lands.
     */
    fun maybeProfileLink() {
        val authToken = tokens.authToken?.takeIf { it.isNotBlank() } ?: return
        if (!auth.value.loggedIn) return
        val address = knownWalletAddress(
            _tradingState.value, _link.value.linkedAddress
        ) ?: return
        val session = tokens.tradingSession?.takeIf { it.isNotBlank() } ?: return
        val key = address.lowercase() + "|" + authToken.hashCode()
        if (profileLinkKey == key || profileLinkInFlight) return
        profileLinkInFlight = true
        viewModelScope.launch {
            try {
                val linked = tradingRepo.profileLink(address, session, authToken)
                if (linked != null) {
                    profileLinkKey = key
                    linked.createdAtEpochSec?.let { _profileLinkCreatedAt.value = it }
                    // The board can now name the reader: reload
                    // it so the row and standing settle.
                    refreshLeaderboardAndPoints()
                }
            } finally {
                profileLinkInFlight = false
            }
        }
    }

    /**
     * Confirms an accepted order filled, by watching the position
     * for its token: a buy grows it, a close shrinks or removes
     * it. v1.1.52: the first two checks run at 400 ms, so a fast
     * fill shows fast; then 1.5 seconds apart, six checks at
     * most. Returns false when no fill is proven; the caller
     * then says the fill is not confirmed yet instead of
     * claiming success.
     */
    private suspend fun confirmFillByPositions(
        address: String,
        session: String,
        tokenId: String,
        beforeQty: Double,
        closing: Boolean
    ): Boolean {
        val delaysMs = listOf(400L, 400L, 1500L, 1500L, 1500L, 1500L)
        for (waitMs in delaysMs) {
            delay(waitMs)
            val positions = tradingRepo.loadPositions(address, session) ?: continue
            val qty = positions.firstOrNull { it.tokenId == tokenId }
                ?.quantity?.toDoubleOrNull() ?: 0.0
            if (closing && qty < beforeQty) return true
            if (!closing && qty > beforeQty) return true
        }
        return false
    }

    private fun positionQtyFor(tokenId: String): Double =
        _positions.value.firstOrNull { it.tokenId == tokenId }
            ?.quantity?.toDoubleOrNull() ?: 0.0

    fun selectTradeSide(marketId: String, side: TradeSide) {
        val cur = _tradeSides.value[marketId]
        _tradeSides.value = _tradeSides.value + (marketId to selectTradeSide(cur, side))
        _tradeMessage.value = null
    }

    fun clearTradeMessage() {
        _tradeMessage.value = null
    }

    fun placeOrder(
        marketId: String,
        tokenId: String,
        side: TradeSide,
        amount: String,
        onDone: (Boolean) -> Unit = {},
        sendMarketId: Boolean = false
    ) {
        // A double tap within the same frame could otherwise launch
        // two order coroutines before the busy flag landed, placing
        // two orders. The guard is checked first, before any work,
        // and the flag is set at once so the second tap sees it.
        if (_tradeBusy.value) return
        _tradeBusy.value = true
        lastOrderFillConfirmed = false
        viewModelScope.launch {
            try {
                // Amount, minimum and balance are checked before
                // any order call (and, on the tap path, before the
                // biometric prompt that leads here).
                val amountError = orderAmountErrorForBalance(amount, _balance.value)
                if (amountError != null) {
                    _tradeMessage.value = amountError
                    _tradeMessageIsError.value = true
                    onDone(false)
                    return@launch
                }
                val state = _tradingState.value
                if (state !is TradingState.Ready) {
                    _tradeMessage.value = vocabFor(_voiceLanguage.value).linkWalletFirst
                    _tradeMessageIsError.value = true
                    onDone(false)
                    return@launch
                }
                val session = tokens.tradingSession
                if (session.isNullOrBlank()) {
                    _tradeMessage.value = vocabFor(_voiceLanguage.value).linkWalletFirst
                    _tradeMessageIsError.value = true
                    onDone(false)
                    return@launch
                }
                val beforeQty = positionQtyFor(tokenId)
                // One client order id per confirmed intent: a retry
                // of this same order reuses it, so an ambiguous
                // failure cannot become two orders.
                val clientOrderId = clientOrderIds.idFor("$marketId|$tokenId|$side|$amount")
                val result = tradingRepo.placeOrder(
                    state.address, session, tokenId, side, amount, clientOrderId,
                    marketId = if (sendMarketId) marketId else null
                )
                if (result.orderId != null || (result.error != null && !result.ambiguous)) {
                    clientOrderIds.clear()
                }
                when (orderFillOutcome(result)) {
                    OrderFillOutcome.FAILED -> {
                        val err = result.error
                            ?: "The order could not be confirmed. Check your positions before trying again."
                        _tradeMessage.value = err
                        _tradeMessageIsError.value = true
                        if (err.contains("link your wallet")) refreshTrading(force = true)
                        onDone(false)
                    }
                    OrderFillOutcome.NO_FILL -> {
                        _tradeMessage.value =
                            "No fill. The order did not fill at the current price. Nothing was bought."
                        _tradeMessageIsError.value = true
                        loadTradingData(state.address, session)
                        onDone(false)
                    }
                    OrderFillOutcome.FILLED -> {
                        lastOrderFillConfirmed = true
                        val shares = result.filledSize?.let { " " + formatVoiceAmount(it) + " shares." } ?: ""
                        val ref = shortOrderRef(result.orderId)?.let { " $it." } ?: ""
                        _tradeMessage.value = "Order filled.$ref" + shares
                        _tradeMessageIsError.value = false
                        loadTradingData(state.address, session)
                        onDone(true)
                    }
                    OrderFillOutcome.PARTIAL -> {
                        lastOrderFillConfirmed = true
                        val shares = result.filledSize?.let { formatVoiceAmount(it) } ?: "some"
                        _tradeMessage.value = "Partly filled: $shares shares. The rest did not fill."
                        _tradeMessageIsError.value = false
                        loadTradingData(state.address, session)
                        onDone(true)
                    }
                    OrderFillOutcome.ACCEPTED_UNCONFIRMED -> {
                        val filled = confirmFillByPositions(
                            state.address, session, tokenId, beforeQty, closing = false
                        )
                        val ref = shortOrderRef(result.orderId)?.let { " $it." } ?: ""
                        if (filled) {
                            lastOrderFillConfirmed = true
                            _tradeMessage.value = "Order filled.$ref"
                        } else {
                            _tradeMessage.value =
                                "Order accepted.$ref The fill is not confirmed yet. Check your positions in a moment."
                        }
                        _tradeMessageIsError.value = false
                        loadTradingData(state.address, session)
                        onDone(true)
                    }
                }
            } finally {
                _tradeBusy.value = false
            }
        }
    }

    /** v1.1.33: sells an open position (SELL + size). Same session
     * and balance checks as placeOrder, same busy guard, so a close
     * can never run twice or run without a linked wallet. */
    fun closePosition(marketId: String, tokenId: String, quantity: String, onDone: (Boolean) -> Unit = {}) {
        if (_tradeBusy.value) return
        _tradeBusy.value = true
        lastOrderFillConfirmed = false
        viewModelScope.launch {
            try {
                val state = _tradingState.value
                if (state !is TradingState.Ready) {
                    _tradeMessage.value = vocabFor(_voiceLanguage.value).linkWalletFirst
                    _tradeMessageIsError.value = true
                    onDone(false)
                    return@launch
                }
                val session = tokens.tradingSession
                if (session.isNullOrBlank()) {
                    _tradeMessage.value = vocabFor(_voiceLanguage.value).linkWalletFirst
                    _tradeMessageIsError.value = true
                    onDone(false)
                    return@launch
                }
                val beforeQty = positionQtyFor(tokenId)
                val clientOrderId = clientOrderIds.idFor("$marketId|$tokenId|SELL|$quantity")
                val result = tradingRepo.closePosition(
                    state.address, session, tokenId, quantity, clientOrderId
                )
                if (result.orderId != null || (result.error != null && !result.ambiguous)) {
                    clientOrderIds.clear()
                }
                when (orderFillOutcome(result)) {
                    OrderFillOutcome.FAILED -> {
                        val err = result.error
                            ?: "The order could not be confirmed. Check your positions before trying again."
                        _tradeMessage.value = err
                        _tradeMessageIsError.value = true
                        if (err.contains("link your wallet")) refreshTrading(force = true)
                        onDone(false)
                    }
                    OrderFillOutcome.NO_FILL -> {
                        _tradeMessage.value = "No fill. Your position was not sold."
                        _tradeMessageIsError.value = true
                        loadTradingData(state.address, session)
                        onDone(false)
                    }
                    OrderFillOutcome.FILLED -> {
                        lastOrderFillConfirmed = true
                        _tradeMessage.value = "Position sold." + (shortOrderRef(result.orderId)?.let { " $it." } ?: "")
                        _tradeMessageIsError.value = false
                        loadTradingData(state.address, session)
                        onDone(true)
                    }
                    OrderFillOutcome.PARTIAL -> {
                        lastOrderFillConfirmed = true
                        val shares = result.filledSize?.let { formatVoiceAmount(it) } ?: "some"
                        _tradeMessage.value = "Partly sold: $shares shares. The rest did not fill."
                        _tradeMessageIsError.value = false
                        loadTradingData(state.address, session)
                        onDone(true)
                    }
                    OrderFillOutcome.ACCEPTED_UNCONFIRMED -> {
                        val filled = confirmFillByPositions(
                            state.address, session, tokenId, beforeQty, closing = true
                        )
                        if (filled) {
                            lastOrderFillConfirmed = true
                            _tradeMessage.value = "Position sold." + (shortOrderRef(result.orderId)?.let { " $it." } ?: "")
                        } else {
                            val ref = shortOrderRef(result.orderId)?.let { " $it." } ?: ""
                            _tradeMessage.value =
                                "Sale accepted.$ref The fill is not confirmed yet. Check your positions in a moment."
                        }
                        _tradeMessageIsError.value = false
                        loadTradingData(state.address, session)
                        onDone(true)
                    }
                }
            } finally {
                _tradeBusy.value = false
            }
        }
    }

    // ---- Voice trading (v1.1.7) ----

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    /** The mic button was tapped. Tap-to-talk only: the app never
     * listens unless the mic is pressed, and never answers on its own.
     * v1.1.52: while a listen is live, the mic tap sends the words
     * now instead of starting over (see sendVoiceNow). */
    fun onMicTapped() {
        val sheet = _voiceSheet.value
        if (sheet is VoiceSheet.Listening || sheet is VoiceSheet.Conversation) {
            sendVoiceNow()
            return
        }
        if (!voiceEngine.isAvailable()) {
            _voiceSheet.value = VoiceSheet.Unavailable
            return
        }
        // v1.1.41: the mic demands no voice enrollment. The
        // fingerprint, face or passcode before any trade executes
        // is the identity gate. v1.1.48 removed the enrollment and
        // voiceprint machinery entirely.
        if (!hasMicPermission()) {
            voicePendingStart = true
            _voicePermissionNeeded.tryEmit(Unit)
            return
        }
        startVoiceListening()
    }

    /** The activity reports the mic permission result here. */
    fun onVoicePermissionResult(granted: Boolean) {
        if (!granted) {
            voicePendingStart = false
            _voiceSheet.value = VoiceSheet.Message(
                "Microphone permission is needed for voice trading. The tap buttons still work.",
                isError = true
            )
            return
        }
        if (voicePendingStart) {
            voicePendingStart = false
            startVoiceListening()
        }
    }

    private fun startVoiceListening() {
        _voiceListeningText.value = ""
        // v1.1.72: greeting shows at once on open, local, no
        // server round trip. Listening starts under it.
        _voiceSheet.value = VoiceSheet.Conversation(vocabFor(_voiceLanguage.value).greetingAnswer)
        // v1.1.52: prefetch while the user speaks. One forced
        // trading refresh and one ticker refresh run in the
        // background, and the cloud connection warms up, so the
        // answer reads data that is seconds old and the first
        // transcription pays no handshake. The answer path itself
        // still reads memory only.
        refreshTrading(force = true)
        viewModelScope.launch {
            val ticker = runCatching { repo.loadTicker() }.getOrNull()
            if (ticker != null) {
                _home.value = _home.value.copy(ticker = ticker)
                tickerUpdatedAtMs = System.currentTimeMillis()
            }
        }
        voiceEngine.prewarm()
        restartListening()
    }

    /**
     * v1.1.52: tap-to-send. While a listen is live, tapping the
     * mic ends capture at once and the words already spoken
     * transcribe immediately, instead of waiting out the silence
     * threshold. Only the capture stops: the session stays the
     * same, so the result lands on this turn. A tap before any
     * speech delivers NoAudio, which restarts listening quietly
     * through the existing silent-error path.
     */
    fun sendVoiceNow() {
        val sheet = _voiceSheet.value
        if (sheet is VoiceSheet.Listening ||
            sheet is VoiceSheet.Conversation ||
            (sheet is VoiceSheet.Confirm && awaitingConfirmation)
        ) {
            if (voiceEngine.isListening()) {
                voiceEngine.stopVoiceCapture()
            } else {
                // The listen already ended (a silent miss kept
                // the answer on screen): the tap means "listen
                // again", not "send nothing".
                restartListening()
            }
        }
    }

    /** Starts the recognizer again without changing the sheet: the
     * follow-up after a conversational answer. Tap-to-talk still
     * rules: this only runs while a session the user started is open. */
private fun restartListening() {
    voiceSession++
    val session = voiceSession
    _voiceAudioLevel.value = 0f

    startWatchdog(session)

    voiceEngine.startListening(
        onEvent = { event ->
            viewModelScope.launch { handleVoiceEvent(event, session) }
        },
        shortAnswer = shortAnswerListen
    )
}

    /**
     * The capture watchdog: 35 seconds for the speaking phase.
     * When transcription starts, the transcription watchdog below
     * takes over, so a slow transcription is judged on its own
     * shorter clock and never cut off by the capture timer. A
     * genuinely hung listen still ends.
     */
    private fun startWatchdog(session: Int) {
        listenWatchdogJob?.cancel()
        listenWatchdogJob = viewModelScope.launch {
            delay(35_000L)
            if (session == voiceSession &&
                (_voiceSheet.value is VoiceSheet.Listening || awaitingConfirmation)
            ) {
                voiceEngine.stopListening()
                handleVoiceEvent(
                    VoiceEngine.Event.Error("I could not hear you. Try again.", silent = true),
                    session
                )
            }
        }
    }

    /**
     * v1.1.52: the transcription watchdog, armed when capture
     * ends and again when the parse-first retry starts. Five
     * seconds sets the still-working note on the Processing
     * sheet; fourteen seconds ends the turn on the plain
     * ask-again path. The in-flight result is invalidated, so a
     * late transcript never lands on a turn that already moved
     * on.
     */
    private fun startTranscriptionWatchdog(session: Int) {
        transcriptionWatchdogJob?.cancel()
        transcriptionWatchdogJob = viewModelScope.launch {
            delay(5_000L)
            if (session != voiceSession) return@launch
            val sheet = _voiceSheet.value
            if (sheet is VoiceSheet.Processing && !sheet.stillWorking) {
                _voiceSheet.value = sheet.copy(stillWorking = true)
            }
            delay(9_000L)
            if (session != voiceSession) return@launch
            if (_voiceSheet.value is VoiceSheet.Processing || awaitingConfirmation) {
                onTranscriptionTimeout(session)
            }
        }
    }

    /** v1.1.52: transcription ran past fourteen seconds. End the
     * turn plainly: ask again and listen again, or on the confirm
     * card count one unclear try, exactly like a silent miss. */
    private fun onTranscriptionTimeout(session: Int) {
        if (session != voiceSession) return
        // The in-flight transcript is stale from here: its Final
        // carries the old session and is dropped on arrival.
        voiceSession++
        voiceEngine.stopListening()
        voiceEngine.stopVoiceCapture()
        if (awaitingConfirmation) {
            confirmUnclearTries++
            if (confirmUnclearTries >= 2) {
                awaitingConfirmation = false
                _confirmListening.value = false
            } else {
                restartListening()
            }
        } else {
            _voiceSheet.value = VoiceSheet.Conversation(vocabFor(_voiceLanguage.value).askAgain)
            restartListening()
        }
    }

    /**
     * v1.1.35: true when this listen expects a short answer, so the
     * mic closes sooner and the answer comes back faster: picking
     * between markets, or answering the read-back with yes or no.
     * A full question or order keeps the long silence, so a pause
     * between two sentences does not cut it off.
     */
    private val shortAnswerListen: Boolean
        get() = voicePendingDisambiguation != null || awaitingConfirmation

    /** Stops listening and any capture in progress. */
    fun stopVoiceListening() {
        listenWatchdogJob?.cancel()
        transcriptionWatchdogJob?.cancel()
        voiceEngine.stopListening()
        voiceEngine.stopVoiceCapture()
    }

    /** Closes the voice sheet without doing anything. If the app was
     * listening, the recognizer stops and its pending result is
     * ignored, so the sheet does not pop back up. A pending
     * biometric trade is resolved as cancelled, never stranded. */
    fun dismissVoiceSheet() {
        // Never dismiss mid-execution: the order finishes inside
        // the call view first.
        if (_voiceSheet.value is VoiceSheet.Executing) return
        _voiceAudioLevel.value = 0f
        clearPendingBiometricTrade()
        val sheet = _voiceSheet.value
        if (sheet is VoiceSheet.Listening || sheet is VoiceSheet.Conversation ||
            sheet is VoiceSheet.Processing
        ) {
            listenWatchdogJob?.cancel()
            transcriptionWatchdogJob?.cancel()
            voiceSession++ // the pending result is stale; ignore it
            voiceEngine.stopListening()
            voiceEngine.stopVoiceCapture()
            voicePendingDisambiguation = null
            lastVoiceMarketId = null
            voiceMemory.clear()
            lastVoiceSide = null
            pendingProfitSell = null
            profitSellHit = null
        }
        _voiceSheet.value = null
    }

    private fun handleVoiceEvent(event: VoiceEngine.Event, session: Int) {
        if (session != voiceSession) return // a stale listen, ignore it
        when (event) {
            is VoiceEngine.Event.Partial -> {
                voiceSilentErrors = 0
                voiceNoiseRestarts = 0
                // v1.1.14: a partial is only the live words for the
                // sheet. Silence must never show as speech, so the
                // words are cleaned first; a silent stretch shows
                // nothing at all.
                _voiceListeningText.value = (cleanRecognizedText(event.text) ?: "").take(200)
            }
            is VoiceEngine.Event.Level -> {
                _voiceAudioLevel.value = event.rmsNorm
            }
            VoiceEngine.Event.Transcribing -> {
                // v1.1.52: capture ended; transcription started.
                // The sheet reacts at once: Listening becomes
                // Processing, and a conversational answer stays
                // on screen under the Processing state while its
                // follow-up transcribes. The confirm card stays
                // up: the read-back must remain visible while the
                // yes or no transcribes. The transcription
                // watchdog takes over from the capture watchdog.
                listenWatchdogJob?.cancel()
                when (val sheet = _voiceSheet.value) {
                    is VoiceSheet.Listening -> _voiceSheet.value = VoiceSheet.Processing()
                    is VoiceSheet.Conversation ->
                        _voiceSheet.value = VoiceSheet.Processing(previousText = sheet.text)
                    else -> Unit
                }
                startTranscriptionWatchdog(session)
            }
            is VoiceEngine.Event.Final -> {
                listenWatchdogJob?.cancel()
                transcriptionWatchdogJob?.cancel()
                _voiceAudioLevel.value = 0f
                voiceSilentErrors = 0
                // v1.1.14: a final result is cleaned the same way
                // before it reaches the parser, so silence never
                // becomes a word the app answers to.
                val cleaned = cleanRecognizedText(event.text)
                if (cleaned == null) {
                    // Nothing survived cleaning: listen again
                    // quietly instead of stranding the sheet. On
                    // the confirm card the card stays up.
                    if (!awaitingConfirmation) {
                        val held = (_voiceSheet.value as? VoiceSheet.Processing)?.previousText
                        _voiceSheet.value =
                            if (held != null) VoiceSheet.Conversation(held) else VoiceSheet.Listening
                    }
                    restartListening()
                    return
                }
                if (isNoiseTranscript(cleaned)) {
                    // v1.1.25: a breath or room noise the recognizer
                    // turned into a word (".", "The") is silence, not
                    // speech. Listen again quietly: showing "say it
                    // again" for a breath loops the message while the
                    // user said nothing. After several in a row the
                    // message shows once and the session stops, so
                    // the mic never restarts forever unheard.
                    voiceNoiseRestarts++
                    if (voiceNoiseRestarts >= 5) {
                        voiceNoiseRestarts = 0
                        // v1.1.40: the miss message answers in the
                        // spoken language instead of hardcoded English.
                        _voiceSheet.value = VoiceSheet.Message(vocabFor(_voiceLanguage.value).askAgain, isError = true)
                    } else {
                        // v1.1.52: the sheet is Processing by now;
                        // listening again means the listening
                        // state comes back (or the held answer,
                        // with its follow-up listen under it). On
                        // the confirm card the card stays up.
                        if (!awaitingConfirmation) {
                            val held = (_voiceSheet.value as? VoiceSheet.Processing)?.previousText
                            _voiceSheet.value =
                                if (held != null) VoiceSheet.Conversation(held) else VoiceSheet.Listening
                        }
                        restartListening()
                    }
                    return
                }
                voiceNoiseRestarts = 0
                // Clean the candidates in parallel with their
                // languages, so a dropped candidate cannot shift
                // the language list out of step with the words.
                val cleanedPairs = event.candidates.mapIndexedNotNull { i, c ->
                    cleanRecognizedText(c)?.let { it to event.candidateLanguages.getOrNull(i) }
                }
                val cleanedEvent = event.copy(
                    text = cleaned,
                    candidates = cleanedPairs.map { it.first },
                    candidateLanguages = cleanedPairs.mapNotNull { it.second }
                )
                // On the confirm card a final result is a spoken
                // yes or no; anywhere else it is a new turn.
                if (awaitingConfirmation) processConfirmFinal(cleanedEvent)
                else processVoiceFinal(cleanedEvent)
            }
            is VoiceEngine.Event.Error -> {
                listenWatchdogJob?.cancel()
                transcriptionWatchdogJob?.cancel()
                _voiceAudioLevel.value = 0f
                val processing = _voiceSheet.value as? VoiceSheet.Processing
                if (processing?.previousText != null) {
                    // v1.1.52: the follow-up transcription failed
                    // while its answer was held under Processing.
                    // The answer comes back, same v1.1.14 rule as
                    // the Conversation branch below.
                    _voiceSheet.value = VoiceSheet.Conversation(processing.previousText)
                } else if (_voiceSheet.value is VoiceSheet.Conversation) {
                    // v1.1.14: the follow-up listen after an answer
                    // failed. The answer stays on screen: the user
                    // reads it and taps the mic again to speak.
                    // Hiding it behind an error would throw away the
                    // answer they just asked for.
                } else if (awaitingConfirmation) {
                    // The recognizer heard nothing on the confirm
                    // card: one more listen, then stop listening and
                    // leave the card up until the user hangs up.
                    confirmUnclearTries++
                    if (confirmUnclearTries >= 2) {
                        awaitingConfirmation = false
                        _confirmListening.value = false
                    } else {
                        restartListening()
                    }
                } else if (event.silent &&
                    (_voiceSheet.value is VoiceSheet.Listening || _voiceSheet.value is VoiceSheet.Conversation ||
                        _voiceSheet.value is VoiceSheet.Processing)
                ) {
                    // v1.1.14: the recognizer heard nothing while a
                    // session is open. A quiet room is not a reason
                    // to hang up: listen again, and only after three
                    // silent misses in a row tell the user.
                    voiceSilentErrors++
                    if (voiceSilentErrors >= 3) {
                        voiceSilentErrors = 0
                        _voiceSheet.value = VoiceSheet.Message(event.message, isError = true)
                    } else {
                        restartListening()
                    }
                } else {
                    _voiceSheet.value = VoiceSheet.Message(event.message, isError = true)
                }
            }
            VoiceEngine.Event.Unavailable -> {
                listenWatchdogJob?.cancel()
                transcriptionWatchdogJob?.cancel()
                _voiceAudioLevel.value = 0f
                // v1.1.14: same as the error above: a dead mic after
                // an answer must not hide the answer.
                if (_voiceSheet.value !is VoiceSheet.Conversation) {
                    _voiceSheet.value = VoiceSheet.Unavailable
                }
            }
        }
    }

    /** v1.1.33: records one voice turn in the session memory,
     * keeping at most five. The market fallback itself rides on
     * lastVoiceMarketId; this is the record of what was said. */
    private fun recordVoiceMemory(
        userText: String,
        appAnswer: String,
        marketId: String?,
        side: TradeSide?,
        amountUsd: Double?
    ) {
        if (voiceMemory.size >= 5) voiceMemory.removeFirst()
        voiceMemory.addLast(VoiceTurnMemory(userText, appAnswer, marketId, side, amountUsd))
    }

    /** v1.1.33: sell-on-profit targets, stored as plain text lines
     * (asset|position label|market id|side|target), no new library. */
    private fun profitPrefs() = getApplication<Application>()
        .getSharedPreferences("prognos_profit_targets", Context.MODE_PRIVATE)

    private fun saveProfitTargets() {
        val text = profitTargets.joinToString("\n") {
            listOf(it.asset, it.positionLabel, it.marketId ?: "", it.side.name, it.targetProfitUsd.toString())
                .joinToString("|")
        }
        profitPrefs().edit().putString("targets", text).apply()
    }

    private fun loadProfitTargets() {
        profitTargets.clear()
        val text = profitPrefs().getString("targets", "") ?: return
        for (line in text.lines()) {
            if (line.isBlank()) continue
            val parts = line.split("|")
            if (parts.size != 5) continue
            val target = parts[4].toDoubleOrNull() ?: continue
            val side = try { TradeSide.valueOf(parts[3]) } catch (e: Exception) { continue }
            profitTargets.add(
                ProfitSellTarget(parts[0], parts[1], parts[2].ifBlank { null }, side, target)
            )
        }
    }

    /** v1.1.33: the market a position belongs to, from the event id
     * in its detail. Null when the market is not loaded. */
    private fun marketForPosition(pos: PositionItem): Market? {
        val first = pos.detail.substringBefore(" · ").trim()
        if (first.isBlank() || first.startsWith("AVG")) return null
        return _home.value.markets.find { it.id == first }
    }

    /** v1.1.33: the current profit of a position in dollars, from
     * its average price (in detail as "AVG x"), its size, and the
     * live Yes/No price of its market. Null when any piece is missing. */
    private fun positionProfitUsd(pos: PositionItem, market: Market?): Double? {
        val avg = Regex("AVG ([0-9.]+)").find(pos.detail)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            ?: return null
        val qty = pos.quantity?.toDoubleOrNull() ?: return null
        val isYes = pos.label.trimStart().startsWith("Yes", ignoreCase = true)
        val current = if (isYes) market?.p0 else market?.p1
        if (current == null) return null
        return (current - avg) * qty
    }

    /** v1.1.33: checks saved sell-on-profit targets against live
     * prices. A hit is announced at the next voice turn, or at once
     * when a voice session is already open. Never sells on its own:
     * the user still says yes and passes the biometric check. */
    private fun checkProfitTargets() {
        if (profitTargets.isEmpty()) return
        val markets = _home.value.markets
        // v1.1.33: drop targets for positions that are closed; they
        // can never hit. A position still counts as open when its
        // label matches or when it maps to the target's market, so
        // a partial sale that changes the label does not drop it.
        val iter = profitTargets.iterator()
        var dropped = false
        while (iter.hasNext()) {
            val target = iter.next()
            val stillOpen = _positions.value.any { pos ->
                pos.label == target.positionLabel ||
                    (target.marketId != null && marketForPosition(pos)?.id == target.marketId)
            }
            if (!stillOpen) {
                iter.remove()
                dropped = true
            }
        }
        if (dropped) saveProfitTargets()
        if (profitTargets.isEmpty()) return
        val hit = profitTargets.firstOrNull { target ->
            val pos = _positions.value.firstOrNull { it.label == target.positionLabel } ?: return@firstOrNull false
            val market = target.marketId?.let { id -> markets.find { it.id == id } }
                ?: markets.firstOrNull { it.asset == target.asset }
            val profit = positionProfitUsd(pos, market) ?: return@firstOrNull false
            profit >= target.targetProfitUsd
        } ?: return
        profitTargets.remove(hit)
        saveProfitTargets()
        if (_voiceSheet.value != null) {
            pendingProfitSell = hit
            val vocab = vocabFor(_voiceLanguage.value)
            _voiceSheet.value = VoiceSheet.Conversation(
                fill(vocab.sellNowPrompt, "asset" to hit.asset, "profit" to formatVoiceAmount(hit.targetProfitUsd))
            )
            restartListening()
        } else {
            profitSellHit = hit
        }
    }

    /** v1.1.33: a close order for an open position, or null when the
     * position has no token to sell. */
    private fun closeOrderForPosition(pos: PositionItem, marketId: String?, language: VoiceLanguage): VoiceOrder? {
        val token = pos.tokenId ?: return null
        val qty = pos.quantity?.toDoubleOrNull() ?: return null
        if (qty <= 0) return null
        return VoiceOrder(
            marketId = marketId ?: "",
            marketLabel = pos.label,
            side = if (pos.label.trimStart().startsWith("Yes", ignoreCase = true)) TradeSide.UP else TradeSide.DOWN,
            amountUsd = qty,
            readback = fill(vocabFor(language).readbackClose, "label" to pos.label),
            isClose = true,
            tokenId = token,
            language = language
        )
    }

    /** The words are in. The recognizer offers several candidates;
     * they are scored against the markets and the best parse wins,
     * so one misheard top result does not lose the order. Questions
     * are answered straight away; an order first goes through the
     * separate voice check pass, so the recognizer and the microphone
     * capture never run together. v1.1.14: every answer keeps the
     * session open for the follow-up, so the user never has to tap
     * the mic again mid-conversation. */
    private fun processVoiceFinal(event: VoiceEngine.Event.Final) {
        val setLang = _voiceLanguage.value

        // v1.1.33: a sell-on-profit target just hit while the user
        // was away. Announce it first, before parsing this turn.
        profitSellHit?.let { hit ->
            profitSellHit = null
            pendingProfitSell = hit
            _voiceListeningText.value = event.text.take(200)
            val vocab = vocabFor(setLang)
            _voiceSheet.value = VoiceSheet.Conversation(
                fill(vocab.sellNowPrompt, "asset" to hit.asset, "profit" to formatVoiceAmount(hit.targetProfitUsd))
            )
            restartListening()
            return
        }

        // v1.1.33: the user is answering the sell-now prompt. A yes
        // reads the close back for confirmation; a no cancels the
        // sale and the session stays open.
        pendingProfitSell?.let { hit ->
            val turnLang = event.detectedLanguage ?: setLang
            when (parseConfirmation(event.text, turnLang)) {
                VoiceConfirmation.YES -> {
                    pendingProfitSell = null
                    val pos = _positions.value.firstOrNull { it.label == hit.positionLabel }
                    val closeOrder = pos?.let { closeOrderForPosition(it, marketForPosition(it)?.id, turnLang) }
                    if (closeOrder == null) {
                        _voiceSheet.value = VoiceSheet.Conversation(vocabFor(turnLang).noOpenPositions)
                        restartListening()
                    } else {
                        showConfirmForOrder(closeOrder)
                    }
                }
                else -> {
                    pendingProfitSell = null
                    _voiceSheet.value = VoiceSheet.Conversation(vocabFor(turnLang).sellOrderCancelledAnswer)
                    restartListening()
                }
            }
            return
        }

        // v1.1.33: Igbo is not heard by the recognizer, so never act
        // on a false English parse when Igbo is the set language or
        // the detector reported it.
        if (setLang == VoiceLanguage.IGBO || event.detectedLanguage == VoiceLanguage.IGBO) {
            _voiceListeningText.value = event.text.take(200)
            _voiceSheet.value = VoiceSheet.Conversation(IGBO_CANNOT_HEAR_YET)
            restartListening()
            return
        }

        // v1.1.33: if waiting on an amount with a suggested example
        // (50), a yes accepts it.
        val pending = voicePendingDisambiguation
        if (pending != null && pending.suggestedAmountUsd != null && pending.marketId != null && pending.side != null) {
            val turnLangCheck = event.detectedLanguage ?: setLang
            if (parseConfirmation(event.text, turnLangCheck) == VoiceConfirmation.YES) {
                val m = _home.value.markets.find { it.id == pending.marketId }
                if (m != null) {
                    voicePendingDisambiguation = null
                    val amt = pending.suggestedAmountUsd
                    val verb = pending.verb ?: TradeVerb.BUY
                    val order = VoiceOrder(
                        marketId = m.id,
                        marketLabel = marketShortLabel(m),
                        side = pending.side,
                        amountUsd = amt,
                        readback = buildReadback(vocabFor(turnLangCheck), pending.side, amt, marketShortLabel(m), verb),
                        language = turnLangCheck,
                        verb = verb
                    )
                    lastVoiceMarketId = m.id
                    lastVoiceSide = pending.side
                    showConfirmForOrder(order)
                    return
                }
            }
        }

        val activeMarketId = _detail.value.market?.id ?: lastVoiceMarketId
        val session = voiceSession
        // v1.1.52: parse first. The first transcript is parsed at
        // once; only a weak parse (AskAgain or OutOfScope) earns
        // the one retry: as WAV when the first call used Opus,
        // else forced to the Settings language when the detected
        // language differs and the server did not already retry.
        // A clean parse answers immediately, so a mismatch turn
        // that parses cleanly pays no second ASR round trip.
        val (parsed, heard, turnLang) = parseVoiceTurn(event, setLang, pending, activeMarketId)
        val parseEndAtMs = SystemClock.uptimeMillis()
        val retryAction = voiceRetryDecision(
            isWeakVoiceParse(parsed),
            event.usedOpus,
            event.serverRetried,
            event.detectedLanguage,
            setLang
        )
        if (retryAction != VoiceRetryAction.NONE && event.pcm.isNotEmpty()) {
            // The sheet stays on Processing while the retry runs,
            // under the same transcription watchdog.
            startTranscriptionWatchdog(session)
            viewModelScope.launch {
                val forceWav = retryAction == VoiceRetryAction.FORCE_WAV
                val retryLangCode = if (forceWav) cloudHintFor(setLang) else setLang.code
                val retry = voiceEngine.retryTranscribe(event.pcm, retryLangCode, forceWav)
                if (session != voiceSession) return@launch
                transcriptionWatchdogJob?.cancel()
                val retryText = retry?.text?.let { cleanRecognizedText(it) }
                if (!retryText.isNullOrBlank() && retryText != event.text) {
                    val retryLang = if (forceWav) {
                        retry?.detectedLanguage ?: event.detectedLanguage ?: setLang
                    } else {
                        setLang
                    }
                    val retryEvent = event.copy(
                        candidates = listOf(event.text, retryText),
                        candidateLanguages = listOf(event.detectedLanguage ?: setLang, retryLang)
                    )
                    val (p2, h2, l2) = parseVoiceTurn(retryEvent, setLang, pending, activeMarketId)
                    handleParsedVoiceResult(p2, h2, l2, retryEvent, SystemClock.uptimeMillis(), setLang, activeMarketId)
                } else {
                    handleParsedVoiceResult(parsed, heard, turnLang, event, parseEndAtMs, setLang, activeMarketId)
                }
            }
            return
        }
        handleParsedVoiceResult(parsed, heard, turnLang, event, parseEndAtMs, setLang, activeMarketId)
    }

    /** The cloud language hint for a Settings language: only
     * Yoruba, Hausa, and Filipino send one, matching the first
     * call in VoiceEngine. */
    private fun cloudHintFor(lang: VoiceLanguage): String = when (lang) {
        VoiceLanguage.YORUBA, VoiceLanguage.HAUSA, VoiceLanguage.FILIPINO -> lang.code
        else -> ""
    }

    /**
     * Scores a turn's candidates and returns the best parse, the
     * winning words, and the reply language. Reply language for
     * this spoken turn only: the detected spoken language wins
     * when the recognizer reported one; otherwise the language
     * set in Settings. Never mutates _voiceLanguage. v1.1.33:
     * when the detected language differs from the set language,
     * score each candidate in both languages and take the better
     * parse, so a mis-detected clip cannot flip the reply
     * language.
     */
    private fun parseVoiceTurn(
        event: VoiceEngine.Event.Final,
        setLang: VoiceLanguage,
        pending: PendingDisambiguation?,
        activeMarketId: String?
    ): Triple<VoiceParseResult, String, VoiceLanguage> = if (
        event.detectedLanguage != null && event.detectedLanguage != setLang
    ) {
        val pairs = event.candidates.flatMap { c ->
            listOf(c to event.detectedLanguage, c to setLang)
        }
        parseBestVoiceUtteranceMulti(pairs, _home.value.markets, activeMarketId, pending, lastVoiceSide)
    } else if (event.candidateLanguages.isNotEmpty() && event.candidateLanguages.size == event.candidates.size) {
        parseBestVoiceUtteranceMulti(
            event.candidates.zip(event.candidateLanguages),
            _home.value.markets, activeMarketId, pending, lastVoiceSide
        )
    } else {
        val lang = event.detectedLanguage ?: setLang
        val (p, h) = parseBestVoiceUtterance(
            event.candidates, _home.value.markets, activeMarketId, lang, pending, lastVoiceSide
        )
        Triple(p, h, lang)
    }

    /**
     * Acts on a parsed turn: answers, navigates, or reads the
     * order back. v1.1.52: split out of processVoiceFinal so the
     * parse-first retry can re-parse and land here with the
     * better result. [parseEndAtMs] is when parsing finished,
     * for the coarse timing buckets.
     */
    private fun handleParsedVoiceResult(
        parsed: VoiceParseResult,
        heard: String,
        turnLang: VoiceLanguage,
        event: VoiceEngine.Event.Final,
        parseEndAtMs: Long,
        setLang: VoiceLanguage,
        activeMarketId: String?
    ) {
        // v1.1.31: the pending disambiguation is single use. A new
        // ask-again carries a fresh one; anything else clears it,
        // so a later turn never answers a stale question.
        voicePendingDisambiguation = (parsed as? VoiceParseResult.AskAgain)?.pending
        val vocab = vocabFor(turnLang)
        // v1.1.15: the words the user just said show as text in the
        // sheet. Partials only arrive while speaking, and a short
        // sentence ends before the first one, so the final result
        // is what puts the words on screen.
        _voiceListeningText.value = heard.take(200)
        when (parsed) {
            is VoiceParseResult.ClearMemory -> {
                voiceMemory.clear()
                lastVoiceMarketId = null
                lastVoiceSide = null
                voicePendingDisambiguation = null
                _voiceSheet.value = VoiceSheet.Conversation(vocab.memoryClearedAnswer)
                restartListening()
            }
            is VoiceParseResult.CancelProfitSell -> {
                profitTargets.clear()
                saveProfitTargets()
                _voiceSheet.value = VoiceSheet.Conversation(vocab.sellOrderCancelledAnswer)
                restartListening()
            }
            is VoiceParseResult.ProfitSellRule -> {
                val targetAsset = parsed.asset ?: _home.value.markets.find { it.id == activeMarketId }?.asset
                val pos = _positions.value.firstOrNull { p ->
                    val m = marketForPosition(p)
                    targetAsset == null || m?.asset == targetAsset
                }
                if (pos == null) {
                    _voiceSheet.value = VoiceSheet.Conversation(
                        if (_tradingDataError.value != null && _positions.value.isEmpty()) {
                            "Your trading data could not be loaded. Try again in a moment."
                        } else vocab.noOpenPositions
                    )
                    restartListening()
                } else {
                    val assetName = targetAsset ?: marketForPosition(pos)?.asset ?: pos.label
                    val side = if (pos.label.trimStart().startsWith("Yes", ignoreCase = true)) TradeSide.UP else TradeSide.DOWN
                    profitTargets.add(
                        ProfitSellTarget(assetName, pos.label, marketForPosition(pos)?.id, side, parsed.targetProfitUsd)
                    )
                    saveProfitTargets()
                    val reply = fill(vocab.profitTargetSetAnswer, "asset" to assetName, "profit" to formatVoiceAmount(parsed.targetProfitUsd))
                    _voiceSheet.value = VoiceSheet.Conversation(reply)
                    restartListening()
                }
            }
            is VoiceParseResult.QuickSell -> {
                val open = _positions.value.filter { p ->
                    parsed.asset == null || marketForPosition(p)?.asset == parsed.asset
                }
                when {
                    open.isEmpty() -> {
                        _voiceSheet.value = VoiceSheet.Conversation(
                            if (_tradingDataError.value != null && _positions.value.isEmpty()) {
                                "Your trading data could not be loaded. Try again in a moment."
                            } else vocab.noOpenPositions
                        )
                        restartListening()
                    }
                    open.size == 1 -> {
                        val pos = open.first()
                        val closeOrder = closeOrderForPosition(pos, marketForPosition(pos)?.id, turnLang)
                        if (closeOrder == null) {
                            _voiceSheet.value = VoiceSheet.Conversation(vocab.noOpenPositions)
                            restartListening()
                        } else {
                            showConfirmForOrder(closeOrder)
                        }
                    }
                    else -> {
                        val names = open.take(3).joinToString(" and ") { it.label }
                        _voiceSheet.value = VoiceSheet.Conversation("You have $names. Which one do you want to sell?")
                        restartListening()
                    }
                }
            }
            is VoiceParseResult.Order -> {
                lastVoiceMarketId = parsed.order.marketId
                lastVoiceSide = parsed.order.side
                recordVoiceMemory(heard, parsed.order.readback, parsed.order.marketId, parsed.order.side, parsed.order.amountUsd)
                showConfirmForOrder(parsed.order)
            }
            is VoiceParseResult.Navigate -> {
                recordVoiceHistory(heard, VoiceHistoryOutcome.NAVIGATED)
                // v1.1.28: the navigation itself is the confirmation.
                // The old code left the call view up saying "Opened
                // ...", so the screen the user asked for was never
                // visible even though the app had navigated behind
                // the sheet, and the session never listened again,
                // so the next thing the user said was never heard
                // at all. Close the call view, stop listening, and
                // let the navigation show. The user taps the mic
                // again to keep talking.
                listenWatchdogJob?.cancel()
                voiceSession++
                voiceEngine.stopListening()
                voiceEngine.stopVoiceCapture()
                _voiceSheet.value = null
                // Voice intent fix: the leaderboard lives on the
                // home tab, and the wallet flows open the wallet
                // tab plus the website flow the tap buttons open.
                _voiceNavRequest.value = when (parsed.route) {
                    "leaderboard" -> {
                        viewModelScope.launch { refreshLeaderboardAndPoints() }
                        "dashboard"
                    }
                    "wallet/withdraw" -> {
                        openWithdrawSite()
                        "wallet"
                    }
                    "wallet/deposit" -> {
                        openTradingSite()
                        "wallet"
                    }
                    else -> parsed.route
                }
            }
            is VoiceParseResult.Question -> {
                // For platform knowledge questions, enforce the exact 3-step fallback:
                // detected language -> set language -> English.
                // v1.1.33: the Igbo cannot-hear answer is used verbatim,
                // never replaced by a platform answer for the misheard text.
                val answer = if (parsed.question is VoiceQuestion.Knowledge) {
                    if (parsed.question.answer == IGBO_CANNOT_HEAR_YET) parsed.question.answer
                    else resolvePlatformAnswer(
                        heard.lowercase(),
                        event.detectedLanguage,
                        setLang
                    )?.first ?: answerVoiceQuestion(parsed.question, turnLang)
                } else {
                    answerVoiceQuestion(parsed.question, turnLang)
                }
                // v1.1.29: remember the market just shown, so the
                // follow-up ("yes, trade it from there") has one.
                when (parsed.question) {
                    is VoiceQuestion.MarketInfo -> lastVoiceMarketId = parsed.question.marketId
                    is VoiceQuestion.Price -> lastVoiceMarketId =
                        _home.value.markets.firstOrNull { it.asset == parsed.question.asset }?.id
                            ?: lastVoiceMarketId
                    is VoiceQuestion.Knowledge -> assetMention(heard)?.first?.let { asset ->
                        _home.value.markets.firstOrNull { it.asset == asset }?.id
                    }?.let { lastVoiceMarketId = it }
                    else -> {}
                }
                recordVoiceHistory(heard, VoiceHistoryOutcome.ANSWERED)
                if (parsed.question.isConversational) {
                    // v1.1.52: balance and price answers carry
                    // their big-number card above the text.
                    _voiceSheet.value = VoiceSheet.Conversation(answer, answerCardFor(parsed.question))
                    restartListening()
                } else {
                    _voiceSheet.value = VoiceSheet.Message(answer)
                }
            }
            is VoiceParseResult.AskAgain -> {
                maybeReportVoiceFeedback(parsed, heard)
                // v1.1.14: "say it again" means the session stays
                // open so the user can say it again, without
                // tapping the mic.
                _voiceSheet.value = VoiceSheet.Conversation(parsed.message)
                restartListening()
            }
            is VoiceParseResult.OutOfScope -> {
                recordVoiceHistory(heard, VoiceHistoryOutcome.ANSWERED)
                maybeReportVoiceFeedback(parsed, heard)
                // v1.1.14: the refusal is not the end of the call
                // either: the user may ask a question that is in
                // scope next, without tapping the mic again.
                _voiceSheet.value = VoiceSheet.Conversation(parsed.message)
                restartListening()
            }
            is VoiceParseResult.Cancelled -> {
                recordVoiceHistory(heard, VoiceHistoryOutcome.ANSWERED)
                // Voice intent fix: a stopped trade ("don't
                // buy", fresh "cancel") answers plainly and
                // keeps the session open. No order started.
                _voiceSheet.value = VoiceSheet.Conversation(parsed.message)
                restartListening()
            }
        }
        // v1.1.52: coarse per-turn timing buckets. Capture stop
        // to parse end is the wait the user felt; the sheet
        // renders in the same frame. Buckets only, never text.
        logVoiceTiming(event, parseEndAtMs)
    }

    /** v1.1.52: logs the VOICE_TIMING buckets for one turn. */
    private fun logVoiceTiming(event: VoiceEngine.Event.Final, parseEndAtMs: Long) {
        if (event.captureStopAtMs <= 0L) return
        val totalMs = parseEndAtMs - event.captureStopAtMs
        val transcribeMs = if (event.transcribeEndAtMs > 0L && event.transcribeStartAtMs > 0L) {
            event.transcribeEndAtMs - event.transcribeStartAtMs
        } else {
            -1L
        }
        Analytics.logEvent(VOICE_TIMING_EVENT, voiceTimingParams(totalMs, transcribeMs))
    }

    /**
     * v1.1.52: the big-number card for a balance or price
     * question, from the same in-memory values the answer text
     * reads. Null for every other question, and when the value
     * itself is missing (the answer text already says so).
     */
    private fun answerCardFor(q: VoiceQuestion): AnswerCard? = when (q) {
        VoiceQuestion.Balance -> _balance.value?.let { AnswerCard.Balance(formatUsd(it)) }
        is VoiceQuestion.Price -> _home.value.ticker.find { it.asset == q.asset }?.price?.let {
            AnswerCard.Price(ASSET_LABELS[q.asset] ?: q.asset, formatUsd(it))
        }
        else -> null
    }

    /** v1.1.48: an order goes straight to the read-back confirm
     * sheet. The fingerprint, face or passcode before any trade
     * executes is the single identity gate; the old enrollment
     * and voiceprint check machinery is removed. */
    private fun showConfirmForOrder(order: VoiceOrder) {
        val ready = _tradingState.value is TradingState.Ready
        _voiceSheet.value = VoiceSheet.Confirm(order, ready, contextLines = confirmContextLines(order))
        // The read-back is on screen; the user answers it out loud.
        // Listening starts now, capped at two unclear tries, then
        // the card waits for hang-up.
        awaitingConfirmation = true
        confirmUnclearTries = 0
        _confirmListening.value = true
        restartListening()
    }

    /**
     * The plain context under the read-back: the current price of
     * the picked side, the shares the amount buys at that price,
     * and the trading balance. The fill price can move a little;
     * the line says so. Close orders sell shares the user holds,
     * so no price context is shown for them.
     */
    private fun confirmContextLines(order: VoiceOrder): List<String> {
        if (order.isClose) return emptyList()
        val vocab = vocabFor(order.language)
        val lines = mutableListOf<String>()
        val market = _home.value.markets.find { it.id == order.marketId }
            ?: _detail.value.market?.takeIf { it.id == order.marketId }
        val price = if (order.side == TradeSide.UP) market?.p0 else market?.p1
        if (price != null && price > 0) {
            val shares = estimatedShares(order.amountUsd, price)
            if (shares != null) {
                lines.add(
                    fill(
                        vocab.confirmPriceLine,
                        "price" to fmtOutcomePrice(price),
                        "shares" to fmtShares(shares)
                    )
                )
            }
        }
        val balance = _balance.value
        if (balance != null) {
            lines.add(
                fill(
                    vocab.confirmBalanceLine,
                    "balance" to fmtMoney(balance, displayCurrency.value, rates.value)
                )
            )
            if (order.amountUsd > balance) lines.add(vocab.confirmOverBalanceLine)
        }
        return lines
    }

    /** The user confirmed the read-back: place it through the same
     * placeOrder the tap buttons use. No second trading path. The
     * execution happens visibly inside the sheet: the order card
     * stays up with a spinner while it places, then the filled
     * state, never a jump away from the sheet. */
    data class BiometricTradeRequest(val requestId: Long)

    private sealed class PendingBiometricTrade {
        data class Basket(
            val picks: List<BasketPick>,
            val totalAmount: String
        ) : PendingBiometricTrade()


        data class Voice(
            val order: VoiceOrder,
            val marketId: String,
            val tokenId: String,
            val asset: String
        ) : PendingBiometricTrade()

        data class Tapped(
            val marketId: String,
            val tokenId: String,
            val side: TradeSide,
            val amount: String,
            val onDone: (Boolean) -> Unit,
            val sendMarketId: Boolean = false
        ) : PendingBiometricTrade()


    }

    private val _biometricTradeRequest = MutableSharedFlow<BiometricTradeRequest>(extraBufferCapacity = 1)
    val biometricTradeRequest: SharedFlow<BiometricTradeRequest> = _biometricTradeRequest.asSharedFlow()

    private var pendingBiometricRequestId: Long = 0L
    private var pendingBiometricTrade: PendingBiometricTrade? = null

    /** Why trading cannot run right now, in the order language. */
    private fun tradingNotReadyReason(language: VoiceLanguage): String = when (_tradingState.value) {
        is TradingState.NotLinked -> vocabFor(language).linkWalletFirst
        is TradingState.Linked -> vocabFor(language).noTradingSession
        is TradingState.Unreachable -> vocabFor(language).serverUnreachable
        else -> vocabFor(language).tradingNotOpen
    }

    /**
     * Resolves a pending biometric trade as cancelled: the slot
     * clears, the request id moves on so a late result is stale,
     * and a tapped caller hears false instead of waiting forever.
     */
    private fun clearPendingBiometricTrade() {
        val pending = pendingBiometricTrade ?: return
        pendingBiometricTrade = null
        pendingBiometricRequestId++
        (pending as? PendingBiometricTrade.Tapped)?.onDone?.invoke(false)
    }

    /** Replaces the pending trade, resolving a replaced tapped
     * caller as cancelled first. */
    private fun setPendingBiometricTrade(next: PendingBiometricTrade) {
        (pendingBiometricTrade as? PendingBiometricTrade.Tapped)?.onDone?.invoke(false)
        pendingBiometricTrade = next
    }

    /**
     * Voice confirm path: called only after the user says yes to the read back.
     * Stays behind the closed trading gate; never shows the prompt while trading is closed.
     */
    fun confirmVoiceOrder() {
        val sheet = _voiceSheet.value as? VoiceSheet.Confirm ?: return
        awaitingConfirmation = false
        _confirmListening.value = false
        voiceSession++ // a pending listen result is stale; ignore it
        voiceEngine.stopListening()
        val order = sheet.order
        // v1.1.34: a yes when trading is not ready used to die
        // silently, no biometric, no message, nothing. Say why.
        if (!sheet.tradingReady || _tradingState.value !is TradingState.Ready) {
            _voiceSheet.value = VoiceSheet.Message(
                tradingNotReadyReason(order.language), isError = true
            )
            return
        }

        // v1.1.48: amount, minimum and balance are checked before
        // the biometric prompt, so an amount that cannot trade
        // never costs the user a fingerprint.
        val amountError = orderAmountErrorForBalance(
            formatVoiceAmount(order.amountUsd), _balance.value, order.isClose
        )
        if (amountError != null) {
            // The refusal speaks the order language where the vocab
            // has the line; the shape errors stay in plain English.
            val vocab = vocabFor(order.language)
            val balance = _balance.value
            val spoken = when {
                !order.isClose && order.amountUsd < MIN_BUY_USDT ->
                    vocab.minAmountNote
                !order.isClose && balance != null && order.amountUsd > balance ->
                    vocab.confirmOverBalanceLine
                else -> amountError
            }
            _voiceSheet.value = VoiceSheet.Message(spoken, isError = true)
            return
        }

        val market = _home.value.markets.find { it.id == order.marketId }
            ?: _detail.value.market?.takeIf { it.id == order.marketId }
        // v1.1.33: a close order carries its own position token, so
        // it does not need the market to be loaded.
        val tokenId = if (order.isClose) order.tokenId else market?.let {
            if (order.side == TradeSide.UP) it.outcomes.getOrNull(0)?.tokenId
            else it.outcomes.getOrNull(1)?.tokenId
        }
        if (tokenId.isNullOrBlank()) {
            _voiceSheet.value = VoiceSheet.Message(
                vocabFor(order.language).marketGone,
                isError = true
            )
            return
        }

        val requestId = ++pendingBiometricRequestId
        setPendingBiometricTrade(
            PendingBiometricTrade.Voice(
                order = order,
                marketId = order.marketId,
                tokenId = tokenId,
                asset = market?.asset ?: order.marketLabel.ifBlank { "more" }
            )
        )
        _biometricTradeRequest.tryEmit(BiometricTradeRequest(requestId))
    }

    /**
     * Tap Confirm button path: route the on-screen Confirm button here so no
     * execution path can skip the biometric gate. Stays behind the closed trading gate.
     */
    fun requestTappedOrder(
        marketId: String,
        tokenId: String,
        side: TradeSide,
        amount: String,
        onDone: (Boolean) -> Unit = {},
        sendMarketId: Boolean = false
    ) {
        if (_tradingState.value !is TradingState.Ready) {
            onDone(false)
            return
        }
        // v1.1.48: amount, minimum and balance are checked before
        // the biometric prompt, so an amount that cannot trade
        // never costs the user a fingerprint.
        val amountError = orderAmountErrorForBalance(amount, _balance.value)
        if (amountError != null) {
            _tradeMessage.value = amountError
            _tradeMessageIsError.value = true
            onDone(false)
            return
        }
        val requestId = ++pendingBiometricRequestId
        setPendingBiometricTrade(
            PendingBiometricTrade.Tapped(
                marketId = marketId,
                tokenId = tokenId,
                side = side,
                amount = amount,
                onDone = onDone,
                sendMarketId = sendMarketId
            )
        )
        _biometricTradeRequest.tryEmit(BiometricTradeRequest(requestId))
    }

    /**
     * Handles the result from BiometricGate.
     * Only BiometricResult.Success moves the trade to placeOrder().
     */
    fun onBiometricTradeResult(requestId: Long, result: BiometricResult) {
        if (requestId != pendingBiometricRequestId) return
        val pending = pendingBiometricTrade ?: return
        pendingBiometricTrade = null

        if (result !is BiometricResult.Success) {
            val refusal = if (result is BiometricResult.NotSetUp) {
                BiometricGate.REFUSAL_NOT_SET_UP
            } else {
                BiometricGate.REFUSAL_FAILED_OR_CANCELLED
            }
            when (pending) {
                is PendingBiometricTrade.Voice -> {
                    recordVoiceHistory(pending.order.readback, VoiceHistoryOutcome.CANCELLED)
                    _voiceSheet.value = VoiceSheet.Message(refusal, isError = true)
                }
                is PendingBiometricTrade.Tapped -> {
                    _tradeMessage.value = refusal
                    _tradeMessageIsError.value = true
                    pending.onDone(false)
                }
                is PendingBiometricTrade.Basket -> {
                    _tradeMessage.value = refusal
                    _tradeMessageIsError.value = true
                }
            }
            return
        }

        // Re-check the closed trading gate before execution. A
        // state flip since the prompt resolves the pending trade
        // with the reason, never a silent strand.
        if (_tradingState.value !is TradingState.Ready) {
            when (pending) {
                is PendingBiometricTrade.Voice -> {
                    recordVoiceHistory(pending.order.readback, VoiceHistoryOutcome.CANCELLED)
                    _voiceSheet.value = VoiceSheet.Message(
                        tradingNotReadyReason(pending.order.language), isError = true
                    )
                }
                is PendingBiometricTrade.Tapped -> {
                    _tradeMessage.value = tradingNotReadyReason(_voiceLanguage.value)
                    _tradeMessageIsError.value = true
                    pending.onDone(false)
                }
                is PendingBiometricTrade.Basket -> {
                    _tradeMessage.value = tradingNotReadyReason(_voiceLanguage.value)
                    _tradeMessageIsError.value = true
                }
            }
            return
        }

        when (pending) {
            is PendingBiometricTrade.Voice -> executeConfirmedVoiceOrder(pending)
            is PendingBiometricTrade.Basket -> executeBasketOrders(pending.picks, pending.totalAmount)
            is PendingBiometricTrade.Tapped -> {
                placeOrder(
                    pending.marketId,
                    pending.tokenId,
                    pending.side,
                    pending.amount,
                    pending.onDone,
                    sendMarketId = pending.sendMarketId
                )
            }
        }
    }

    private fun executeConfirmedVoiceOrder(pending: PendingBiometricTrade.Voice) {
        val order = pending.order
        _voiceSheet.value = VoiceSheet.Executing(order)
        val onDone: (Boolean) -> Unit = { ok ->
            recordVoiceHistory(
                order.readback,
                if (ok) VoiceHistoryOutcome.TRADED else VoiceHistoryOutcome.CANCELLED
            )
            // v1.1.10: log the confirmed voice order for Analytics.
            // Coarse only: side, market asset, success. Never the amount.
            Analytics.logEvent(
                AnalyticsEvents.VOICE_ORDER,
                mapOf(
                    AnalyticsEvents.PARAM_SIDE to if (order.side == TradeSide.UP) "up" else "down",
                    AnalyticsEvents.PARAM_ASSET to pending.asset,
                    AnalyticsEvents.PARAM_SUCCESS to ok.toString()
                )
            )
            val filled = lastOrderFillConfirmed
            val msg = _tradeMessage.value
                ?: when {
                    ok && filled -> "Order filled."
                    ok -> "Order accepted. The fill is not confirmed yet. Check your positions in a moment."
                    else -> "Order could not be placed. Try again."
                }
            // The user may have hung up while it placed: then the
            // sheet is gone and the result stays gone with it, so
            // the sheet never pops back up on its own.
            if (_voiceSheet.value is VoiceSheet.Executing) {
                _voiceSheet.value = VoiceSheet.Executed(order, ok, msg, fillConfirmed = filled)
            }
        }
        // v1.1.33: a close order sells the position (SELL + size),
        // never buys the other side.
        if (order.isClose) {
            closePosition(order.marketId, pending.tokenId, formatVoiceAmount(order.amountUsd), onDone)
        } else {
            placeOrder(order.marketId, pending.tokenId, order.side, formatVoiceAmount(order.amountUsd), onDone)
        }
    }

    /** The user cancelled the read-back: nothing is placed. */
    fun cancelVoiceOrder() {
        val sheet = _voiceSheet.value as? VoiceSheet.Confirm ?: return
        clearPendingBiometricTrade()
        awaitingConfirmation = false
        _confirmListening.value = false
        transcriptionWatchdogJob?.cancel()
        voiceSession++ // a pending listen result is stale; ignore it
        voiceEngine.stopListening()
        recordVoiceHistory(sheet.order.readback, VoiceHistoryOutcome.CANCELLED)
        _voiceSheet.value = null
    }

    /** The user answered the read-back out loud. A yes confirms the
     * order, a no cancels it, an unclear answer gets one more
     * listen and then listening stops: the card stays up until the
     * user hangs up, since there are no tap buttons on it. */
    private fun processConfirmFinal(event: VoiceEngine.Event.Final) {
        // The yes or no is parsed in the order language first,
        // then the detected language, then the Settings language,
        // then English: a Yoruba order answered "beeni" under
        // English Settings is a yes. A no in any language wins.
        val orderLanguage = (_voiceSheet.value as? VoiceSheet.Confirm)?.order?.language
            ?: _voiceLanguage.value
        val result = parseConfirmationForOrder(
            event.candidates,
            orderLanguage = orderLanguage,
            settingsLanguage = _voiceLanguage.value,
            detectedLanguage = event.detectedLanguage
        )
        // v1.1.52: an unclear yes or no earns the same one
        // parse-first retry as a weak turn parse, before it
        // counts as an unclear try: as WAV when the first call
        // used Opus, else forced to the Settings language on a
        // mismatch the server did not already retry.
        if (result == VoiceConfirmation.UNCLEAR) {
            val setLang = _voiceLanguage.value
            val retryAction = voiceRetryDecision(
                parseIsWeak = true,
                usedOpus = event.usedOpus,
                serverRetried = event.serverRetried,
                detectedLanguage = event.detectedLanguage,
                settingsLanguage = setLang
            )
            if (retryAction != VoiceRetryAction.NONE && event.pcm.isNotEmpty()) {
                val session = voiceSession
                startTranscriptionWatchdog(session)
                viewModelScope.launch {
                    val forceWav = retryAction == VoiceRetryAction.FORCE_WAV
                    val retryLangCode = if (forceWav) cloudHintFor(setLang) else setLang.code
                    val retry = voiceEngine.retryTranscribe(event.pcm, retryLangCode, forceWav)
                    if (session != voiceSession) return@launch
                    transcriptionWatchdogJob?.cancel()
                    val retryText = retry?.text?.let { cleanRecognizedText(it) }
                    val candidates = if (!retryText.isNullOrBlank() && retryText !in event.candidates) {
                        event.candidates + retryText
                    } else {
                        event.candidates
                    }
                    val retryResult = parseConfirmationForOrder(
                        candidates,
                        orderLanguage = orderLanguage,
                        settingsLanguage = setLang,
                        detectedLanguage = event.detectedLanguage
                    )
                    logVoiceTiming(event, SystemClock.uptimeMillis())
                    applyConfirmationResult(retryResult)
                }
                return
            }
        }
        logVoiceTiming(event, SystemClock.uptimeMillis())
        applyConfirmationResult(result)
    }

    /** Acts on a parsed spoken yes or no. */
    private fun applyConfirmationResult(result: VoiceConfirmation) {
        when (result) {
            VoiceConfirmation.YES -> {
                awaitingConfirmation = false
                _confirmListening.value = false
                confirmVoiceOrder()
            }
            VoiceConfirmation.NO -> {
                awaitingConfirmation = false
                _confirmListening.value = false
                cancelVoiceOrder()
            }
            VoiceConfirmation.UNCLEAR -> {
                confirmUnclearTries++
                if (confirmUnclearTries >= 2) {
                    awaitingConfirmation = false
                    _confirmListening.value = false
                } else {
                    restartListening()
                }
            }
        }
    }

    /** Ends the voice call: hangs up whatever the voice session is
     * doing. On the confirm card it cancels the order, like tapping
     * Cancel. The overlay going away is the end of the session. */
    fun hangUpVoice() {
        if (_voiceSheet.value is VoiceSheet.Executing) return
        if (_voiceSheet.value is VoiceSheet.Confirm) {
            cancelVoiceOrder()
            return
        }
        dismissVoiceSheet()
    }

    /** The opt-in toggle in voice settings. Off by default. */
    fun setVoiceFeedbackOptIn(enabled: Boolean) {
        viewModelScope.launch { voiceFeedbackStore.setEnabled(enabled) }
    }

    /** Sends a failed phrase back for training, only when the user
     * opted in, only the phrase text, the language and the app
     * version. Best-effort on IO: it never blocks the session, and
     * a failed send is silent. */
    private fun maybeReportVoiceFeedback(parsed: VoiceParseResult, heard: String) {
        if (!shouldReportVoiceFeedback(parsed)) return
        val report = buildVoiceFeedbackReport(
            heard, _voiceLanguage.value.code, BuildConfig.VERSION_NAME
        )
        viewModelScope.launch(Dispatchers.IO) {
            voiceFeedbackReporter.report(report, voiceFeedbackOptIn.value)
        }
    }

    private fun answerVoiceQuestion(
        q: VoiceQuestion,
        replyLanguage: VoiceLanguage = _voiceLanguage.value
    ): String {
        // v1.1.10: log the answered voice question for Analytics.
        // Coarse only: the question type, plus the asset code where
        // the question names one.
        Analytics.logEvent(AnalyticsEvents.VOICE_QUESTION, voiceQuestionParams(q))
        // v1.1.12: answers follow the voice language. The English
        // strings are byte-identical to the old ones.
        val vocab = vocabFor(replyLanguage)
        return when (q) {
        is VoiceQuestion.Price -> {
            val asset = _home.value.ticker.find { it.asset == q.asset }
            val label = ASSET_LABELS[q.asset] ?: q.asset
            val price = asset?.price
            // v1.1.52: a price older than 15 seconds says its age.
            if (price != null) {
                withFreshnessNote(
                    fill(vocab.answerPrice, "label" to label, "price" to formatUsd(price)),
                    tickerUpdatedAtMs,
                    System.currentTimeMillis(),
                    vocab
                )
            } else fill(vocab.answerNoPrice, "label" to label)
        }
        VoiceQuestion.Balance -> {
            val b = _balance.value
            // v1.1.52: a balance older than 15 seconds says its age.
            if (b != null) {
                withFreshnessNote(
                    fill(vocab.answerBalance, "balance" to formatUsd(b)),
                    balanceUpdatedAtMsInternal,
                    System.currentTimeMillis(),
                    vocab
                )
            } else vocab.answerNoBalance
        }
        VoiceQuestion.HowToTrade -> vocab.answerHowToTrade
        VoiceQuestion.TradingOpens -> vocab.answerTradingOpen
        VoiceQuestion.GreetingHello -> if (replyLanguage == VoiceLanguage.ENGLISH) GREETING_HELLO_ANSWER else vocab.greetingAnswer
        VoiceQuestion.GreetingHowAreYou -> if (replyLanguage == VoiceLanguage.ENGLISH) GREETING_HOW_ARE_YOU_ANSWER else vocab.howAreYouAnswer
        VoiceQuestion.CheckIn -> vocab.checkInAnswer
        VoiceQuestion.MostLiquid -> {
            val markets = _home.value.markets
            if (markets.isEmpty()) {
                vocab.answerNoMarkets
            } else {
                val best = markets.maxByOrNull { parseNum(it.vol24) ?: parseNum(it.volume) ?: 0.0 }
                val vol = best?.let { parseNum(it.vol24) ?: parseNum(it.volume) ?: 0.0 } ?: 0.0
                if (best == null || vol <= 0.0) {
                    vocab.answerNoVolume
                } else {
                    fill(vocab.answerLiquid, "market" to marketShortLabel(best), "volume" to formatUsd(vol))
                }
            }
        }
        is VoiceQuestion.Knowledge -> q.answer
        is VoiceQuestion.News -> {
            val label = ASSET_LABELS[q.asset] ?: q.asset
            val items = latestNewsFor(_home.value.news.items, q.asset)
            if (items.isEmpty()) {
                // No news in the app for this coin: say so plainly,
                // and offer the forecast and the price instead. Never
                // invent news, and never present a price move as news.
                val market = _home.value.markets.firstOrNull { it.asset == q.asset }
                val price = _home.value.ticker.find { it.asset == q.asset }?.price
                val verdict = market?.let { forecastFor(it)?.verdict }
                val extra = buildString {
                    if (price != null) append(" $label is ${formatUsd(price)}.")
                    if (verdict != null) append(" The forecast for the $label market is $verdict.")
                }
                fill(vocab.answerNoNews, "label" to label, "extra" to extra)
            } else {
                val first = items.first()
                val source = first.source?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                val more = if (items.size > 1) " There are ${items.size} stories." else ""
                fill(
                    vocab.answerNews,
                    "label" to label,
                    "title" to (first.title ?: "No headline"),
                    "source" to source,
                    "more" to more
                )
            }
        }
        is VoiceQuestion.MarketInfo -> {
            val m = _home.value.markets.find { it.id == q.marketId }
                ?: _detail.value.market?.takeIf { it.id == q.marketId }
            if (m == null) {
                vocab.answerNoMarket
            } else {
                val yes = m.p0?.let { formatOutcomePrice(it) } ?: "-"
                val no = m.p1?.let { formatOutcomePrice(it) } ?: "-"
                fill(vocab.answerMarket, "question" to m.question, "yes" to yes, "no" to no)
            }
        }
        // Voice intent fix: the user's own points total from
        // the points state. Not linked says so plainly instead
        // of showing a made-up zero.
        VoiceQuestion.Points -> {
            viewModelScope.launch { refreshLeaderboardAndPoints() }
            when (val state = _points.value) {
                is PointsUiState.Content ->
                    fill(vocab.answerPoints, "points" to state.data.pointsTotal.toString())
                PointsUiState.NotLinked -> vocab.answerPointsNotLinked
                else -> vocab.answerPointsUnavailable
            }
        }
        // Voice intent fix: "who is winning" from the board
        // state: top winner and biggest loser, or the empty
        // board line before the first filled trade today.
        VoiceQuestion.Leaderboard -> {
            viewModelScope.launch { refreshLeaderboardAndPoints() }
            when (val state = _leaderboard.value) {
                is LeaderboardUiState.Content -> {
                    val board = state.data
                    val winner = board.winners.firstOrNull()
                    val loser = board.losers.firstOrNull()
                    when {
                        board.empty || (winner == null && loser == null) ->
                            vocab.answerLeaderboardEmpty
                        winner != null && loser != null ->
                            fill(vocab.answerLeaderboardWinner, "name" to winner.name, "pnl" to formatPnl(winner.pnl)) +
                                " " + fill(vocab.answerLeaderboardLoser, "name" to loser.name, "pnl" to formatPnl(loser.pnl))
                        winner != null ->
                            fill(vocab.answerLeaderboardWinner, "name" to winner.name, "pnl" to formatPnl(winner.pnl))
                        else ->
                            fill(vocab.answerLeaderboardLoser, "name" to loser!!.name, "pnl" to formatPnl(loser.pnl))
                    }
                }
                else -> vocab.answerLeaderboardUnavailable
            }
        }
    }
    }

    private fun formatUsd(v: Double): String = "$" + String.format(Locale.US, "%,.2f", v)

    private fun formatOutcomePrice(v: Double): String = fmtOutcomePrice(v)

    private fun recordVoiceHistory(text: String, outcome: VoiceHistoryOutcome) {
        val updated = addVoiceHistory(
            _voiceHistory.value,
            VoiceHistoryEntry(text, outcome, System.currentTimeMillis())
        )
        _voiceHistory.value = updated
        voiceStore.saveHistory(updated)
    }

    fun clearVoiceHistory() {
        _voiceHistory.value = emptyList()
        voiceStore.clearHistory()
    }

    override fun onCleared() {
        voiceEngine.destroy()
        super.onCleared()
    }

    // ---- Wallet linking ----

    /** Money flow waiting on a wallet link: deposit, withdraw, trade, basket or referral. */
    private var pendingAfterLink: String? = null
    private var pendingBasketAmount: String? = null
    // A move waiting on a fresh link after a 401 or 403. The same
    // intent, and so the same idempotency key, retries once.
    private var pendingMoveRetry: MoveIntent? = null
    private var pendingMoveFromWithdraw: Boolean = false
    private var setupSigningOpened: Boolean = false

    /**
     * One tap from no wallet to linked: the link page connects the
     * wallet, the link signature starts at once there, and setup
     * registration runs in the same flow. A live session skips every
     * signature prompt. [pendingAction] continues after linking.
     */
    /** Which money screen is open over the tabs: withdraw or transfer. */
    private val _moneyScreen = MutableStateFlow<String?>(null)
    val moneyScreen: StateFlow<String?> = _moneyScreen.asStateFlow()

    fun openMoneyScreen(screen: String) {
        if (_tradingState.value is TradingState.Ready) {
            _moneyScreen.value = screen
            refreshTransferBalances()
        } else {
            requestWalletConnect(screen)
        }
    }

    fun closeMoneyScreen() {
        _moneyScreen.value = null
    }

    /** Opens a page in the browser, such as the withdrawal signing page. */
    fun openBrowser(url: String) {
        viewModelScope.launch { _openBrowser.emit(url) }
    }

    /** Move and withdraw screen state. */
    private val _money = MutableStateFlow(MoneyFlowState())
    val money: StateFlow<MoneyFlowState> = _money.asStateFlow()

    /** Loads the balances the move and withdraw screens show. */
    fun refreshTransferBalances() {
        val state = _tradingState.value as? TradingState.Ready ?: return
        val session = tradingRepo.sessionToken() ?: return
        _money.value = _money.value.copy(balancesLoading = true)
        viewModelScope.launch {
            when (val r = tradingRepo.transferBalance(state.address, session)) {
                is ApiResult.Success -> _money.value = _money.value.copy(
                    transferBalances = r.data, balancesLoading = false
                )
                is ApiResult.Error -> {
                    val balances = tradingRepo.loadBalances(state.address, session)
                    _money.value = _money.value.copy(
                        transferBalances = TransferBalances(balances?.trading, balances?.vault, null),
                        balancesLoading = false
                    )
                }
            }
        }
    }

    /**
     * Runs a move under one idempotency key per intent. Success
     * refreshes balances and continues the withdrawal review. A
     * processing or unknown outcome keeps the key and offers Check
     * move. A settled refusal clears the key. A link or register
     * error runs that step once, then retries the move once with the
     * same key.
     */
    fun startMove(direction: TransferDirection, amount: String, fromWithdraw: Boolean = false) {
        val state = _tradingState.value as? TradingState.Ready ?: run {
            requestWalletConnect("withdraw")
            return
        }
        val session = tradingRepo.sessionToken() ?: run {
            requestWalletConnect("withdraw")
            return
        }
        val existing = _money.value.moveIntent
        val intent = if (existing != null && existing.direction == direction &&
            existing.amount == amount && existing.walletAddress == state.address
        ) existing else MoveIntent(direction, amount, java.util.UUID.randomUUID().toString(), state.address)
        _money.value = _money.value.copy(moveIntent = intent, moveBusy = true, moveMessage = null)
        viewModelScope.launch { runMove(state.address, session, intent, fromWithdraw, retriedAfterLink = false) }
    }

    /** Checks a processing move again under the same key. */
    fun checkMove() {
        val intent = _money.value.moveIntent ?: return
        startMove(intent.direction, intent.amount, fromWithdraw = true)
    }

    private suspend fun runMove(address: String, session: String, intent: MoveIntent, fromWithdraw: Boolean, retriedAfterLink: Boolean) {
        when (val r = tradingRepo.transfer(address, session, intent.amount, intent.idempotencyKey, intent.direction)) {
            is ApiResult.Success -> {
                val outcome = moveKeyOutcome(httpStatus = 200, processing = r.data.processing, ok = r.data.ok)
                when (outcome) {
                    MoveKeyOutcome.Done -> {
                        _money.value = _money.value.copy(
                            moveIntent = null, moveBusy = false, moveProcessing = false,
                            moveMessage = r.data.message.ifBlank { null },
                            withdrawReviewReady = fromWithdraw
                        )
                        refreshTransferBalances()
                        refreshTrading(force = true)
                    }
                    MoveKeyOutcome.KeepKey -> _money.value = _money.value.copy(
                        moveBusy = false, moveProcessing = true,
                        moveMessage = r.data.message.ifBlank { null }
                    )
                    MoveKeyOutcome.ClearKey -> _money.value = _money.value.copy(
                        moveIntent = null, moveBusy = false, moveProcessing = false,
                        moveMessage = r.data.message.ifBlank { null }
                    )
                }
            }
            is ApiResult.Error -> {
                val linkError = r.code == 401 || r.code == 403 ||
                    r.message.contains("link", ignoreCase = true) ||
                    r.message.contains("register", ignoreCase = true) ||
                    r.message.contains("session", ignoreCase = true)
                if (linkError && !retriedAfterLink) {
                    // The stored session is dead. Clear it, run the
                    // full link flow, and retry this same intent
                    // once with its idempotency key when the fresh
                    // session lands. The key is kept meanwhile.
                    tokens.clearTradingSession()
                    // Refresh to the unlinked state first, or the
                    // stale Ready state makes connect continue at
                    // once with no session and the move is dropped.
                    _tradingState.value = TradingState.Linked(intent.walletAddress)
                    pendingMoveRetry = intent
                    pendingMoveFromWithdraw = fromWithdraw
                    _money.value = _money.value.copy(
                        moveIntent = intent,
                        moveBusy = false, moveProcessing = true,
                        moveMessage = "Link your wallet again to finish this move."
                    )
                    requestWalletConnect("move-retry")
                    return
                }
                when (moveKeyOutcome(httpStatus = r.code, processing = false, ok = false)) {
                    MoveKeyOutcome.KeepKey -> _money.value = _money.value.copy(
                        moveBusy = false, moveProcessing = true, moveMessage = r.message
                    )
                    else -> _money.value = _money.value.copy(
                        moveIntent = null, moveBusy = false, moveProcessing = false, moveMessage = r.message
                    )
                }
            }
        }
    }

    /**
     * Asks for withdrawal sign data and checks it before any signing.
     * A server refusal with action transfer_to_vault offers its move
     * amount. The server error text always shows.
     */
    fun requestWithdrawReview(amount: String, chainId: Int) {
        val state = _tradingState.value as? TradingState.Ready ?: run {
            requestWalletConnect("withdraw")
            return
        }
        val session = tradingRepo.sessionToken() ?: run {
            requestWalletConnect("withdraw")
            return
        }
        // v1.1.64: a new review drops the old sign data first.
        // Stale sign data must never stay signable while the new
        // request runs or after it fails.
        _money.value = _money.value.copy(
            withdrawBusy = true, withdrawMessage = null, signError = null,
            signReply = null, serverMoveAmount = null, withdrawReviewReady = false
        )
        viewModelScope.launch {
            when (val r = tradingRepo.withdrawSign(state.address, session, chainId, amount)) {
                is ApiResult.Success -> {
                    val reply = r.data
                    val serverMove = serverMoveAmount(reply.action, reply.moveAmount)
                    if (serverMove != null) {
                        _money.value = _money.value.copy(
                            withdrawBusy = false,
                            serverMoveAmount = serverMove,
                            withdrawMessage = reply.message.ifBlank { null },
                            signReply = reply,
                            withdrawReviewReady = false
                        )
                        return@launch
                    }
                    val error = withdrawSignDataError(reply, chainId, state.address, amount)
                    _money.value = _money.value.copy(
                        withdrawBusy = false,
                        signReply = if (error == null) reply else null,
                        signError = error,
                        withdrawMessage = reply.message.ifBlank { null },
                        withdrawReviewReady = error == null
                    )
                }
                is ApiResult.Error -> _money.value = _money.value.copy(
                    withdrawBusy = false, withdrawMessage = r.message,
                    signReply = null, serverMoveAmount = null, withdrawReviewReady = false
                )
            }
        }
    }

    /** Amount or chain changed: old sign data no longer matches. */
    fun clearWithdrawReview() {
        _money.value = _money.value.copy(
            signReply = null, signError = null,
            serverMoveAmount = null, withdrawReviewReady = false
        )
    }

    /** Clears a held move when the wallet changes or disconnects. */
    /** Disconnects the wallet: session and link go, and any held move clears. */
    fun disconnectWallet() {
        _balance.value = null
        _vaultBalance.value = null
        _positions.value = emptyList()
        _orders.value = emptyList()
        _claims.value = emptyList()
        _claimsTotal.value = "0"
        _balanceUpdatedAtMs.value = null
        balanceUpdatedAtMsInternal = 0L
        tokens.clearTradingSession()
        tokens.linkedWallet = null
        tokens.clearPendingLinkAddress()
        tokens.clearPendingLinkNonce()
        clearMoveIntent()
        pendingAfterLink = null
        pendingBasketAmount = null
        _link.value = WalletLinkState()
        refreshTrading(force = true)
    }

    fun clearMoveIntent() {
        _money.value = _money.value.copy(moveIntent = null, moveProcessing = false)
    }

    /**
     * Linked on the server but this app holds no session (the
     * session handoff never arrived). Check link alone can never
     * fix that: run the link flow again so a fresh session is
     * handed back through the deep link.
     */
    fun relinkWallet() {
        if (_tradingState.value is TradingState.Linked) startWalletConnect(null)
        else requestWalletConnect(null)
    }

    fun requestWalletConnect(pendingAction: String? = null, basketAmount: String? = null) {
        // v1.1.77: one identity source decides. Linked, and
        // unreachable with a known wallet, go straight to the
        // link page so a fresh session can land. No Choose
        // wallet dialog in between: it read as Link wallet
        // doing nothing. When the server says NotLinked, a
        // stale saved address does not override it, and the
        // choice shows first. Create wallet is not live yet.
        val decision = walletSurfaceDecision(
            WalletSurface.WALLET_CONNECT,
            _tradingState.value,
            _link.value.linkedAddress
        )
        if (decision.action == WalletAction.CHOOSE_WALLET) {
            walletChoiceAction = pendingAction
            walletChoiceBasket = basketAmount
            _walletChoice.value = true
            return
        }
        startWalletConnect(pendingAction, basketAmount)
    }

    private fun startWalletConnect(pendingAction: String? = null, basketAmount: String? = null) {
        when (val state = _tradingState.value) {
            is TradingState.Ready -> {
                if (_link.value.setupNeeded) {
                    // A live session with setup incomplete runs
                    // setup first; the money flow continues only
                    // after registered is true.
                    pendingAfterLink = pendingAction
                    pendingBasketAmount = basketAmount
                    runWalletSetup()
                } else {
                    pendingAfterLink = null
                    continueAfterLink(pendingAction, basketAmount)
                }
            }
            is TradingState.Linked -> {
                pendingAfterLink = pendingAction
                pendingBasketAmount = basketAmount
                tokens.pendingLinkAddress = state.address
                _link.value = _link.value.copy(address = state.address)
                startWalletLink(openAtOnce = true)
            }
            is TradingState.Unreachable -> {
                val known = knownWalletAddress(state, _link.value.linkedAddress)
                if (!known.isNullOrBlank()) {
                    pendingAfterLink = pendingAction
                    pendingBasketAmount = basketAmount
                    tokens.pendingLinkAddress = known
                    _link.value = _link.value.copy(address = known)
                    startWalletLink(openAtOnce = true)
                } else {
                    startFreshWalletConnect(pendingAction, basketAmount)
                }
            }
            else -> startFreshWalletConnect(pendingAction, basketAmount)
        }
    }

    private fun startFreshWalletConnect(pendingAction: String?, basketAmount: String?) {
                pendingAfterLink = pendingAction
                pendingBasketAmount = basketAmount
                viewModelScope.launch {
                    val nonce = tradingRepo.requestLinkNonce()
                    if (nonce == null) {
                        _link.value = _link.value.copy(
                            message = "Could not start wallet linking. Check your connection and try again.",
                            isError = true
                        )
                        return@launch
                    }
                    tokens.pendingLinkNonce = nonce
                    pollLinkClaim()
                    tokens.clearPendingLinkAddress()
                    // v1.1.64: Connect carries the stored referral
                    // code, same as the typed-address link. It was
                    // read from a store nothing writes, so ref was
                    // lost on the Connect path.
                    val referralRef = try {
                        referralRefStore.ref.first()
                    } catch (e: Exception) {
                        null
                    }
                    val url = linkPageUrl(nonce, referralRef)
                    _link.value = _link.value.copy(linkUrl = url, message = null, isError = false)
                    _openBrowser.emit(url)
                }
    }

    /** Continues the money flow that asked for a wallet. */
    private fun continueAfterLink(action: String?, basketAmount: String?) {
        when (action) {
            "deposit" -> openTradingSite()
            "basket" -> basketAmount?.let { loadSlipQuotes(it) }
            "referral" -> refreshTrading(force = true)
            "withdraw", "transfer" -> openMoneyScreen(action)
            "move-retry" -> {
                val intent = pendingMoveRetry
                val fromWithdraw = pendingMoveFromWithdraw
                pendingMoveRetry = null
                val session = tradingRepo.sessionToken()
                // The fresh session just landed; the trading state
                // refresh may not have caught up, so the intent
                // wallet address is the fallback, never a drop.
                val address = (_tradingState.value as? TradingState.Ready)?.address
                    ?: intent?.walletAddress
                if (intent != null && address != null && session != null) {
                    _money.value = _money.value.copy(moveBusy = true, moveProcessing = false)
                    viewModelScope.launch {
                        runMove(address, session, intent, fromWithdraw, retriedAfterLink = true)
                    }
                }
            }
            else -> Unit
        }
    }

    /**
     * After a link lands: setup registration when the server says the
     * wallet is not registered yet, then balances load at once and
     * the waiting money flow continues.
     */
    private suspend fun finishWalletLink(address: String, session: String) {
        tokens.clearPendingLinkNonce()
        tokens.clearPendingLinkAddress()
        val registered = when (val r = tradingRepo.registerStatus(address, session)) {
            is ApiResult.Success -> r.data.registered
            is ApiResult.Error -> {
                // Unknown, never registered: setup stays needed
                // with a retry path, and the waiting money flow
                // does not continue into a wallet-not-bound error.
                _link.value = _link.value.copy(
                    linkedAddress = address,
                    setupNeeded = true,
                    setupUnknown = true,
                    message = "We could not check wallet setup. Tap Finish wallet setup to try again.",
                    isError = true
                )
                refreshTrading(force = true)
                return
            }
        }
        if (walletSetupStep(registered) == WalletSetupStep.SignSetup) {
            val setup = when (val m = tradingRepo.registerMessage(address, session)) {
                is ApiResult.Success -> m.data
                is ApiResult.Error -> null
            }
            _link.value = _link.value.copy(
                linkedAddress = address,
                setupNeeded = true,
                setupUnknown = setup == null,
                setupMessage = setup?.message,
                setupTimestamp = setup?.timestamp,
                message = if (setup == null) {
                    "We could not load wallet setup. Tap Finish wallet setup to try again."
                } else {
                    "Sign the setup message to finish. No transaction. No gas."
                },
                isError = setup == null
            )
            refreshTrading(force = true)
            // Run the setup signature in the same flow as linking,
            // once. A cancelled signature returns without a sign
            // and leaves the Finish wallet setup retry in place.
            if (setup != null && !setupSigningOpened) {
                setupSigningOpened = true
                openSetupSigning(setup)
            }
            return
        }
        _link.value = _link.value.copy(
            linkedAddress = address,
            setupNeeded = false,
            setupUnknown = false,
            setupMessage = null,
            setupTimestamp = null,
            message = "Wallet linked",
            isError = false
        )
        setupSigningOpened = false
        refreshTrading(force = true)
        val action = pendingAfterLink
        val amount = pendingBasketAmount
        pendingAfterLink = null
        pendingBasketAmount = null
        continueAfterLink(action, amount)
    }

    /**
     * Screen flow for setupNeeded. An unknown register read is
     * checked again. A known unregistered wallet runs the setup
     * signature on the link page in the same flow as linking, and
     * the return re-checks registration before any money flow
     * continues.
     */
    fun runWalletSetup() {
        val address = knownWalletAddress(
            _tradingState.value, _link.value.linkedAddress
        )
        val session = tradingRepo.sessionToken()
        if (address == null || session == null) {
            // No live session yet: link first, then setup runs.
            requestWalletConnect(pendingAfterLink, pendingBasketAmount)
            return
        }
        // A live session must not skip setup through the Ready
        // shortcut. Re-check registration here: registered skips
        // the signature, unregistered signs, a failed read retries.
        setupSigningOpened = false
        viewModelScope.launch { finishWalletLink(address, session) }
    }

    /**
     * Opens the setup signature page. The wallet signs the setup
     * message there and returns through /linked with setup_sign,
     * which submitSetupSignature sends with its timestamp.
     */
    private suspend fun openSetupSigning(setup: RegisterMessage) {
        val nonce = tradingRepo.requestLinkNonce()
        if (nonce == null) {
            _link.value = _link.value.copy(
                setupNeeded = true,
                setupUnknown = true,
                message = "Could not start wallet setup. Tap Finish wallet setup to try again.",
                isError = true
            )
            return
        }
        tokens.pendingLinkNonce = nonce
                    pollLinkClaim()
        val url = setupPageUrl(nonce, setup.timestamp, setup.message)
        _link.value = _link.value.copy(
            linkUrl = url,
            message = "Sign the setup message to finish. No transaction. No gas.",
            isError = false
        )
        _openBrowser.emit(url)
    }

    /**
     * Sends a setup signature with its timestamp (sign and
     * timestamp, the fields the server reads), then re-checks
     * registration so the waiting flow can continue.
     */
    fun submitWalletSetup(signature: String) {
        val address = knownWalletAddress(
            _tradingState.value, _link.value.linkedAddress
        ) ?: return
        val session = tradingRepo.sessionToken() ?: return
        val timestamp = _link.value.setupTimestamp?.takeIf { it.isNotBlank() }
            ?: (System.currentTimeMillis() / 1000).toString()
        viewModelScope.launch { submitSetupSignature(address, session, signature, timestamp) }
    }

    /**
     * Sends a setup signature with its timestamp (sign and
     * timestamp, the fields the server reads), then re-checks
     * registration so the waiting flow can continue only once
     * registered is true.
     */
    private suspend fun submitSetupSignature(address: String, session: String, signature: String, timestamp: String) {
        when (val r = tradingRepo.registerSubmit(address, session, signature, timestamp)) {
            is ApiResult.Success -> finishWalletLink(address, session)
            is ApiResult.Error -> _link.value = _link.value.copy(
                setupNeeded = true,
                setupUnknown = true,
                message = r.message,
                isError = true
            )
        }
    }

    fun setLinkAddress(address: String) {
        // A new address invalidates any link already started for the
        // old one, so the shown link and pending address go with it.
        _link.value = _link.value.copy(address = address, message = null, linkUrl = null, pendingAddress = null)
    }

    /**
     * v1.1.32: starts the link by fetching a fresh nonce and showing
     * the link. Nothing opens on its own: the user taps Open in
     * browser, or copies the link and pastes it in their own wallet
     * app. The app never opens a wallet for them.
     */
    fun startWalletLink(openAtOnce: Boolean = false) {
        viewModelScope.launch {
            val address = _link.value.address.trim()
            if (!isValidWalletAddress(address)) {
                _link.value = _link.value.copy(message = "Enter a valid wallet address.", isError = true)
                return@launch
            }
            _link.value = _link.value.copy(checking = true, message = null)
            val nonce = tradingRepo.requestLinkNonce()
            _link.value = _link.value.copy(checking = false)
            if (nonce == null) {
                _link.value = _link.value.copy(
                    message = "Could not reach Prognos Labs. Please try again later.",
                    isError = true
                )
                return@launch
            }
            // Remember which wallet this device asked to link, so the
            // return from the browser can only ever complete this link.
            tokens.pendingLinkAddress = address
            tokens.pendingLinkNonce = nonce
                    pollLinkClaim()
            val referralRef = try {
                referralRefStore.ref.first()
            } catch (e: Exception) {
                null
            }
            val url = linkPageUrl(nonce, referralRef)
            if (openAtOnce) _openBrowser.emit(url)
            _link.value = _link.value.copy(
                linkUrl = url,
                pendingAddress = normalizedWalletAddress(address),
                message = "Link ready. Sign in your wallet, then come back here.",
                isError = false
            )
        }
    }

    /** v1.1.74: no browser opened the link page. Say so where the
     * user tapped, with the copy-the-link next step. */
    fun onBrowserOpenFailed() {
        _link.value = _link.value.copy(
            checking = false,
            message = xyz.prognoslabs.app.data.BROWSER_OPEN_FAILED_MESSAGE,
            isError = true
        )
    }

    /** Opens the link page the user already asked for, in their browser. */
    fun openLinkPage() {
        viewModelScope.launch {
            val url = _link.value.linkUrl ?: return@launch
            _openBrowser.emit(url)
        }
    }

    /** The user copied the link. Tell them the next step. */
    fun onLinkCopied() {
        _link.value = _link.value.copy(
            message = "Link copied. Paste it in your wallet's browser, sign the message there, then come back here and tap Check link.",
            isError = false
        )
    }

    /**
     * Opens the Prognos Labs site in the browser, where deposits and
     * withdrawals happen through the user's own wallet. The app has no
     * native deposit flow: the site holds the wired Gate deposit and
     * withdrawal flows, and the user signs everything in their wallet.
     */
    fun openTradingSite() {
        viewModelScope.launch {
            _openBrowser.emit(AppConfig.LINK_PAGE_URL)
        }
    }

    /** Opens the website withdraw screen directly. */
    fun openWithdrawSite() {
        viewModelScope.launch {
            _openBrowser.emit(AppConfig.WITHDRAW_PAGE_URL)
        }
    }

    private var linkClaimPolling = false

    /**
     * v1.1.81: while a link this device started is pending, poll
     * link_claim by nonce. Signing in the browser records the
     * claim server side, so the app gets its session even when
     * the redirect back never lands. Stops on claim, on nonce
     * clear, or after the 10 minute nonce life.
     */
    fun pollLinkClaim() {
        if (linkClaimPolling) return
        if (tokens.pendingLinkNonce.isNullOrBlank()) return
        if (!tradingRepo.sessionToken().isNullOrBlank() &&
            _tradingState.value is TradingState.Ready) return
        linkClaimPolling = true
        viewModelScope.launch {
            try {
                repeat(80) {
                    val nonce = tokens.pendingLinkNonce
                    if (nonce.isNullOrBlank()) return@launch
                    val claim = tradingRepo.claimLinkSession(nonce)
                    if (claim != null) {
                        val address = claim.address!!
                        val session = claim.session!!
                        val pending = tokens.pendingLinkAddress
                        if (pending.isNullOrBlank() ||
                            walletAddressEquals(pending, address) ||
                            walletAddressEquals(tokens.linkedWallet, address)) {
                            tokens.saveTradingSession(address, session)
                            _link.value = _link.value.copy(
                                linkedAddress = normalizedWalletAddress(address),
                                address = address,
                                pendingAddress = null,
                                linkUrl = null,
                                message = "Wallet linked",
                                isError = false
                            )
                            finishWalletLink(address, session)
                            return@launch
                        }
                        return@launch
                    }
                    kotlinx.coroutines.delay(5000L + it * 125L)
                }
            } finally {
                linkClaimPolling = false
            }
        }
    }

    /** Polls the server for whether the entered wallet is linked yet. */
    fun checkWalletLink() {
        viewModelScope.launch {
            val address = _link.value.address.trim()
            if (!isValidWalletAddress(address)) {
                _link.value = _link.value.copy(message = "Enter a valid wallet address.", isError = true)
                return@launch
            }
            _link.value = _link.value.copy(checking = true, message = null)
            val linked = tradingRepo.isWalletLinked(address)
            _link.value = _link.value.copy(checking = false)
            when (linked) {
                true -> {
                    // If this replaces a different linked wallet, the old
                    // trading session belongs to the old wallet and must
                    // never be reused for the new one. Trading stays
                    // locked until the new link hands back its own
                    // session (redirect or a fresh link).
                    val oldLinked = tokens.linkedWallet
                    if (oldLinked != null && !walletAddressEquals(oldLinked, address)) {
                        tokens.clearTradingSession()
                    }
                    tokens.linkedWallet = address
                    // v1.1.10: log the link for Analytics. Coarse
                    // only: the wallet type, never the address.
                    Analytics.logEvent(
                        AnalyticsEvents.WALLET_LINKED,
                        mapOf(AnalyticsEvents.PARAM_ADDRESS_TYPE to walletAddressType(address))
                    )
                    _link.value = _link.value.copy(
                        linkedAddress = normalizedWalletAddress(address),
                        pendingAddress = null,
                        linkUrl = null,
                        message = if (tradingRepo.sessionToken().isNullOrBlank()) {
                            "Wallet linked, but this app has no session yet. Tap Link again and sign once more to finish."
                        } else {
                            "Wallet linked and verified. Trading is open."
                        },
                        isError = false
                    )
                    refreshTrading(force = true)
                }
                false -> {
                    _link.value = _link.value.copy(
                        message = "That wallet is not linked yet. Sign the link message in your browser first.",
                        isError = true
                    )
                }
                null -> {
                    _link.value = _link.value.copy(
                        message = "Could not reach Prognos Labs. Please try again later.",
                        isError = true
                    )
                }
            }
        }
    }

    /**
     * Handles the redirect back from the link page, if it carries a session.
     *
     * The URL alone is never trusted: a session is stored only when
     * (a) the wallet is one this app asked to link, or one the server
     * already confirmed as linked, and (b) the server confirms the
     * session belongs to that wallet (session_status, no broker call).
     * A planted or guessed token fails (b) and is dropped, and a
     * return for a different wallet fails (a). Nothing is stored
     * until both pass.
     */
    fun handleLinkedReturn(url: String) {
        viewModelScope.launch {
            val parsed: LinkedReturn = parseLinkedReturn(url)
            val session = parsed.session?.trim()
            val address = parsed.address?.trim()
            if (!isAcceptableLinkedReturn(session, address, tokens.pendingLinkAddress, tokens.linkedWallet, connectOutstanding = !tokens.pendingLinkNonce.isNullOrBlank())) {
                // A return for a different wallet is not ours: it
                // must not clear the pending link this device is
                // waiting on, or show an error for a flow the user
                // never started. Only a return for our own wallet
                // that fails verification ends the pending link.
                val ours = walletAddressEquals(address, tokens.pendingLinkAddress) ||
                    walletAddressEquals(address, tokens.linkedWallet)
                if (ours) {
                    tokens.clearPendingLinkAddress()
                    _link.value = _link.value.copy(
                        message = "That link could not be verified. Start the link again.",
                        isError = true,
                        linkUrl = null,
                        pendingAddress = null
                    )
                }
                return@launch
            }
            val valid = tradingRepo.validateSession(address!!, session!!)
            tokens.clearPendingLinkAddress()
            if (!valid) {
                _link.value = _link.value.copy(
                    message = "That link could not be verified. Start the link again.",
                    isError = true
                )
                return@launch
            }
            tokens.saveTradingSession(address, session)
            val setupSign = parsed.setupSign?.trim()
            if (!setupSign.isNullOrBlank()) {
                // Setup signature returned: submit sign and
                // timestamp, then re-check registration before
                // any waiting money flow continues.
                val timestamp = parsed.setupTimestamp?.takeIf { it.isNotBlank() }
                    ?: _link.value.setupTimestamp?.takeIf { it.isNotBlank() }
                    ?: (System.currentTimeMillis() / 1000).toString()
                submitSetupSignature(address, session, setupSign, timestamp)
            } else {
                finishWalletLink(address, session)
            }
            _link.value = _link.value.copy(
                linkedAddress = normalizedWalletAddress(address),
                address = address,
                pendingAddress = null,
                linkUrl = null,
                message = if (_link.value.setupNeeded) {
                    _link.value.message
                        ?: "Sign the setup message to finish. No transaction. No gas."
                } else {
                    "Wallet linked"
                },
                isError = _link.value.setupNeeded && _link.value.isError
            )
            refreshTrading(force = true)
        }
    }

    /** The exact link message for a nonce, for display or debugging. */
    fun linkMessage(nonce: String?): String = linkMessageText(nonce)
}
