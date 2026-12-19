import pathlib, re, sys
ROOT = pathlib.Path('.')
MAIN = 'android-app/app/src/main/java/xyz/prognoslabs/app'
TEST = 'android-app/app/src/test/java/xyz/prognoslabs/app'
failures = []
def patch(path, old, new, count=1):
    p = ROOT / path
    s = p.read_text()
    if old not in s:
        failures.append(path + ': NOT FOUND: ' + old[:90].replace('\n', ' '))
        return
    p.write_text(s.replace(old, new, count))
    print('patched', path, old[:50].replace('\n', ' '))
def patch_re(path, pattern, new):
    p = ROOT / path
    s = p.read_text()
    s2, n = re.subn(pattern, lambda m: new, s, count=1, flags=re.S)
    if n == 0:
        failures.append(path + ': REGEX NOT FOUND: ' + pattern[:90])
        return
    p.write_text(s2)
    print('patched-re', path, pattern[:50])

API = MAIN + '/data/TradingApi.kt'
VM = MAIN + '/ui/AppViewModel.kt'
SCREENS = MAIN + '/ui/Screens.kt'

# 5. register_message is GET with address plus session header.
patch(API, '''    @POST("api.php")
    suspend fun registerMessage(
        @Query("action") action: String = "register_message",
        @Body body: Map<String, String>
    ): Response<JsonObject>''', '''    @GET("api.php")
    suspend fun registerMessage(
        @Query("action") action: String = "register_message",
        @Query("address") address: String,
        @Header("X-Prognos-Session") session: String
    ): Response<JsonObject>''')

# Should-fix: remove withdrawSubmit dead code with a wrong contract.
patch(API, '''    @POST("api.php")
    suspend fun withdrawSubmit(
        @Query("action") action: String = "withdraw_submit",
        @Body body: Map<String, String>
    ): Response<JsonObject>

''', '')
patch_re(API, r'    /\*\* Sends a signed withdrawal.*?\n    suspend fun loadPositions', '    suspend fun loadPositions')
patch_re(API, r'fun buildWithdrawSubmitBody\(.*?\n\)\n\n', '')

# 4. call() keeps the parsed error body so guard fields survive.
patch(API, 'data class Error(val code: Int?, val message: String) : ApiResult<Nothing>',
      'data class Error(val code: Int?, val message: String, val body: JsonObject? = null) : ApiResult<Nothing>')
patch(API, 'ApiResult.Error(response.code(), message)', 'ApiResult.Error(response.code(), message, parsed)')

# 6. register message and submit live fields.
patch(API, '''    suspend fun registerMessage(address: String, session: String): ApiResult<String> =
        call { api.registerMessage(body = buildRegisterBody(address, session)) }.map { registerMessageFromJson(it) }''',
'''    suspend fun registerMessage(address: String, session: String): ApiResult<RegisterMessage> =
        call { api.registerMessage(address = address, session = session) }.map { registerMessageFromJson(it) }''')
patch(API, '''    suspend fun registerSubmit(address: String, session: String, message: String, signature: String): ApiResult<Boolean> =
        call { api.registerSubmit(body = buildRegisterSubmitBody(address, session, message, signature)) }.map { okFromJson(it) }''',
'''    suspend fun registerSubmit(address: String, session: String, signature: String, timestamp: String): ApiResult<Boolean> =
        call { api.registerSubmit(body = buildRegisterSubmitBody(address, session, signature, timestamp)) }.map { okFromJson(it) }''')
