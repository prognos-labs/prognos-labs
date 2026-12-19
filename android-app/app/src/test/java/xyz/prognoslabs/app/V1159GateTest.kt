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
import xyz.prognoslabs.app.data.buildWithdrawSignBody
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
        assertTrue(api.contains("r.code == 202 || r.code == 409"))
        assertTrue(api.contains("processing = true"))
    }

    @Test fun withdrawSignBodySendsChainAndTokenAmount() {
        val body = buildWithdrawSignBody(wallet, "session", 56, "4")
        assertEquals("56", body["chain"])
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
        assertTrue(vm.contains("runMove(state.address, session, intent, fromWithdraw, retriedAfterLink = true)"))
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
}
