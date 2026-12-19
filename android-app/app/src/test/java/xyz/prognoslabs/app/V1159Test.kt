package xyz.prognoslabs.app

import java.io.File
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.TransferDirection
import xyz.prognoslabs.app.data.WITHDRAW_VERIFYING_CONTRACT
import xyz.prognoslabs.app.data.buildTransferBody
import xyz.prognoslabs.app.data.transferBalancesFromJson
import xyz.prognoslabs.app.data.transferOutcomeFromJson
import xyz.prognoslabs.app.data.usdtTo18
import xyz.prognoslabs.app.data.withdrawSignDataError
import xyz.prognoslabs.app.data.withdrawSignFromJson
import xyz.prognoslabs.app.model.HeaderWalletState
import xyz.prognoslabs.app.model.MoveKeyOutcome
import xyz.prognoslabs.app.model.WithdrawGuard
import xyz.prognoslabs.app.model.basketMinimumTotalUsdt
import xyz.prognoslabs.app.model.basketPlaceLabel
import xyz.prognoslabs.app.model.basketSlipAmountError
import xyz.prognoslabs.app.model.basketSlipPlaceReady
import xyz.prognoslabs.app.model.basketSlipQuoteFresh
import xyz.prognoslabs.app.model.basketTotalWinningUsdt
import xyz.prognoslabs.app.model.basketSplitAmounts
import xyz.prognoslabs.app.model.headerAudit
import xyz.prognoslabs.app.model.headerChipLabel
import xyz.prognoslabs.app.model.moveKeyOutcome
import xyz.prognoslabs.app.model.moveReviewRows
import xyz.prognoslabs.app.model.serverMoveAmount
import xyz.prognoslabs.app.model.shortWalletAddress
import xyz.prognoslabs.app.model.splitStakeCents
import xyz.prognoslabs.app.model.stakeTotalCents
import xyz.prognoslabs.app.model.withdrawBalanceLine
import xyz.prognoslabs.app.model.withdrawGuard
import xyz.prognoslabs.app.model.withdrawMoveAmount
import xyz.prognoslabs.app.model.withdrawMoveButtonText
import xyz.prognoslabs.app.model.withdrawOverTotalText

class V1159Test {
    private fun bd(s: String) = BigDecimal(s)
    private fun source(path: String): String {
        val roots = listOf(File("src/main/java/xyz/prognoslabs/app"), File("app/src/main/java/xyz/prognoslabs/app"), File("android-app/app/src/main/java/xyz/prognoslabs/app"))
        val f = roots.map { File(it, path) }.firstOrNull { it.exists() }
        assertTrue("source $path", f != null)
        return f!!.readText()
    }

    @Test fun totalStakeSplitsSumToEnteredTotal() {
        assertEquals(listOf(334L, 333L, 333L), splitStakeCents(1000L, 3))
        assertEquals(1000L, splitStakeCents(1000L, 3).sum())
        assertEquals(listOf(bd("3.34"), bd("3.33"), bd("3.33")), basketSplitAmounts("10", 3))
        assertEquals("Place 3 trades 10 USDT", basketPlaceLabel(3, bd("10")))
        assertEquals(1000L, stakeTotalCents("10.00"))
        assertNull(stakeTotalCents("10.001"))
    }

    @Test fun lowPriceThreePicksStakeNinePasses() {
        val minimums = listOf(bd("3"), bd("3"), bd("3"))
        assertNull(basketSlipAmountError("9", minimums, bd("100")))
        assertTrue(basketSlipPlaceReady(listOf(bd("6"), bd("6"), bd("6")), null))
    }

    @Test fun minimumTotalUsesExactSplitMinimum() {
        val minimums = listOf(bd("3"), bd("5.94"), bd("3"))
        assertEquals(bd("17.82"), basketMinimumTotalUsdt(minimums))
        assertEquals("Min total 17.82 USDT", basketSlipAmountError("10", minimums, bd("100")))
        assertFalse(basketSlipPlaceReady(listOf(bd("6"), bd("9"), bd("6")), "Min total 17.82 USDT"))
    }

    @Test fun thinPickBlocksTotalWinningAndPlace() {
        assertNull(basketTotalWinningUsdt(listOf(bd("6"), null, bd("6"))))
        assertFalse(basketSlipPlaceReady(listOf(bd("6"), null, bd("6")), null))
        assertEquals(bd("18"), basketTotalWinningUsdt(listOf(bd("6"), bd("6"), bd("6"))))
    }

    @Test fun singlePickStakeEqualsPickStake() {
        assertEquals(listOf(bd("10.00")), basketSplitAmounts("10", 1))
        assertEquals("Place 1 trade 10 USDT", basketPlaceLabel(1, bd("10")))
    }