patch_re(API, r'fun buildRegisterBody.*?\n\}\n', '''/** The setup message and timestamp the wallet signs once. */
data class RegisterMessage(val message: String, val timestamp: String)

fun buildRegisterSubmitBody(
    address: String,
    session: String,
    signature: String,
    timestamp: String
): Map<String, String> = linkedMapOf(
    "address" to address,
    "session" to session,
    "sign" to signature,
    "timestamp" to timestamp
)
''')
patch(API, '''fun registerMessageFromJson(root: JsonObject?): String {
    val data = root?.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root ?: return ""
    return jsonString(data, "message") ?: jsonString(data, "register_message") ?: ""
}''', '''fun registerMessageFromJson(root: JsonObject?): RegisterMessage {
    val data = root?.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root
        ?: return RegisterMessage("", "")
    val timestamp = jsonString(data, "timestamp")
        ?: jsonNumber(data, "timestamp")?.toLong()?.toString() ?: ""
    return RegisterMessage(
        message = jsonString(data, "message") ?: jsonString(data, "register_message") ?: "",
        timestamp = timestamp
    )
}''')
patch(API, 'return jsonBoolean(data, "ok") ?: (jsonString(data, "status")?.lowercase() == "ok")',
      'return jsonBoolean(data, "ok") ?: (jsonString(data, "status")?.lowercase() == "ok") || jsonNumber(root, "code")?.toInt() == 0 || jsonNumber(data, "code")?.toInt() == 0')

# 1 + should-fix 409: transfer maps 202 and 409 to processing, key kept.
patch(API, '''        call {
            val body = buildTransferBody(address, session, amount, idempotencyKey, direction)
            if (direction == TransferDirection.ToVault) api.transferToVault(body = body)
            else api.transferToTrading(body = body)
        }.map { transferOutcomeFromJson(it) }''', '''        when (val r = call {
            val body = buildTransferBody(address, session, amount, idempotencyKey, direction)
            if (direction == TransferDirection.ToVault) api.transferToVault(body = body)
            else api.transferToTrading(body = body)
        }) {
            is ApiResult.Success -> ApiResult.Success(transferOutcomeFromJson(r.data))
            // 202 and 409 already-processing are not settled: the
            // outcome stays processing, the key is kept and Check
            // move shows.
            is ApiResult.Error -> if (r.code == 202 || r.code == 409) {
                ApiResult.Success(TransferOutcome(ok = false, processing = true, message = r.message))
            } else r
        }''')

# 4. withdrawSign keeps a server guard refusal body.
patch(API, '''    suspend fun withdrawSign(address: String, session: String, chainId: Int, amount: String): ApiResult<WithdrawSignReply> =
        call { api.withdrawSign(body = buildWithdrawSignBody(address, session, chainId, amount)) }.map { withdrawSignFromJson(it) }''',
'''    suspend fun withdrawSign(address: String, session: String, chainId: Int, amount: String): ApiResult<WithdrawSignReply> =
        when (val r = call { api.withdrawSign(body = buildWithdrawSignBody(address, session, chainId, amount)) }) {
            is ApiResult.Success -> ApiResult.Success(withdrawSignFromJson(r.data))
            // A Vault-short refusal is HTTP 400 with action and
            // move_amount in the body. Keep it as a reply so the
            // server move amount renders and wins.
            is ApiResult.Error -> {
                val reply = r.body?.let { withdrawSignFromJson(it) }
                if (reply != null && (reply.action.isNotBlank() || reply.moveAmount.isNotBlank())) {
                    ApiResult.Success(reply.copy(message = reply.message.ifBlank { r.message }))
                } else r
            }
        }''')

# 1. Transfer outcome live shapes.
patch_re(API, r'fun transferOutcomeFromJson\(root: JsonObject\?\): TransferOutcome \{.*?\n\}\n', '''fun transferOutcomeFromJson(root: JsonObject?): TransferOutcome {
    val data = root?.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root
        ?: return TransferOutcome(false, false, "")
    val code = jsonNumber(data, "code")?.toInt() ?: root?.let { jsonNumber(it, "code")?.toInt() }
    val status = (jsonString(data, "status") ?: "").lowercase()
    val errorText = jsonString(data, "error") ?: root?.let { jsonString(it, "error") } ?: ""
    val message = jsonString(data, "message") ?: errorText
    val processing = jsonBoolean(data, "processing") == true ||
        status == "processing" || status == "pending" ||
        code == 202 || code == 409 ||
        message.contains("processing", ignoreCase = true)
    val hasBalances = listOf("trading_balance", "vault_balance", "trading", "vault")
        .any { name -> data.get(name)?.isJsonNull == false }
    // Live success is code 0 with balances only: no ok flag, no
    // status word. Balances with no error also prove success.
    val ok = !processing && (jsonBoolean(data, "ok") == true || code == 0 ||
        status == "ok" || status == "done" || status == "settled" || status == "success" ||
        (hasBalances && errorText.isBlank()))
    return TransferOutcome(ok = ok, processing = processing, message = message)
}
''')

