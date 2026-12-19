package xyz.prognoslabs.app

import com.google.gson.JsonParser
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.WITHDRAW_VERIFYING_CONTRACT
import xyz.prognoslabs.app.data.buildRegisterSubmitBody
import xyz.prognoslabs.app.data.WalletSetupStep
import xyz.prognoslabs.app.data.buildWithdrawSignBody
import xyz.prognoslabs.app.data.okFromJson
import xyz.prognoslabs.app.data.parseLinkedReturn
import xyz.prognoslabs.app.data.transferErrorIsProcessing
import xyz.prognoslabs.app.data.walletSetupStep
import xyz.prognoslabs.app.model.basketMinimumTotalUsdt
import xyz.prognoslabs.app.data.registerMessageFromJson
import xyz.prognoslabs.app.data.transferOutcomeFromJson
import xyz.prognoslabs.app.data.withdrawSignDataError
import xyz.prognoslabs.app.data.withdrawSignFromJson
import xyz.prognoslabs.app.model.MoveKeyOutcome
import xyz.prognoslabs.app.model.moveKeyOutcome
import xyz.prognoslabs.app.model.serverMoveAmount

/** Gate rerun tests. Every JSON shape here is a live server shape. */
class V1159GateTest {
    private val wallet = "0x1234567890abcdef1234567890abcdef12345678"

    private fun source(path: String): String {
        val roots = listOf(
            File("src/main/java/xyz/prognoslabs/app"),
            File("app/src/main/java/xyz/prognoslabs/app"),
            File("android-app/app/src/main/java/xyz/prognoslabs/app")
        )
        val f = roots.map { File(it, path) }.firstOrNull { it.exists() }
        assertTrue("source " + path, f != null)
        return f!!.readText()
    }

    private fun json(text: String) = JsonParser.parseString(text).asJsonObject

    @Test fun transferSuccessCodeZeroBalancesOnly() {
        val outcome = transferOutcomeFromJson(
            json("{\"code\":0,\"data\":{\"trading_balance\":\"0\",\"vault_balance\":\"4\"}}")
        )
        assertTrue(outcome.ok)
        assertFalse(outcome.processing)
        assertEquals(MoveKeyOutcome.Done, moveKeyOutcome(200, outcome.processing, outcome.ok))
    }

    @Test fun transferProcessing202And409KeepKey() {
        val accepted = transferOutcomeFromJson(
            json("{\"code\":202,\"error\":\"Transfer processing\"}")
        )
        assertFalse(accepted.ok)
        assertTrue(accepted.processing)
        val conflict = transferOutcomeFromJson(
            json("{\"code\":409,\"error\":\"Transfer already processing\"}")
        )
        assertTrue(conflict.processing)
        assertEquals(MoveKeyOutcome.KeepKey, moveKeyOutcome(200, conflict.processing, conflict.ok))
        val api = source("data/TradingApi.kt")
        assertTrue(api.contains("transferErrorIsProcessing(r.code, r.message, r.body)"))
        assertTrue(api.contains("processing = true"))
    }

    @Test fun withdrawSignBodySendsChainAndTokenAmount() {
        val body = buildWithdrawSignBody(wallet, "session", 56, "4")
        assertEquals("bsc", body["chain"])
        assertEquals("ethereum", buildWithdrawSignBody(wallet, "session", 1, "4")["chain"])
        assertEquals("arbitrum", buildWithdrawSignBody(wallet, "session", 42161, "4")["chain"])
        assertEquals("4", body["token_amount"])
        assertFalse(body.containsKey("chain_id"))
        assertFalse(body.containsKey("amount"))
    }

    private fun hexJson(chain: Int, verifying: String, receiver: String, amount: String): String {
        val typed = "{\"types\":{\"EIP712Domain\":[],\"Withdraw\":[]}," +
            "\"primaryType\":\"Withdraw\"," +
            "\"domain\":{\"name\":\"Prognos\",\"version\":\"1\"," +
            "\"chainId\":" + chain + ",\"verifyingContract\":\"" + verifying + "\"}," +
            "\"message\":{\"receiver\":\"" + receiver + "\"," +
            "\"amount\":\"" + amount + "\"}}"
        return "0x" + typed.toByteArray(Charsets.UTF_8)
            .joinToString("") { String.format("%02x", it) }
    }

    @Test fun withdrawSignHexReplyDecodesAndChecksPin() {
        for (chain in listOf(56, 1, 42161)) {
            val hex = hexJson(chain, WITHDRAW_VERIFYING_CONTRACT, wallet, "4000000000000000000")
            val reply = withdrawSignFromJson(
                json("{\"code\":0,\"data\":{\"data\":\"" + hex +
                    "\",\"contract_address\":\"0x1111111111111111111111111111111111111111\"}}")
            )
            assertTrue(reply.ok)
            assertEquals(chain, reply.chainId)
            assertEquals(WITHDRAW_VERIFYING_CONTRACT, reply.verifyingContract)
            assertEquals(wallet, reply.receiver)
            assertEquals("4000000000000000000", reply.amount18)
            assertNull(withdrawSignDataError(reply, chain, wallet, "4"))
        }
        val wrong = withdrawSignFromJson(
            json("{\"code\":0,\"data\":{\"data\":\"" +
                hexJson(56, "0x3333333333333333333333333333333333333333", wallet, "4000000") +
                "\"}}")
        )
        assertTrue(withdrawSignDataError(wrong, 56, wallet, "4") != null)
    }

