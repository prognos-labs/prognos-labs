package xyz.prognoslabs.app
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import xyz.prognoslabs.app.data.TradingState
import xyz.prognoslabs.app.data.tradingStateFor
import xyz.prognoslabs.app.model.HeaderWalletState
import xyz.prognoslabs.app.ui.headerWalletState
class V1176Test {
    private fun mainFile(p: String): String {
        val r = listOf(File("src/main"), File("app/src/main"), File("android-app/app/src/main"))
        return r.map { File(it, p) }.first { it.exists() }.readText()
    }
    @Test fun version() {
        assertEquals("1.1.77", BuildConfig.VERSION_NAME)
        assertEquals(87, BuildConfig.VERSION_CODE)
    }
    @Test fun unreachableKeepsLinkedIdentity() {
        // Daniel 2026-12-28: wallet linked card, header Connect,
        // referral Link wallet, balance unavailable. One failed
        // check erased the linked identity everywhere.
        val s = tradingStateFor(false, true, "0x216e95babd339a07ab020f448aea3911151677d9", true)
        assertTrue(s is TradingState.Unreachable)
        assertEquals("0x216e95babd339a07ab020f448aea3911151677d9",
            (s as TradingState.Unreachable).knownAddress)
        assertEquals(HeaderWalletState.ConnectedUnlinked, headerWalletState(s))
        val none = tradingStateFor(false, false, null, false)
        assertEquals(HeaderWalletState.Disconnected, headerWalletState(none))
    }
    @Test fun wiring() {
        val vm = mainFile("java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        assertTrue(vm.contains("fun retryTrading()"))
        assertTrue(vm.contains("refreshTrading(force = true)"))
        assertTrue(vm.contains("ReferralUiState.Error"))
        val screens = mainFile("java/xyz/prognoslabs/app/ui/Screens.kt")
        assertTrue(screens.contains("Wallet linked. Balance unavailable. Tap Try again below."))
        assertTrue(screens.contains("vm.retryTrading()"))
        val referral = mainFile("java/xyz/prognoslabs/app/ui/ReferralCard.kt")
        assertTrue(referral.contains("Referral unavailable. Check your connection."))
        val header = mainFile("java/xyz/prognoslabs/app/ui/WalletHeader.kt")
        assertTrue(header.contains("offlineLinked"))
        assertTrue(header.contains("\"Try again\""))
    }
}