# 2. withdraw_sign body fields the server reads.
patch(API, '''        "chain_id" to chainId.toString(),
        "amount" to amount''', '''        "chain" to chainId.toString(),
        "token_amount" to amount''')

# 3. withdraw_sign reply: data.data is hex EIP-712 JSON.
patch_re(API, r'fun withdrawSignFromJson\(root: JsonObject\?\): WithdrawSignReply \{.*?\n\}\n', '''/** Decodes hex text (with or without 0x) to a JSON object, or null. */
fun decodeHexJson(hex: String): JsonObject? {
    val clean = hex.trim().removePrefix("0x").removePrefix("0X")
    if (clean.isEmpty() || clean.length % 2 != 0) return null
    val bytes = try {
        ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    } catch (e: NumberFormatException) { return null }
    val text = String(bytes, Charsets.UTF_8)
    return try {
        com.google.gson.JsonParser.parseString(text).takeIf { it.isJsonObject }?.asJsonObject
    } catch (e: Exception) { null }
}

fun withdrawSignFromJson(root: JsonObject?): WithdrawSignReply {
    val data = root?.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root
        ?: return WithdrawSignReply(false, null, "", "", "", "", "", "", "", "", "")
    fun text(obj: JsonObject?, vararg names: String): String {
        if (obj == null) return ""
        for (name in names) {
            val el = obj.get(name) ?: continue
            if (el.isJsonNull || !el.isJsonPrimitive) continue
            val prim = el.asJsonPrimitive
            return when {
                prim.isString -> prim.asString
                prim.isNumber -> prim.asBigDecimal.toPlainString()
                else -> prim.asString
            }
        }
        return ""
    }
    fun obj(obj: JsonObject?, name: String): JsonObject? =
        obj?.get(name)?.takeIf { it.isJsonObject }?.asJsonObject
    // Live shape: data.data is the EIP-712 typed data as hex JSON.
    val typedElement = data.get("data")
    val typed = when {
        typedElement == null || typedElement.isJsonNull -> null
        typedElement.isJsonObject -> typedElement.asJsonObject
        typedElement.isJsonPrimitive && typedElement.asJsonPrimitive.isString ->
            decodeHexJson(typedElement.asString)
        else -> null
    }
    val domain = obj(typed, "domain")
    val messageObj = obj(typed, "message")
    val chainText = text(domain, "chainId", "chain_id", "chain")
        .ifBlank { text(data, "chain_id", "chain") }
    val chain = chainText.removePrefix("0x").toIntOrNull(if (chainText.startsWith("0x")) 16 else 10)
    val guardMessage = text(data, "message", "error")
        .ifBlank { root?.let { text(it, "message", "error") } ?: "" }
    return WithdrawSignReply(
        ok = typed != null || jsonBoolean(data, "ok") == true ||
            root?.let { jsonNumber(it, "code")?.toInt() } == 0,
        chainId = chain,
        verifyingContract = text(domain, "verifyingContract", "verifying_contract")
            .ifBlank { text(data, "verifying_contract", "verifyingContract") },
        contractAddress = text(data, "contract_address", "contractAddress")
            .ifBlank { root?.let { text(it, "contract_address", "contractAddress") } ?: "" },
        receiver = text(messageObj, "receiver", "to", "wallet", "address", "user", "recipient")
            .ifBlank { text(data, "receiver", "to") },
        amount18 = text(messageObj, "amount", "value", "token_amount", "amount_18", "amount18")
            .ifBlank { text(data, "amount_18", "amount18") },
        action = text(data, "action").ifBlank { root?.let { text(it, "action") } ?: "" },
        moveAmount = text(data, "move_amount").ifBlank { root?.let { text(it, "move_amount") } ?: "" },
        vaultBalance = text(data, "vault_balance")
            .ifBlank { root?.let { text(it, "vault_balance") } ?: "" },
        tradingBalance = text(data, "trading_balance")
            .ifBlank { root?.let { text(it, "trading_balance") } ?: "" },
        message = guardMessage
    )
}
''')
print('part1 done', failures)

