package xyz.prognoslabs.app.data

import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * The one HTTP client for prognoslabs.xyz (v1.1.52).
 *
 * Before this, the market client, the trading client, and the
 * cloud speech client each kept their own connection pool, so a
 * connection warmed by one could not serve another and the first
 * voice turn after idle paid DNS, TCP, and TLS inside the wait
 * the user feels. Now every client derives from [shared] through
 * newBuilder, which keeps the same connection pool and dispatcher
 * while each caller keeps its own timeouts. The certificate pins
 * are the same two Let's Encrypt roots as before, from
 * [CertificatePins].
 *
 * Timeouts: the shared base connects in 5 seconds. Speech calls
 * read for 12 seconds (the server budget is 7 seconds plus upload
 * time) and write for 10. The market and trading clients keep
 * their established 8 second connect and 10 second read and
 * write, unchanged from the clients they replace.
 */
object HttpClients {

    const val CONNECT_TIMEOUT_MS = 5_000
    const val ASR_READ_TIMEOUT_MS = 12_000
    const val ASR_WRITE_TIMEOUT_MS = 10_000

    // The market and trading clients' established timeouts (v1.1.2).
    const val API_CONNECT_TIMEOUT_MS = 8_000
    const val API_READ_TIMEOUT_MS = 10_000
    const val API_WRITE_TIMEOUT_MS = 10_000

    private val pool = ConnectionPool(5, 5, TimeUnit.MINUTES)
    private val dispatcher = Dispatcher()

    /** The shared base client. Derive per-purpose clients from it
     * with newBuilder; never build a second pool. */
    val shared: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(pool)
        .dispatcher(dispatcher)
        .connectTimeout(CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .readTimeout(API_READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .writeTimeout(ASR_WRITE_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .certificatePinner(CertificatePins.pinner())
        .build()

    /** Client for cloud speech calls: the shared pool with the
     * speech read and write limits. */
    fun asrClient(): OkHttpClient = shared.newBuilder()
        .readTimeout(ASR_READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .writeTimeout(ASR_WRITE_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .build()

    /** Client for the market and trading APIs: the shared pool
     * with their established timeouts carried over unchanged. */
    fun apiClient(): OkHttpClient = shared.newBuilder()
        .connectTimeout(API_CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .readTimeout(API_READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .writeTimeout(API_WRITE_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .build()
}