    @Test fun quoteExpiresAtFifteenSeconds() {
        assertTrue(basketSlipQuoteFresh(1000L, 1000L + 14999L))
        assertFalse(basketSlipQuoteFresh(1000L, 1000L + 15000L))
    }

    @Test fun placementQuotesEverySplitFirst() {
        val vm = source("ui/AppViewModel.kt")
        assertTrue(vm.contains("basketSplitAmounts"))
        assertTrue(vm.contains("requestWalletConnect"))
        val sports = source("ui/SportsTrade.kt")
        assertFalse(sports.contains("Stake per pick"))
        assertFalse(sports.contains("Gross"))
        assertTrue(sports.contains("Total winning"))
    }

    @Test fun connectFlowSourceCoversLinkSetupAndRetry() {
        val vm = source("ui/AppViewModel.kt")
        listOf("requestWalletConnect", "pendingLinkNonce", "registerStatus", "registerMessage", "setupNeeded", "Wallet linked", "Sign the setup message").forEach {
            assertTrue(it, vm.contains(it))
        }
        val api = source("data/TradingApi.kt")
        listOf("register_status", "register_message", "register_submit", "session_status", "clearTradingSession").forEach {
            assertTrue(it, api.contains(it))
        }
        val header = source("ui/WalletHeader.kt")
        assertTrue(header.contains("Connect wallet"))
        assertTrue(header.contains("Link wallet"))
    }

    @Test fun referralSourceCoversEntryCopyShareStats() {
        val screens = source("ui/Screens.kt")
        assertTrue(screens.contains("Text(\"Referral\""))
        assertTrue(screens.contains("requestWalletConnect(\"referral\")"))
        val card = source("ui/ReferralCard.kt")
        assertTrue(card.contains("Referral link copied"))
        assertTrue(card.contains("no cash value"))
        assertTrue(card.contains("shareReferralLink"))
        val api = source("data/TradingApi.kt")
        listOf("clicks", "registered", "joined", "traded", "referred_volume", "referral_points", "recent").forEach {
            assertTrue(it, api.contains(it))
        }
    }

    @Test fun headerAuditAllWidthsAndStates() {
        for (width in listOf(320, 360, 390, 430)) {
            for (state in HeaderWalletState.values()) {
                val audit = headerAudit(width, state)
                assertEquals("overflow $width $state", 0, audit.overflowDp)
                assertEquals("clipped $width $state", 0, audit.clippedCount)
                assertEquals("small $width $state", 0, audit.smallTargetCount)
            }
        }
        assertEquals("Connect wallet", headerChipLabel(HeaderWalletState.Disconnected, null, null))
        assertTrue(headerChipLabel(HeaderWalletState.ConnectedUnlinked, "0x1234567890abcdef1234567890abcdef12345678", null).contains("Link wallet"))
        assertEquals("0x1234\u20265678", shortWalletAddress("0x1234567890abcdef1234567890abcdef12345678"))
    }

    @Test fun walletMenuOrderAndTargetsSource() {
        val header = source("ui/WalletHeader.kt")
        val order = listOf("Trading balance", "Vault balance", "Referral", "Deposit", "Withdraw", "Move USDT", "Disconnect")
        var at = -1
        order.forEach { label ->
            val next = header.indexOf(label, at + 1)
            assertTrue(label, next > at)
            at = next
        }
        assertTrue(header.contains("44.dp"))
        assertTrue(header.contains("BackHandler"))
    }

    @Test fun withdrawGuardMoveAmounts() {
        assertEquals("Vault \$0.00 \u00b7 Trading \$4.00", withdrawBalanceLine(bd("0"), bd("4")))
        assertEquals(bd("4"), withdrawMoveAmount(bd("4"), bd("0")))
        assertEquals("Move 4 USDT to Vault", withdrawMoveButtonText(bd("4")))
        assertEquals(bd("2.75"), withdrawMoveAmount(bd("4"), bd("1.25")))
        assertNull(withdrawMoveAmount(bd("4"), bd("4")))
        assertTrue(withdrawGuard(bd("4"), bd("4"), bd("0")) is WithdrawGuard.Covered)
        assertTrue(withdrawGuard(bd("4"), bd("0"), bd("4")) is WithdrawGuard.MoveToVault)
        assertTrue(withdrawGuard(bd("5"), bd("0"), bd("4")) is WithdrawGuard.OverTotal)
        assertEquals("You can withdraw up to \$4 right now.", withdrawOverTotalText(bd("4")))
        assertTrue(withdrawGuard(bd("4.000001"), bd("0"), bd("4")) is WithdrawGuard.OverTotal)
        assertEquals(bd("2.750001"), withdrawMoveAmount(bd("4.0000001"), bd("1.25")))
        assertTrue(withdrawGuard(bd("4"), null, null) is WithdrawGuard.Unknown)
    }