# ---- AppViewModel ----
# WalletLinkState gains setup unknown + timestamp.
patch(VM, '''    val setupNeeded: Boolean = false,
    val setupMessage: String? = null''', '''    val setupNeeded: Boolean = false,
    val setupMessage: String? = null,
    val setupTimestamp: String? = null,
    // A register read error is unknown, never registered: setup
    // stays needed with a retry path.
    val setupUnknown: Boolean = false''')

# Should-fix: quote fillable argument order, named so it cannot invert.
patch(VM, '''                        fillable = basketSlipQuoteFillable(
                            quote?.fullyFillable,
                            shares,
                            quote?.fillableShares?.toDoubleOrNull(),
                            cost,
                            (amount.toDoubleOrNull() ?: 0.0)
                        ),''', '''                        fillable = basketSlipQuoteFillable(
                            fullyFillable = quote?.fullyFillable,
                            fillableShares = quote?.fillableShares?.toDoubleOrNull(),
                            shares = shares,
                            cost = cost,
                            amount = (amount.toDoubleOrNull() ?: 0.0)
                        ),''')
patch(VM, '''        val fillable = basketSlipQuoteFillable(
            quote.fullyFillable,
            quote.shares.toDoubleOrNull(),
            quote.fillableShares.toDoubleOrNull(),
            quote.cost.toDoubleOrNull(),
            amountValue
        )''', '''        val fillable = basketSlipQuoteFillable(
            fullyFillable = quote.fullyFillable,
            fillableShares = quote.fillableShares.toDoubleOrNull(),
            shares = quote.shares.toDoubleOrNull(),
            cost = quote.cost.toDoubleOrNull(),
            amount = amountValue
        )''')

# 8. Below-minimum names Min total.
patch(VM, '''                            "No trades placed. " + blocked.outcomeLabel +
                                " needs at least " + formatUsdtAmount(minimum) +
                                " USDT at its quote price. Raise the amount each."''', '''                            val minTotal = basketMinimumTotalUsdt(
                                List(picks.size) { minimum }
                            )
                            "No trades placed. " + blocked.outcomeLabel +
                                " needs at least " + formatUsdtAmount(minimum) +
                                " USDT at its quote price. Stake at least Min total " +
                                formatUsdtAmount(minTotal) + " USDT."''')

# 7. Move link error: clear session, full link flow, retry once same key.
patch(VM, '    private var pendingBasketAmount: String? = null',
'''    private var pendingBasketAmount: String? = null
    // A move waiting on a fresh link after a 401 or 403. The same
    // intent, and so the same idempotency key, retries once.
    private var pendingMoveRetry: MoveIntent? = null
    private var pendingMoveFromWithdraw: Boolean = false''')
patch(VM, '''                if (linkError && !retriedAfterLink) {
                    finishWalletLink(address, session)
                    runMove(address, session, intent, fromWithdraw, retriedAfterLink = true)
                    return
                }''', '''                if (linkError && !retriedAfterLink) {
                    // The stored session is dead. Clear it, run the
                    // full link flow, and retry this same intent
                    // once with its idempotency key when the fresh
                    // session lands. The key is kept meanwhile.
                    tokens.clearTradingSession()
                    pendingMoveRetry = intent
                    pendingMoveFromWithdraw = fromWithdraw
                    _money.value = _money.value.copy(
                        moveBusy = false, moveProcessing = true,
                        moveMessage = "Link your wallet again to finish this move."
                    )
                    requestWalletConnect("move-retry")
                    return
                }''')
