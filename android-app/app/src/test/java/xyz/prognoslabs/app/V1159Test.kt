package xyz.prognoslabs.app

import com.google.gson.JsonParser
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.TransferDirection
import xyz.prognoslabs.app.data.WITHDRAW_VERIFYING_CONTRACT
import xyz.prognoslabs.app.data.WithdrawSignReply
import xyz.prognoslabs.app.data.buildTransferBody
import xyz.prognoslabs.app.data.transferBalancesFromJson
import xyz.prognoslabs.app.data.transferOutcomeFromJson
import xyz.prognoslabs.app.data.usdtTo18
import xyz.prognoslabs.app.data.withdrawSignDataError
import xyz.prognoslabs.app.data.withdrawSignFromJson
import xyz.prognoslabs.app.model.BasketQuoteBlock
import xyz.prognoslabs.app.model.HeaderWalletState
import xyz.prognoslabs.app.model.MoveKeyOutcome
import xyz.prognoslabs.app.model.WithdrawGuard
import xyz.prognoslabs.app.model.basketFirstQuoteBlockIndex
import xyz.prognoslabs.app.model.basketMinimumTotalUsdt
import xyz.prognoslabs.app.model.basketPlaceLabel
import xyz.prognoslabs.app.model.basketSlipAmountError
import xyz.prognoslabs.app.model.basketSlipPlaceReady
import xyz.prognoslabs.app.model.basketSlipQuoteFillable
import xyz.prognoslabs.app.model.basketSlipQuoteFresh
import xyz.prognoslabs.app.model.basketSlipWinUsdt
import xyz.prognoslabs.app.model.basketSplitAmounts
import xyz.prognoslabs.app.model.basketTotalWinningUsdt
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

    @Test fun totalStakeSplitsSumToEnteredTotal() {
        assertEquals(listOf(334L, 333L, 333L), splitStakeCents(1000L, 3))
        assertEquals(1000L, splitStakeCents(1000L, 3).sum())
        assertEquals(listOf(3.34, 3.33, 3.33), basketSplitAmounts("10", 3))
        assertEquals(10.0, basketSplitAmounts("10", 3).sum(), 0.0001)
        assertEquals("Place 3 trades 10 USDT", basketPlaceLabel(3, 10.0))
        assertEquals(1000L, stakeTotalCents("10.00"))
        assertNull(stakeTotalCents("10.001"))
    }

    @Test fun lowPriceThreePicksStakeNinePasses() {
        assertNull(basketSlipAmountError("9", listOf(3.0, 3.0, 3.0), 100.0))
        assertTrue(basketSlipPlaceReady(listOf(6.0, 6.0, 6.0), null))
    }

    @Test fun minimumTotalUsesExactSplitMinimum() {
        assertEquals(17.82, basketMinimumTotalUsdt(listOf(3.0, 5.94, 3.0)), 0.0001)
        assertEquals("Min total 17.82 USDT", basketSlipAmountError("10", listOf(3.0, 5.94, 3.0), 100.0))
        assertFalse(basketSlipPlaceReady(listOf(6.0, 9.0, 6.0), "Min total 17.82 USDT"))
    }

    @Test fun thinPickBlocksTotalWinningAndPlace() {
        assertNull(basketSlipWinUsdt(6.0, false, true))
        assertNull(basketTotalWinningUsdt(listOf(6.0, null, 6.0)))
        assertFalse(basketSlipPlaceReady(listOf(6.0, null, 6.0), null))
        assertEquals(18.0, basketTotalWinningUsdt(listOf(6.0, 6.0, 6.0))!!, 0.0001)
        assertFalse(basketSlipQuoteFillable(false, 3.33, 6.0, 3.33, 3.33))
        assertTrue(basketSlipQuoteFillable(true, 3.33, 6.0, 3.34, 3.33))
        assertFalse(basketSlipQuoteFillable(true, 3.33, 3.33, 3.33, 3.33))
    }

    @Test fun singlePickStakeEqualsPickStake() {
        assertEquals(listOf(10.0), basketSplitAmounts("10", 1))
        assertEquals("Place 1 trade 10 USDT", basketPlaceLabel(1, 10.0))
    }

    @Test fun quoteExpiresAtFifteenSeconds() {
        assertTrue(basketSlipQuoteFresh(1000L, 1000L + 14999L))
        assertFalse(basketSlipQuoteFresh(1000L, 1000L + 15000L))
        assertNull(basketSlipWinUsdt(6.0, true, false))
    }

    @Test fun oneBlockedQuotePlacesNothing() {
        assertEquals(1, basketFirstQuoteBlockIndex(listOf(null, BasketQuoteBlock.QUOTE_FAILED, null)))
        assertEquals(-1, basketFirstQuoteBlockIndex(listOf(null, null)))
        val vm = source("ui/AppViewModel.kt")
        assertTrue(vm.contains("basketSplitAmounts"))
        assertTrue(vm.contains("requestWalletConnect"))
        val sports = source("ui/SportsTrade.kt")
        assertFalse(sports.contains("Stake per pick"))
        assertFalse(sports.contains("Gross"))
        assertTrue(sports.contains("Total winning"))
        assertTrue(sports.contains("Unavailable"))
    }

    @Test fun connectFlowSourceCoversLinkSetupAndRetry() {
        val vm = source("ui/AppViewModel.kt")
        listOf("requestWalletConnect", "pendingLinkNonce", "registerStatus", "registerMessage", "setupNeeded", "Wallet linked", "Sign the setup message").forEach { assertTrue(it, vm.contains(it)) }
        val api = source("data/TradingApi.kt")
        listOf("register_status", "register_message", "register_submit", "session_status", "clearTradingSession").forEach { assertTrue(it, api.contains(it)) }
        val header = source("ui/WalletHeader.kt")
        assertTrue(header.contains("Connect"))
        assertTrue(header.contains("Link wallet"))
    }

    @Test fun referralSourceCoversEntryCopyShareStats() {
        assertTrue(source("ui/Screens.kt").contains("Referral"))
        val card = source("ui/ReferralCard.kt")
        assertTrue(card.contains("\"Copied\""))
        assertFalse(card.contains("no cash value"))
        assertTrue(card.contains("shareReferralLink"))
        val api = source("data/TradingApi.kt")
        listOf("clicks", "registered", "joined", "traded", "referred_volume", "referral_points", "recent").forEach { assertTrue(it, api.contains(it)) }
    }

    @Test fun headerAuditAllWidthsAndStates() {
        for (width in listOf(320, 360, 390, 430)) {
            for (state in HeaderWalletState.values()) {
                val audit = headerAudit(width, state)
                assertEquals("$width $state overflow", 0, audit.overflowDp)
                assertEquals("$width $state clipped", 0, audit.clipped)
                assertEquals("$width $state small", 0, audit.smallTargets)
            }
        }
        assertEquals("Connect", headerChipLabel(HeaderWalletState.Disconnected, null, null))
        assertEquals("Link wallet", headerChipLabel(HeaderWalletState.ConnectedUnlinked, "0x1234567890abcdef1234567890abcdef12345678", null))
        assertEquals("0x1234\u20265678", shortWalletAddress("0x1234567890abcdef1234567890abcdef12345678"))
        assertTrue(headerChipLabel(HeaderWalletState.Linked, "0x1234567890abcdef1234567890abcdef12345678", "4.00").contains("0x1234"))
    }

    @Test fun walletMenuOrderAndTargetsSource() {
        val header = source("ui/WalletHeader.kt").substringAfter("WalletMenu")
        val order = listOf("Trading balance", "Vault balance", "Referral", "Deposit", "Withdraw", "Move USDT", "Disconnect")
        var at = -1
        for (word in order) {
            val next = header.indexOf(word, at + 1)
            assertTrue(word, next > at)
            at = next
        }
        // D3: bottom sheet, never a dropdown covering money.
        // Every menu control keeps a 48dp minimum target.
        assertTrue(header.contains("bottom sheet"))
        assertTrue(header.contains("heightIn(min = 48.dp)"))
        assertFalse(header.contains("DropdownMenu"))
    }

    @Test fun withdrawGuardMoveAmounts() {
        assertEquals("Vault \u00240.00 \u00b7 Trading \u00244.00", withdrawBalanceLine(0.0, 4.0))
        assertEquals("4", withdrawMoveAmount("4", 0.0))
        assertEquals("Move 4 USDT to Vault", withdrawMoveButtonText("4"))
        assertEquals("2.75", withdrawMoveAmount("4", 1.25))
        assertNull(withdrawMoveAmount("4", 5.0))
        assertTrue(withdrawGuard("4", 0.0, 4.0) is WithdrawGuard.MoveToVault)
        assertTrue(withdrawGuard("4", 5.0, 0.0) is WithdrawGuard.Covered)
        assertTrue(withdrawGuard("5", 1.0, 3.0) is WithdrawGuard.OverTotal)
        assertTrue(withdrawGuard("4", null, null) is WithdrawGuard.Unknown)
        assertEquals("You can withdraw up to \u00244 right now.", withdrawOverTotalText("4"))
        assertTrue(withdrawGuard("4.000001", 0.0, 4.0) is WithdrawGuard.OverTotal)
        assertEquals("2.750001", withdrawMoveAmount("4.0000001", 1.25))
    }

    @Test fun moveKeyAndServerAmountRules() {
        assertEquals("4", serverMoveAmount("transfer_to_vault", "4"))
        assertNull(serverMoveAmount("other", "4"))
        assertEquals(MoveKeyOutcome.KeepKey, moveKeyOutcome(null, true, false))
        assertEquals(MoveKeyOutcome.KeepKey, moveKeyOutcome(500, false, false))
        assertEquals(MoveKeyOutcome.ClearKey, moveKeyOutcome(400, false, false))
        assertEquals(MoveKeyOutcome.ClearKey, moveKeyOutcome(409, false, false))
        assertEquals("Trading" to "Vault", moveReviewRows(TransferDirection.ToVault)); assertEquals("Vault" to "Trading", moveReviewRows(TransferDirection.ToTrading))
    }

    @Test fun transferBodyAndBalances() {
        val body = buildTransferBody("0xabc", "sess", "4", "key-1", TransferDirection.ToVault)
        assertEquals("0xabc", body["address"])
        assertEquals("4", body["amount"])
        assertEquals("key-1", body["idempotency_key"])
        assertEquals("SPOT_TO_PERPETUAL", body["direction"])
        val parsed = transferBalancesFromJson(JsonParser.parseString("{\"data\":{\"trading_balance\":\"4\",\"vault_balance\":\"0\",\"transferable_to_vault_amount\":null}}").asJsonObject)
        assertEquals(4.0, parsed.trading!!, 0.0001)
        assertEquals(0.0, parsed.vault!!, 0.0001)
        assertNull(parsed.transferableToVault)
        val outcome = transferOutcomeFromJson(JsonParser.parseString("{\"ok\":true,\"status\":\"processing\"}").asJsonObject)
        assertTrue(outcome.processing)
        assertFalse(outcome.ok)
    }

    private fun reply(chain: Int, verifying: String, receiver: String, amount18: String) = WithdrawSignReply(
        ok = true, chainId = chain, verifyingContract = verifying,
        contractAddress = "0x3333333333333333333333333333333333333333",
        receiver = receiver, amount18 = amount18, action = "",
        moveAmount = "", vaultBalance = "", tradingBalance = "", message = ""
    )

    @Test fun withdrawSignPinPassesLiveChains() {
        val wallet = "0x1234567890abcdef1234567890abcdef12345678"
        assertEquals("0x00000000820Bfd255230197C39DA5f7eFbe8fF46", WITHDRAW_VERIFYING_CONTRACT)
        assertEquals("4000000000000000000", usdtTo18("4"))
        for (chain in listOf(56, 1, 42161)) {
            assertNull(withdrawSignDataError(reply(chain, WITHDRAW_VERIFYING_CONTRACT, wallet, "4000000000000000000"), chain, wallet, "4"))
        }
    }

    @Test fun withdrawSignRefusals() {
        val wallet = "0x1234567890abcdef1234567890abcdef12345678"
        assertTrue(withdrawSignDataError(reply(137, WITHDRAW_VERIFYING_CONTRACT, wallet, "4000000000000000000"), 56, wallet, "4") != null)
        assertTrue(withdrawSignDataError(reply(56, "0x3333333333333333333333333333333333333333", wallet, "4000000000000000000"), 56, wallet, "4") != null)
        assertTrue(withdrawSignDataError(reply(56, WITHDRAW_VERIFYING_CONTRACT, "0x4444444444444444444444444444444444444444", "4000000000000000000"), 56, wallet, "4") != null)
        assertTrue(withdrawSignDataError(reply(56, WITHDRAW_VERIFYING_CONTRACT, wallet, "4000000"), 56, wallet, "4") != null)
        val guard = withdrawSignFromJson(JsonParser.parseString("{\"ok\":false,\"action\":\"transfer_to_vault\",\"move_amount\":\"4\",\"vault_balance\":\"0\",\"trading_balance\":\"4\",\"message\":\"Move 4 USDT to your Vault to withdraw\"}").asJsonObject)
        assertEquals("transfer_to_vault", guard.action)
        assertEquals("4", guard.moveAmount)
    }

    @Test fun moneyScreensSource() {
        val money = source("ui/MoneyFlows.kt")
        listOf("Withdrawals come from your Vault.", "moveDirectionLabel", "WithdrawScreen", "Check move", "Move USDT").forEach { assertTrue(it, money.contains(it)) }
        val api = source("data/TradingApi.kt")
        listOf("transfer_to_vault", "transfer_to_trading", "transfer_balance", "transferable_to_vault_amount", "withdraw_sign", "withdraw_sign").forEach { assertTrue(it, api.contains(it)) }
        val vm = source("ui/AppViewModel.kt")
        assertTrue(vm.contains("refreshTrading(force = true)"))
        assertTrue(vm.contains("clearMoveIntent"))
    }
}
