package xyz.prognoslabs.app

import com.google.gson.Gson
import com.google.gson.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import xyz.prognoslabs.app.data.balancesFromJson

class V1147Test {

    private val gson = Gson()

    private fun json(text: String): JsonObject = gson.fromJson(text, JsonObject::class.java)

    @Test fun balancesReadTradingAndVault() {
        val b = balancesFromJson(json("""{"code":0,"data":{"available":"5","vault_balance":"5","spot_usdt_balance":"0","trading_balance":"0"}}"""))
        assertEquals(0.0, b.trading!!, 0.0)
        assertEquals(5.0, b.vault!!, 0.0)
    }

    @Test fun balancesFallBackToSpotAndAvailable() {
        val b = balancesFromJson(json("""{"data":{"available":7.5,"spot_usdt_balance":"2.5"}}"""))
        assertEquals(2.5, b.trading!!, 0.0)
        assertEquals(7.5, b.vault!!, 0.0)
    }

    @Test fun balancesNullWhenReplyLacksFigures() {
        val b = balancesFromJson(json("""{"something_else":1}"""))
        assertNull(b.trading)
        assertNull(b.vault)
        val none = balancesFromJson(null)
        assertNull(none.trading)
        assertNull(none.vault)
    }

    @Test fun balancesReadRootLevelFigures() {
        val b = balancesFromJson(json("""{"trading_balance":"3.25","vault_balance":"9"}"""))
        assertEquals(3.25, b.trading!!, 0.0)
        assertEquals(9.0, b.vault!!, 0.0)
    }

    @Test fun balancesTradingNullWhenOnlyVaultPresent() {
        val b = balancesFromJson(json("""{"data":{"available":"5","vault_balance":"5"}}"""))
        assertNull(b.trading)
        assertEquals(5.0, b.vault!!, 0.0)
    }

    @Test fun balancesRootTradingFillsWrapperGap() {
        val b = balancesFromJson(json("""{"trading_balance":"1.5","data":{"vault_balance":"4"}}"""))
        assertEquals(1.5, b.trading!!, 0.0)
        assertEquals(4.0, b.vault!!, 0.0)
    }

    @Test fun versionIs1147() {
        assertEquals(59, BuildConfig.VERSION_CODE)
        assertEquals("1.1.49", BuildConfig.VERSION_NAME)
    }
}