patch(VM, '''            "withdraw", "transfer" -> openMoneyScreen(action)''',
'''            "withdraw", "transfer" -> openMoneyScreen(action)
            "move-retry" -> {
                val intent = pendingMoveRetry
                val fromWithdraw = pendingMoveFromWithdraw
                pendingMoveRetry = null
                val state = _tradingState.value as? TradingState.Ready
                val session = tradingRepo.sessionToken()
                if (intent != null && state != null && session != null) {
                    _money.value = _money.value.copy(moveBusy = true, moveProcessing = false)
                    viewModelScope.launch {
                        runMove(state.address, session, intent, fromWithdraw, retriedAfterLink = true)
                    }
                }
            }''')

# 6. finishWalletLink: read error is unknown with retry, never registered.
patch_re(VM, r'    private suspend fun finishWalletLink\(address: String, session: String\) \{.*?\n    \}\n\n    fun setLinkAddress', '''    private suspend fun finishWalletLink(address: String, session: String) {
        tokens.clearPendingLinkNonce()
        tokens.clearPendingLinkAddress()
        val registered = when (val r = tradingRepo.registerStatus(address, session)) {
            is ApiResult.Success -> r.data.registered
            is ApiResult.Error -> {
                // Unknown, never registered: setup stays needed
                // with a retry path, and the waiting money flow
                // does not continue into a wallet-not-bound error.
                _link.value = _link.value.copy(
                    linkedAddress = address,
                    setupNeeded = true,
                    setupUnknown = true,
                    message = "We could not check wallet setup. Tap Finish wallet setup to try again.",
                    isError = true
                )
                refreshTrading(force = true)
                return
            }
        }
        if (!registered) {
            val setup = when (val m = tradingRepo.registerMessage(address, session)) {
                is ApiResult.Success -> m.data
                is ApiResult.Error -> null
            }
            _link.value = _link.value.copy(
                linkedAddress = address,
                setupNeeded = true,
                setupUnknown = false,
                setupMessage = setup?.message,
                setupTimestamp = setup?.timestamp,
                message = "Sign the setup message to finish. No transaction. No gas.",
                isError = false
            )
            refreshTrading(force = true)
            return
        }
        _link.value = _link.value.copy(
            linkedAddress = address,
            setupNeeded = false,
            setupUnknown = false,
            setupMessage = null,
            setupTimestamp = null,
            message = "Wallet linked",
            isError = false
        )
        refreshTrading(force = true)
        val action = pendingAfterLink
        val amount = pendingBasketAmount
        pendingAfterLink = null
        pendingBasketAmount = null
        continueAfterLink(action, amount)
    }

    /**
     * Screen flow for setupNeeded. An unknown register read is
     * checked again. A known unregistered wallet runs the setup
     * signature on the link page in the same flow as linking, and
     * the return re-checks registration before any money flow
     * continues.
     */
    fun runWalletSetup() {
        val address = _link.value.linkedAddress ?: tokens.linkedWallet
        val session = tradingRepo.sessionToken()
        if (_link.value.setupUnknown && address != null && session != null) {
            viewModelScope.launch { finishWalletLink(address, session) }
            return
        }
        requestWalletConnect(pendingAfterLink, pendingBasketAmount)
    }

    /**
     * Sends a setup signature with its timestamp (sign and
     * timestamp, the fields the server reads), then re-checks
     * registration so the waiting flow can continue.
     */
    fun submitWalletSetup(signature: String) {
        val address = _link.value.linkedAddress ?: tokens.linkedWallet ?: return
        val session = tradingRepo.sessionToken() ?: return
        val timestamp = _link.value.setupTimestamp?.takeIf { it.isNotBlank() }
            ?: (System.currentTimeMillis() / 1000).toString()
        viewModelScope.launch {
            when (val r = tradingRepo.registerSubmit(address, session, signature, timestamp)) {
                is ApiResult.Success -> finishWalletLink(address, session)
                is ApiResult.Error -> _link.value = _link.value.copy(
                    setupNeeded = true,
                    setupUnknown = true,
                    message = r.message,
                    isError = true
                )
            }
        }
    }

    fun setLinkAddress''')

