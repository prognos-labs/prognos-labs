package xyz.prognoslabs.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** v1.1.54: BTC and ETH price alerts. User set alerts plus the
 * automatic round level and big move alerts Daniel asked for, so a
 * person gets a notification even when they never set a threshold.
 * Everything lives in the existing prognos DataStore. */
enum class PriceAlertAsset(val symbol: String, val displayName: String, val roundStep: Double) {
    BTC("BTC", "Bitcoin", 5000.0),
    ETH("ETH", "Ethereum", 100.0);

    companion object {
        fun fromSymbol(symbol: String?): PriceAlertAsset? =
            entries.firstOrNull { it.symbol.equals(symbol, ignoreCase = true) }
    }
}

enum class PriceAlertDirection(val code: String, val label: String) {
    ABOVE("above", "Above"),
    BELOW("below", "Below");

    companion object {
        fun fromCode(code: String?): PriceAlertDirection =
            entries.firstOrNull { it.code == code } ?: ABOVE
    }
}

data class PriceAlert(
    val id: String = "",
    val asset: String = "BTC",
    val direction: String = PriceAlertDirection.ABOVE.code,
    val targetPrice: Double = 0.0,
    val enabled: Boolean = true,
    val createdAtMs: Long = 0L,
    val triggeredAtMs: Long? = null,
    val lastPrice: Double? = null
) {
    val assetEnum: PriceAlertAsset get() = PriceAlertAsset.fromSymbol(asset) ?: PriceAlertAsset.BTC
    val directionEnum: PriceAlertDirection get() = PriceAlertDirection.fromCode(direction)
}

object PriceAlertLogic {
    const val BIG_MOVE_PERCENT = 2.0

    /** A user alert fires once. The worker disables it when this is true. */
    fun isTriggered(alert: PriceAlert, price: Double): Boolean {
        if (!alert.enabled || price <= 0.0 || alert.targetPrice <= 0.0) return false
        return when (alert.directionEnum) {
            PriceAlertDirection.ABOVE -> price >= alert.targetPrice
            PriceAlertDirection.BELOW -> price <= alert.targetPrice
        }
    }

    /** The round level crossed between two checks, or null. Starting
     * exactly on a level does not count, so one level cannot fire
     * again on the next check. A jump over several levels reports the
     * nearest level to the new price, once. */
    fun crossedRoundLevel(asset: PriceAlertAsset, previous: Double, current: Double): Double? {
        if (previous <= 0.0 || current <= 0.0 || previous == current) return null
        val step = asset.roundStep
        return if (current > previous) {
            val level = floor(current / step) * step
            if (level > previous && level <= current) level else null
        } else {
            val level = ceil(current / step) * step
            if (level < previous && level >= current) level else null
        }
    }

    fun percentMove(previous: Double, current: Double): Double =
        if (previous <= 0.0) 0.0 else (current - previous) / previous * 100.0

    fun isBigMove(previous: Double, current: Double): Boolean =
        abs(percentMove(previous, current)) >= BIG_MOVE_PERCENT

    fun autoLevelKey(asset: PriceAlertAsset, level: Double, day: String): String =
        asset.symbol + ":level:" + level.toLong() + ":" + day

    fun autoMoveKey(asset: PriceAlertAsset, day: String): String =
        asset.symbol + ":move:" + day

    fun formatPrice(price: Double): String =
        "$" + String.format(Locale.US, "%,.2f", price)
}

class PriceAlertStore(private val context: Context) {
    private val alertsKey = stringPreferencesKey("price_alerts_json")
    private val autoNotifiedKey = stringSetPreferencesKey("price_alerts_auto_notified")
    private val gson = Gson()

    val alerts: Flow<List<PriceAlert>> = context.dataStore.data.map { prefs ->
        decode(prefs[alertsKey])
    }

    suspend fun alertsOnce(): List<PriceAlert> = alerts.first()

    suspend fun add(alert: PriceAlert) {
        update { it + alert }
    }

    suspend fun delete(id: String) {
        update { list -> list.filterNot { it.id == id } }
    }

    /** Rearm a triggered alert so it can fire once more. */
    suspend fun rearm(id: String) {
        update { list ->
            list.map {
                if (it.id == id) it.copy(enabled = true, triggeredAtMs = null) else it
            }
        }
    }

    suspend fun markTriggered(id: String, price: Double, atMs: Long) {
        update { list ->
            list.map {
                if (it.id == id) {
                    it.copy(enabled = false, triggeredAtMs = atMs, lastPrice = price)
                } else {
                    it
                }
            }
        }
    }

    private fun lastPriceKey(asset: PriceAlertAsset) =
        stringPreferencesKey("price_alerts_auto_last_" + asset.symbol.lowercase())

    suspend fun lastAutoPrice(asset: PriceAlertAsset): Double? =
        context.dataStore.data.first()[lastPriceKey(asset)]?.toDoubleOrNull()

    suspend fun setLastAutoPrice(asset: PriceAlertAsset, price: Double) {
        context.dataStore.edit { it[lastPriceKey(asset)] = price.toString() }
    }

    /** While alerts are off in Settings the baseline is cleared, so
     * turning them back on starts fresh instead of firing on an old price. */
    suspend fun clearAutoPrices() {
        context.dataStore.edit { prefs ->
            PriceAlertAsset.entries.forEach { prefs.remove(lastPriceKey(it)) }
        }
    }

    suspend fun autoNotifiedKeys(): Set<String> =
        context.dataStore.data.first()[autoNotifiedKey] ?: emptySet()

    /** Records one automatic notification and drops keys from other
     * days, which is what caps each level at once per day. */
    suspend fun recordAutoNotified(key: String, day: String) {
        context.dataStore.edit { prefs ->
            val kept = (prefs[autoNotifiedKey] ?: emptySet())
                .filter { it.endsWith(":" + day) }
                .toSet()
            prefs[autoNotifiedKey] = kept + key
        }
    }

    private suspend fun update(transform: (List<PriceAlert>) -> List<PriceAlert>) {
        context.dataStore.edit { prefs ->
            prefs[alertsKey] = gson.toJson(transform(decode(prefs[alertsKey])))
        }
    }

    private fun decode(json: String?): List<PriceAlert> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val type = object : TypeToken<List<PriceAlert>>() {}.type
            gson.fromJson<List<PriceAlert>>(json, type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }
}