    @Test fun vaultShortRefusalMoveAmountWins() {
        val reply = withdrawSignFromJson(
            json("{\"code\":400,\"error\":\"Move 4 USDT to your Vault to withdraw\"," +
                "\"action\":\"transfer_to_vault\",\"move_amount\":\"4\"," +
                "\"vault_balance\":\"0\",\"trading_balance\":\"4\"}")
        )
        assertEquals("transfer_to_vault", reply.action)
        assertEquals("4", serverMoveAmount(reply.action, reply.moveAmount))
        assertEquals("Move 4 USDT to your Vault to withdraw", reply.message)
        val api = source("data/TradingApi.kt")
        assertTrue(api.contains("ApiResult.Error(response.code(), message, parsed)"))
        assertTrue(api.contains("reply.action.isNotBlank()"))
    }

    @Test fun registerMessageGetAndSubmitSignTimestamp() {
        val api = source("data/TradingApi.kt")
        val start = api.indexOf("suspend fun registerMessage(")
        val route = api.substring(maxOf(0, start - 40), start)
        assertTrue(route.contains("@GET"))
        assertTrue(api.contains("api.registerMessage(address = address, session = session)"))
        val setup = registerMessageFromJson(
            json("{\"code\":0,\"data\":{\"message\":\"Sign to register\",\"timestamp\":1796700000}}")
        )
        assertEquals("Sign to register", setup.message)
        assertEquals("1796700000", setup.timestamp)
        val body = buildRegisterSubmitBody(wallet, "session", "0xsign", setup.timestamp)
        assertEquals("0xsign", body["sign"])
        assertEquals("1796700000", body["timestamp"])
        assertFalse(body.containsKey("message"))
        assertFalse(body.containsKey("signature"))
    }

    @Test fun setupFlowHasScreenConsumerAndUnknownRetry() {
        val vm = source("ui/AppViewModel.kt")
        val screens = source("ui/Screens.kt")
        assertTrue(screens.contains("link.setupNeeded"))
        assertTrue(screens.contains("Finish wallet setup"))
        assertTrue(screens.contains("vm.runWalletSetup()"))
        assertTrue(vm.contains("fun runWalletSetup()"))
        assertTrue(vm.contains("fun submitWalletSetup(signature: String)"))
        assertTrue(vm.contains("setupUnknown = true"))
        assertFalse(vm.contains("is ApiResult.Error -> true"))
    }

    @Test fun move403RetryClearsSessionAndKeepsKey() {
        val vm = source("ui/AppViewModel.kt")
        val runMove = vm.substringAfter("private suspend fun runMove")
            .substringBefore("fun requestWithdrawReview")
        assertTrue(runMove.contains("tokens.clearTradingSession()"))
        assertTrue(runMove.contains("pendingMoveRetry = intent"))
        assertTrue(runMove.contains("requestWalletConnect(\"move-retry\")"))
        assertFalse(runMove.contains("finishWalletLink(address, session)"))
        assertTrue(runMove.contains("_tradingState.value = TradingState.Linked(intent.walletAddress)"))
        assertTrue(runMove.indexOf("TradingState.Linked(intent.walletAddress)") < runMove.indexOf("requestWalletConnect(\"move-retry\")"))
        assertTrue(runMove.contains("moveIntent = intent"))
        assertTrue(vm.contains("runMove(address, session, intent, fromWithdraw, retriedAfterLink = true)"))
        val retry = vm.substringAfter("\"move-retry\" -> {").substringBefore("else -> Unit")
        assertTrue(retry.contains("intent?.walletAddress"))
        assertTrue(retry.contains("tradingRepo.sessionToken()"))
    }

    @Test fun belowMinimumNamesMinTotalAndQuoteArgsNamed() {
        val vm = source("ui/AppViewModel.kt")
        assertTrue(vm.contains("Stake at least Min total"))
        assertFalse(vm.contains("Raise the amount each"))
        assertTrue(vm.contains("fillableShares = quote?.fillableShares?.toDoubleOrNull()"))
        assertTrue(vm.contains("fillableShares = quote.fillableShares.toDoubleOrNull()"))
    }

    @Test fun withdrawSubmitDeadCodeRemoved() {
        val api = source("data/TradingApi.kt")
        assertFalse(api.contains("withdraw_submit"))
        assertFalse(api.contains("buildWithdrawSubmitBody"))
    }