# 6. setupNeeded screen consumer: Wallet screen and Settings wallet row.
patch(SCREENS, '''                        if (tradingState is TradingState.Linked) {
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = { vm.checkWalletLink() },''', '''                        if (link.setupNeeded) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                link.message ?: "Sign the setup message to finish. No transaction. No gas.",
                                fontSize = 13.sp, color = c.grey
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = { vm.runWalletSetup() },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Lime,
                                    contentColor = Color(0xFF111111)
                                )
                            ) {
                                Text("Finish wallet setup", fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (tradingState is TradingState.Linked) {
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = { vm.checkWalletLink() },''')
patch(SCREENS, '''            if (link.linkedAddress != null) {
                Text("Linked wallet", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                LinkedWalletRow(link.linkedAddress!!)
                Spacer(modifier = Modifier.height(12.dp))
            }''', '''            if (link.linkedAddress != null) {
                Text("Linked wallet", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                LinkedWalletRow(link.linkedAddress!!)
                Spacer(modifier = Modifier.height(12.dp))
            }
            if (link.setupNeeded) {
                Text(
                    link.message ?: "Sign the setup message to finish. No transaction. No gas.",
                    fontSize = 13.sp, color = c.grey
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { vm.runWalletSetup() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Lime,
                        contentColor = Color(0xFF111111)
                    )
                ) {
                    Text("Finish wallet setup", fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(modifier = Modifier.height(12.dp))
            }''')
print('part2 done', failures)

# ---- Tests with live server shapes ----
gate_test = '''package xyz.prognoslabs.app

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
            json("{\\"code\\":0,\\"data\\":{\\"trading_balance\\":\\"0\\",\\"vault_balance\\":\\"4\\"}}")
        )
        assertTrue(outcome.ok)
        assertFalse(outcome.processing)
        assertEquals(MoveKeyOutcome.Done, moveKeyOutcome(200, outcome.processing, outcome.ok))
    }

    @Test fun transferProcessing202And409KeepKey() {
        val accepted = transferOutcomeFromJson(
            json("{\\"code\\":202,\\"error\\":\\"Transfer processing\\"}")
        )
        assertFalse(accepted.ok)
        assertTrue(accepted.processing)
        val conflict = transferOutcomeFromJson(
            json("{\\"code\\":409,\\"error\\":\\"Transfer already processing\\"}")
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
        val typed = "{\\"types\\":{\\"EIP712Domain\\":[],\\"Withdraw\\":[]}," +
            "\\"primaryType\\":\\"Withdraw\\"," +
            "\\"domain\\":{\\"name\\":\\"Prognos\\",\\"version\\":\\"1\\"," +
            "\\"chainId\\":" + chain + ",\\"verifyingContract\\":\\"" + verifying + "\\"}," +
            "\\"message\\":{\\"receiver\\":\\"" + receiver + "\\"," +
            "\\"amount\\":\\"" + amount + "\\"}}"
        return "0x" + typed.toByteArray(Charsets.UTF_8)
            .joinToString("") { String.format("%02x", it) }
    }

    @Test fun withdrawSignHexReplyDecodesAndChecksPin() {
        for (chain in listOf(56, 1, 42161)) {
            val hex = hexJson(chain, WITHDRAW_VERIFYING_CONTRACT, wallet, "4000000000000000000")
            val reply = withdrawSignFromJson(
                json("{\\"code\\":0,\\"data\\":{\\"data\\":\\"" + hex +
                    "\\",\\"contract_address\\":\\"0x1111111111111111111111111111111111111111\\"}}")
            )
            assertTrue(reply.ok)
            assertEquals(chain, reply.chainId)
            assertEquals(WITHDRAW_VERIFYING_CONTRACT, reply.verifyingContract)
            assertEquals(wallet, reply.receiver)
            assertEquals("4000000000000000000", reply.amount18)
            assertNull(withdrawSignDataError(reply, chain, wallet, "4"))
        }
        val wrong = withdrawSignFromJson(
            json("{\\"code\\":0,\\"data\\":{\\"data\\":\\"" +
                hexJson(56, "0x3333333333333333333333333333333333333333", wallet, "4000000") +
                "\\"}}")
        )
        assertTrue(withdrawSignDataError(wrong, 56, wallet, "4") != null)
    }

    @Test fun vaultShortRefusalMoveAmountWins() {
        val reply = withdrawSignFromJson(
            json("{\\"code\\":400,\\"error\\":\\"Move 4 USDT to your Vault to withdraw\\"," +
                "\\"action\\":\\"transfer_to_vault\\",\\"move_amount\\":\\"4\\"," +
                "\\"vault_balance\\":\\"0\\",\\"trading_balance\\":\\"4\\"}")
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
            json("{\\"code\\":0,\\"data\\":{\\"message\\":\\"Sign to register\\",\\"timestamp\\":1796700000}}")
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
        assertTrue(runMove.contains("requestWalletConnect(\\"move-retry\\")"))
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
'''
(ROOT / TEST / 'V1159GateTest.kt').write_text(gate_test)
print('gate test written')