    @Test fun moveKeyAndServerAmountRules() {
        assertEquals(bd("4"), serverMoveAmount("transfer_to_vault", bd("4")))
        assertNull(serverMoveAmount("other", bd("4")))
        assertEquals(MoveKeyOutcome.KeepKey, moveKeyOutcome(null, processing = true))
        assertEquals(MoveKeyOutcome.KeepKey, moveKeyOutcome(500, processing = false))
        assertEquals(MoveKeyOutcome.ClearKey, moveKeyOutcome(400, processing = false))
        assertEquals(MoveKeyOutcome.ClearKey, moveKeyOutcome(409, processing = false))
        val rows = moveReviewRows(TransferDirection.ToVault, bd("4"))
        assertTrue(rows.any { it.first == "From" })
        assertTrue(rows.any { it.first == "To" })
        val body = buildTransferBody("0xabc", "sess", bd("4"), "key-1", TransferDirection.ToVault)
        assertTrue(body.toString().contains("key-1"))
        assertTrue(body.toString().contains("SPOT"))
    }

    @Test fun transferBalanceNullReverseRead() {
        val parsed = transferBalancesFromJson("{\"trading_balance\":\"4\",\"vault_balance\":\"0\",\"transferable_to_vault_amount\":null}")
        assertEquals(bd("4"), parsed.trading)
        assertNull(parsed.transferableToVault)
        val outcome = transferOutcomeFromJson("{\"ok\":true,\"status\":\"processing\"}")
        assertTrue(outcome.processing)
    }

    @Test fun withdrawSignPinAllChains() {
        val wallet = "0x1111111111111111111111111111111111111111"
        for (chain in listOf(56, 1, 42161)) {
            val json = "{\"ok\":true,\"chain_id\":$chain,\"verifying_contract\":\"$WITHDRAW_VERIFYING_CONTRACT\",\"contract_address\":\"0x2222222222222222222222222222222222222222\",\"receiver\":\"$wallet\",\"amount\":\"4000000000000000000\"}"
            val reply = withdrawSignFromJson(json)
            assertNull("chain $chain", withdrawSignDataError(reply, chain, wallet, bd("4")))
        }
        assertEquals("4000000000000000000", usdtTo18(bd("4")))
    }

    @Test fun withdrawSignRefusals() {
        val wallet = "0x1111111111111111111111111111111111111111"
        fun reply(chain: Int, vc: String, receiver: String, amount: String) = withdrawSignFromJson(
            "{\"ok\":true,\"chain_id\":$chain,\"verifying_contract\":\"$vc\",\"receiver\":\"$receiver\",\"amount\":\"$amount\"}"
        )
        assertTrue(withdrawSignDataError(reply(137, WITHDRAW_VERIFYING_CONTRACT, wallet, "4000000000000000000"), 56, wallet, bd("4")) != null)
        assertTrue(withdrawSignDataError(reply(56, "0x3333333333333333333333333333333333333333", wallet, "4000000000000000000"), 56, wallet, bd("4")) != null)
        assertTrue(withdrawSignDataError(reply(56, WITHDRAW_VERIFYING_CONTRACT, "0x4444444444444444444444444444444444444444", "4000000000000000000"), 56, wallet, bd("4")) != null)
        assertTrue(withdrawSignDataError(reply(56, WITHDRAW_VERIFYING_CONTRACT, wallet, "4000000"), 56, wallet, bd("4")) != null)
        val guard = withdrawSignFromJson("{\"ok\":false,\"action\":\"transfer_to_vault\",\"move_amount\":\"4\",\"vault_balance\":\"0\",\"trading_balance\":\"4\",\"error\":\"Move 4 USDT to your Vault to withdraw\"}")
        assertEquals("transfer_to_vault", guard.action)
        assertEquals(bd("4"), guard.moveAmount)
    }

    @Test fun moneyScreensSource() {
        val money = source("ui/MoneyFlows.kt")
        listOf("Withdrawals come from your Vault.", "To Vault", "To trading", "Check move", "Move USDT").forEach {
            assertTrue(it, money.contains(it))
        }
        val vm = source("ui/AppViewModel.kt")
        assertTrue(vm.contains("refreshTrading(force = true)"))
        assertTrue(vm.contains("clearMoveIntent"))
    }
}