    @Test fun settled409ClearsKeyAlreadyProcessingKeepsKey() {
        val settled = transferOutcomeFromJson(json("{\"code\":409,\"error\":\"Amount exceeds balance\"}"))
        assertFalse(settled.processing)
        assertFalse(settled.ok)
        assertEquals(MoveKeyOutcome.ClearKey, moveKeyOutcome(409, settled.processing, settled.ok))
        assertFalse(transferErrorIsProcessing(409, "Amount exceeds balance", json("{\"code\":409,\"error\":\"Amount exceeds balance\"}")))
        assertTrue(transferErrorIsProcessing(409, "Transfer already processing", json("{\"code\":409,\"error\":\"Transfer already processing\"}")))
        assertTrue(transferErrorIsProcessing(202, "Transfer processing", json("{\"code\":202,\"error\":\"Transfer processing\"}")))
    }

    @Test fun okFromJsonRegisteredTrueReadsTrue() {
        assertTrue(okFromJson(json("{\"registered\":true}")))
        assertTrue(okFromJson(json("{\"code\":0,\"data\":{\"registered\":true}}")))
        assertFalse(okFromJson(json("{\"registered\":false}")))
    }

    @Test fun withdrawSignReceiverToAddressKeyPasses() {
        val typed = "{\"types\":{\"EIP712Domain\":[],\"Withdraw\":[]},\"primaryType\":\"Withdraw\"," +
            "\"domain\":{\"name\":\"Prognos\",\"version\":\"1\"," +
            "\"chainId\":56,\"verifyingContract\":\"" + WITHDRAW_VERIFYING_CONTRACT + "\"}," +
            "\"message\":{\"to_address\":\"" + wallet + "\"," +
            "\"amount\":\"4000000000000000000\"}}"
        val hex = "0x" + typed.toByteArray(Charsets.UTF_8)
            .joinToString("") { String.format("%02x", it.toInt() and 0xff) }
        val reply = withdrawSignFromJson(json("{\"code\":0,\"data\":{\"data\":\"" + hex + "\",\"contract_address\":\"0x1111111111111111111111111111111111111111\"}}"))
        assertEquals(wallet, reply.receiver)
        assertNull(withdrawSignDataError(reply, 56, wallet, "4"))
    }

    @Test fun setupStepRegisteredSkipsSignatureUnregisteredSigns() {
        assertEquals(WalletSetupStep.SignSetup, walletSetupStep(false))
        assertEquals(WalletSetupStep.AlreadyRegistered, walletSetupStep(true))
        assertEquals(WalletSetupStep.RetryCheck, walletSetupStep(null))
    }

    @Test fun finishWalletSetupBypassesReadyAndSubmitsSignature() {
        val vm = source("ui/AppViewModel.kt")
        val connect = vm.substringAfter("fun requestWalletConnect").substringBefore("private fun linkPageUrl")
        assertTrue(connect.contains("if (_link.value.setupNeeded)"))
        val runSetup = vm.substringAfter("fun runWalletSetup()").substringBefore("fun submitWalletSetup")
        assertTrue(runSetup.contains("finishWalletLink(address, session)"))
        assertTrue(runSetup.contains("openSetupSigning"))
        val finish = vm.substringAfter("private suspend fun finishWalletLink").substringBefore("fun runWalletSetup()")
        assertTrue(finish.contains("WalletSetupStep.SignSetup"))
        assertTrue(finish.contains("openSetupSigning(setup)"))
        assertTrue(vm.contains("submitSetupSignature(address, session, setupSign, timestamp)"))
        assertTrue(vm.contains("tradingRepo.registerSubmit(address, session, signature, timestamp)"))
        val submit = vm.substringAfter("private suspend fun submitSetupSignature").substringBefore("fun setLinkAddress")
        assertTrue(submit.contains("finishWalletLink(address, session)"))
        val walletLink = source("data/WalletLink.kt")
        assertTrue(walletLink.contains("\"setup_sign\""))
        assertTrue(walletLink.contains("\"setup_timestamp\""))
    }

    @Test fun linkedReturnCarriesSetupSignature() {
        val parsed = parseLinkedReturn(
            "https://prognoslabs.xyz/linked#session=" + "a".repeat(64) +
                "&address=" + wallet + "&setup_sign=0xabc123&setup_timestamp=1796700000"
        )
        assertEquals("0xabc123", parsed.setupSign)
        assertEquals("1796700000", parsed.setupTimestamp)
        assertEquals(wallet, parsed.address)
    }

    @Test fun minTotalUsesEachPickExactMinimum() {
        assertEquals(17.82, basketMinimumTotalUsdt(listOf(3.0, 5.94, 3.0)), 0.001)
        assertEquals(17.82, basketMinimumTotalUsdt(listOf(5.94, 3.0, 3.0)), 0.001)
        val vm = source("ui/AppViewModel.kt")
        assertTrue(vm.contains("quotes.map { minimumTradeAmount(it.quote?.price?.toDoubleOrNull()) }"))
        assertFalse(vm.contains("List(picks.size) { minimum }"))
    }
}
