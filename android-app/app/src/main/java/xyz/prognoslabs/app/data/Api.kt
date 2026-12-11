package xyz.prognoslabs.app.data

import com.google.gson.GsonBuilder
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query
import xyz.prognoslabs.app.model.BookResponse
import xyz.prognoslabs.app.model.ChartResponse
import xyz.prognoslabs.app.model.LearningResponse
import xyz.prognoslabs.app.model.MarketDto
import xyz.prognoslabs.app.model.MarketsResponse
import xyz.prognoslabs.app.model.NewsResponse
import xyz.prognoslabs.app.model.SportsEventsResponse
import xyz.prognoslabs.app.model.SportsMarketsResponse
import xyz.prognoslabs.app.model.TickerResponse
import xyz.prognoslabs.app.model.WatchdogResponse

interface PrognosApi {
    @GET("api.php?action=ticker")
    suspend fun ticker(): TickerResponse

    @GET("api.php?action=markets")
    suspend fun markets(@Query("limit") limit: Int = 100): MarketsResponse

    @GET("api.php?action=market")
    suspend fun market(@Query("id") id: String): MarketDto

    @GET("api.php?action=sports_events")
    suspend fun sportsEvents(
        @Query("tag") tag: String,
        @Query("limit") limit: Int = 20
    ): SportsEventsResponse

    @GET("api.php?action=sports_markets")
    suspend fun sportsMarkets(
        @Query("event_id") eventId: String
    ): SportsMarketsResponse

    @GET("api.php?action=book")
    suspend fun book(
        @Query("token_id") tokenId: String,
        @Query("depth") depth: Int = 20
    ): BookResponse

    @GET("api.php?action=chart")
    suspend fun chart(@Query("market_id") marketId: String): ChartResponse

    @GET("api.php?action=news")
    suspend fun news(): NewsResponse

    @GET("api.php?action=watchdog")
    suspend fun watchdog(): WatchdogResponse

    @GET("api.php?action=learning")
    suspend fun learning(): LearningResponse

    @POST("api.php?action=record_forecasts")
    suspend fun recordForecasts(@Body body: Map<String, Any>): retrofit2.Response<okhttp3.ResponseBody>
}

fun createApi(): PrognosApi {
    val gson = GsonBuilder().setLenient().create()
    // v1.1.2: the old 20s connect / 30s read timeouts let one slow
    // call freeze a screen for half a minute. The server answers in
    // ~1s when healthy and ~7s for the markets list; 8s connect /
    // 10s read fails fast instead, and the cache covers the gap.
    // v1.1.52: the client comes from the shared pool in
    // HttpClients, with those timeouts and the certificate pins
    // carried over unchanged.
    val client = HttpClients.apiClient()
    return Retrofit.Builder()
        .baseUrl(AppConfig.TRADING_BASE_URL.substringBeforeLast("/") + "/")
        .client(client)
        .addConverterFactory(GsonConverterFactory.create(gson))
        .build()
        .create(PrognosApi::class.java)
}
