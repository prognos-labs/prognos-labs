package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.linkPageUrl

/** v1.1.65 high bugs: stale withdraw sign, referral ref on
 * Connect, logout clearing referral, money and basket. */
class V1164BugFixTest {
    private fun source(path: String): String {
        val roots = listOf(
            File("src/main/java/xyz/prognoslabs/app"),
            File("app/src/main/java/xyz/prognoslabs/app"),
            File("android-app/app/src/main/java/xyz/prognoslabs/app")
        )
        val f = roots.map { File(it, path) }.firstOrNull { it.exists() }
        assertTrue("source $path", f != null)
        return f!!.readText()
    }

    @Test fun versionIs1164() {
        assertEquals("1.1.68", BuildConfig.VERSION_NAME)
        assertEquals(78, BuildConfig.VERSION_CODE)
    }

    @Test fun withdrawReviewDropsStaleSign() {
        val vm = source("ui/AppViewModel.kt")
        val review = vm.substringAfter("fun requestWithdrawReview")
            .substringBefore("fun clearWithdrawReview")
        // New request clears old sign data before it runs.
        assertTrue(review.contains("signReply = null, serverMoveAmount = null, withdrawReviewReady = false"))
        // A failed request clears it too, never leaves it signable.
        val error = review.substringAfter("is ApiResult.Error")
        assertTrue(error.contains("signReply = null"))
        assertTrue(error.contains("withdrawReviewReady = false"))
        // Amount or chain change clears it from the screen.
        val flows = source("ui/MoneyFlows.kt")
        assertEquals(2, flows.split("vm.clearWithdrawReview()").size - 1)
    }

    @Test fun connectCarriesReferralRef() {
        val vm = source("ui/AppViewModel.kt")
        val connect = vm.substringAfter("fun requestWalletConnect")
            .substringBefore("fun continueAfterLink")
        assertTrue(connect.contains("referralRefStore.ref.first()"))
        assertTrue(connect.contains("linkPageUrl(nonce, referralRef)"))
        // The dead store nothing writes is no longer read.
        assertFalse(vm.contains("tokens.referralCode"))
        assertTrue(linkPageUrl("abc", "REF123").contains("&ref=REF123"))
    }

    @Test fun logoutClearsReferralMoneyBasket() {
        val vm = source("ui/AppViewModel.kt")
        val out = vm.substringAfter("fun logOut()")
            .substringBefore("Change password")
        assertTrue(out.contains("_referral.value = ReferralUiState.NotLinked"))
        assertTrue(out.contains("_money.value = MoneyFlowState()"))
        assertTrue(out.contains("_moneyScreen.value = null"))
        assertTrue(out.contains("_sportsBasket.value = emptyList()"))
        assertTrue(out.contains("pendingBasketAmount = null"))
        assertTrue(out.contains("pendingMoveRetry = null"))
    }
}