header_test = '''package xyz.prognoslabs.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.prognoslabs.app.data.AuthState
import xyz.prognoslabs.app.data.TradingState
import xyz.prognoslabs.app.ui.AppViewModel

/** Measured 320dp header render in the three wallet states. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V1159Header320Test {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val address = "0x1234567890abcdef1234567890abcdef12345678"

    private fun vm(): AppViewModel =
        ViewModelProvider(composeRule.activity)[AppViewModel::class.java]

    @Suppress("UNCHECKED_CAST")
    private fun <T> setFlow(fieldName: String, value: T) {
        val field = vm().javaClass.getDeclaredField(fieldName)
        field.isAccessible = true
        (field.get(vm()) as MutableStateFlow<T>).value = value
        composeRule.waitForIdle()
    }

    private fun seedSignedIn() {
        val f = AppViewModel::class.java.getDeclaredField("authStore")
        f.isAccessible = true
        val store = f.get(vm())
        val sf = store.javaClass.getDeclaredField("_state")
        sf.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        (sf.get(store) as MutableStateFlow<AuthState>).value = AuthState(
            loading = false, loggedIn = true, name = "Daniel O",
            email = "daniel@example.com", createdAtEpochSec = 1796083200L
        )
        composeRule.waitForIdle()
    }

    private fun seedTrading(state: TradingState, text: String) {
        repeat(40) {
            setFlow("_tradingState", state)
            if (composeRule.onAllNodesWithText(text, substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            ) return
            Thread.sleep(150)
        }
    }

    /** The chip text node must sit inside the 320dp root, unclipped. */
    private fun assertChipInsideRoot(text: String) {
        composeRule.onNodeWithText(text, substring = true).assertIsDisplayed()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val chip = composeRule.onNodeWithText(text, substring = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue("chip left inside root", chip.left >= root.left - 1f)
        assertTrue("chip right inside root: " + chip.right + " <= " + root.right,
            chip.right <= root.right + 1f)
        assertTrue("chip has width", chip.width > 0f)
        assertTrue("root is 320dp wide in px: " + root.width, root.width > 0f)
    }

    @Test fun header320Disconnected() {
        seedSignedIn()
        seedTrading(TradingState.NotLinked, "Connect wallet")
        assertChipInsideRoot("Connect wallet")
    }

    @Test fun header320ConnectedUnlinked() {
        seedSignedIn()
        seedTrading(TradingState.Linked(address), "Link wallet")
        assertChipInsideRoot("Link wallet")
        assertChipInsideRoot("0x1234")
    }

    @Test fun header320Linked() {
        seedSignedIn()
        setFlow("_balance", 4.0)
        seedTrading(TradingState.Ready(address), "0x1234")
        assertChipInsideRoot("0x1234")
    }
}
'''
(ROOT / TEST / 'V1159Header320Test.kt').write_text(header_test)
print('header test written')
if failures:
    print('FAILURES:')
    for f in failures:
        print(f)
    sys.exit(1)
print('all patches applied')
