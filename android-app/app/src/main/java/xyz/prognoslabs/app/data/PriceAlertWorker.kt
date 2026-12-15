package xyz.prognoslabs.app.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import xyz.prognoslabs.app.MainActivity
import xyz.prognoslabs.app.R

/** v1.1.54: checks BTC and ETH every 15 minutes, the shortest period
 * WorkManager allows, and only with a network connection. Prices come
 * from api.php?action=ticker through the existing PrognosApi. */
object PriceAlertScheduler {
    const val UNIQUE_WORK_NAME = "prognos_price_alerts"
    const val CHECK_INTERVAL_MINUTES = 15L

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<PriceAlertWorker>(
            CHECK_INTERVAL_MINUTES,
            TimeUnit.MINUTES
        )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        try {
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
        } catch (e: IllegalStateException) {
            // WorkManager is not initialised in some test runtimes.
            // Scheduling is retried on the next app launch.
        }
    }
}

class PriceAlertWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val store = PriceAlertStore(context)
        try {
            // The Settings price alerts toggle gates everything here,
            // user set alerts and automatic alerts alike.
            if (!AlertsStore(context).enabled.first()) {
                store.clearAutoPrices()
                return Result.success()
            }
            val prices = createApi().ticker().assets.orEmpty()
                .mapNotNull { asset ->
                    val symbol = asset.asset?.uppercase() ?: return@mapNotNull null
                    val price = asset.price ?: return@mapNotNull null
                    if (price > 0.0) symbol to price else null
                }
                .toMap()
            if (prices.isEmpty()) return Result.retry()

            val nowMs = System.currentTimeMillis()
            store.alertsOnce()
                .filter { it.enabled }
                .forEach { alert ->
                    val price = prices[alert.assetEnum.symbol] ?: return@forEach
                    if (PriceAlertLogic.isTriggered(alert, price) &&
                        notifyUserAlert(context, alert, price)
                    ) {
                        // Trigger once, then disabled until rearmed. If
                        // notifications are not allowed yet, the alert
                        // stays armed instead of being silently consumed.
                        store.markTriggered(alert.id, price, nowMs)
                    }
                }

            checkAutomaticAlerts(context, store, prices)
            return Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Result.retry()
        }
    }

    /** Automatic alerts need no setup. Crossing a round level, or
     * moving 2 percent since the last check, sends one notification.
     * Each level and each big move is capped at once per day, and the
     * first check only sets the baseline, so there is no spam. */
    private suspend fun checkAutomaticAlerts(
        context: Context,
        store: PriceAlertStore,
        prices: Map<String, Double>
    ) {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        PriceAlertAsset.entries.forEach { asset ->
            val price = prices[asset.symbol] ?: return@forEach
            val previous = store.lastAutoPrice(asset)
            if (previous != null && previous > 0.0) {
                val notified = store.autoNotifiedKeys()
                val level = PriceAlertLogic.crossedRoundLevel(asset, previous, price)
                if (level != null) {
                    val key = PriceAlertLogic.autoLevelKey(asset, level, day)
                    if (key !in notified && notifyRoundLevel(context, asset, level, price)) {
                        store.recordAutoNotified(key, day)
                    }
                } else if (PriceAlertLogic.isBigMove(previous, price)) {
                    val key = PriceAlertLogic.autoMoveKey(asset, day)
                    val move = PriceAlertLogic.percentMove(previous, price)
                    if (key !in notified && notifyBigMove(context, asset, move, price)) {
                        store.recordAutoNotified(key, day)
                    }
                }
            }
            store.setLastAutoPrice(asset, price)
        }
    }

    private fun notifyUserAlert(context: Context, alert: PriceAlert, price: Double): Boolean {
        val asset = alert.assetEnum
        val where = if (alert.directionEnum == PriceAlertDirection.ABOVE) "above" else "below"
        val title = asset.displayName + " price alert"
        val body = asset.displayName + " is " + where + " your " +
            PriceAlertLogic.formatPrice(alert.targetPrice) + " alert. It is now " +
            PriceAlertLogic.formatPrice(price) + " on Prognos Labs."
        return post(context, ("user:" + alert.id).hashCode(), title, body)
    }

    private fun notifyRoundLevel(
        context: Context,
        asset: PriceAlertAsset,
        level: Double,
        price: Double
    ): Boolean {
        val where = if (price >= level) "above" else "below"
        val title = asset.displayName + " is " + where + " " +
            PriceAlertLogic.formatPrice(level)
        val body = asset.displayName + " is now " +
            PriceAlertLogic.formatPrice(price) + " on Prognos Labs."
        val id = (asset.symbol + ":level:" + level.toLong()).hashCode()
        return post(context, id, title, body)
    }

    private fun notifyBigMove(
        context: Context,
        asset: PriceAlertAsset,
        movePercent: Double,
        price: Double
    ): Boolean {
        val way = if (movePercent >= 0.0) "up" else "down"
        val shown = String.format(Locale.US, "%.1f", abs(movePercent))
        val title = asset.displayName + " is " + way + " " + shown + " percent"
        val body = asset.displayName + " is now " +
            PriceAlertLogic.formatPrice(price) + " on Prognos Labs."
        return post(context, (asset.symbol + ":move").hashCode(), title, body)
    }

    private fun post(context: Context, id: Int, title: String, body: String): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return false
        }
        val manager = context.getSystemService(NotificationManager::class.java)
            ?: return false
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Price alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Prognos Labs price alerts for Bitcoin and Ethereum."
            }
        )
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pending = PendingIntent.getActivity(
            context,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(id, notification)
            true
        } catch (e: SecurityException) {
            false
        }
    }

    companion object {
        const val CHANNEL_ID = "price_alerts"
    }
}
