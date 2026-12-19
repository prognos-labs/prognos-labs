import re
import sys

BASE = "android-app/app/src/main/java/xyz/prognoslabs/app/"
TEST = "android-app/app/src/test/java/xyz/prognoslabs/app/"
FAIL = []

def rep(path, old, new, count=1):
    with open(path, encoding="utf-8") as f:
        text = f.read()
    found = text.count(old)
    if found != count:
        FAIL.append(path + " :: expected " + str(count) + " got " + str(found) + " :: " + old[:70])
        return
    text = text.replace(old, new)
    with open(path, "w", encoding="utf-8") as f:
        f.write(text)
    print("OK", path, old[:50].replace(chr(10), " "))

API = BASE + "data/TradingApi.kt"
WL = BASE + "data/WalletLink.kt"
VM = BASE + "ui/AppViewModel.kt"
GT = TEST + "V1159GateTest.kt"
HT = TEST + "V1159Header320Test.kt"

# ---- TradingApi: okFromJson registered true ----
rep(API, r'''fun okFromJson(root: JsonObject?): Boolean {
    val data = root?.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root ?: return false
    return jsonBoolean(data, "ok") ?: (jsonString(data, "status")?.lowercase() == "ok") || root?.let { jsonNumber(it, "code") }?.toInt() == 0 || jsonNumber(data, "code")?.toInt() == 0
}''', r'''fun okFromJson(root: JsonObject?): Boolean {
    val data = root?.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root ?: return false
    if (jsonBoolean(data, "ok") == true) return true
    // A register reply of {"registered":true} is a success.
    if (jsonBoolean(data, "registered") == true) return true
    if (jsonBoolean(data, "success") == true) return true
    if (jsonString(data, "status")?.lowercase() == "ok") return true
    return root?.let { jsonNumber(it, "code") }?.toInt() == 0 || jsonNumber(data, "code")?.toInt() == 0
}''')

# ---- TradingApi: 409 only processing when already processing ----
rep(API, r'''    val processing = jsonBoolean(data, "processing") == true ||
        status == "processing" || status == "pending" ||
        code == 202 || code == 409 ||
        message.contains("processing", ignoreCase = true)''', r'''    // A 409 counts as processing only when the reply says the
    // transfer is already processing. A settled conflict is a
    // settled answer: the key clears and the server text shows.
    val processing = jsonBoolean(data, "processing") == true ||
        status == "processing" || status == "pending" ||
        code == 202 ||
        message.contains("processing", ignoreCase = true) ||
        errorText.contains("processing", ignoreCase = true)''')

rep(API, "fun transferOutcomeFromJson(root: JsonObject?): TransferOutcome {", r'''/** True only for an already-processing conflict, never a settled 409. */
fun transferErrorIsProcessing(code: Int, message: String, body: JsonObject?): Boolean {
    if (code == 202) return true
    if (code != 409) return false
    if (message.contains("processing", ignoreCase = true)) return true
    if (body == null) return false
    val data = body.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: body
    val status = (jsonString(data, "status") ?: "").lowercase()
    val errorText = jsonString(data, "error") ?: jsonString(body, "error") ?: ""
    return jsonBoolean(data, "processing") == true ||
        status == "processing" || status == "pending" ||
        errorText.contains("processing", ignoreCase = true)
}

fun transferOutcomeFromJson(root: JsonObject?): TransferOutcome {''')

rep(API, "is ApiResult.Error -> if (r.code == 202 || r.code == 409) {", "is ApiResult.Error -> if (transferErrorIsProcessing(r.code, r.message, r.body)) {")

# ---- TradingApi: chain words the server reads ----
rep(API, "fun buildWithdrawSignBody(address: String, session: String, chainId: Int, amount: String): Map<String, String> =", r'''/** The chain word the server reads in withdraw_sign. */
fun withdrawChainWord(chainId: Int): String = when (chainId) {
    56 -> "bsc"
    1 -> "ethereum"
    42161 -> "arbitrum"
    else -> chainId.toString()
}

fun buildWithdrawSignBody(address: String, session: String, chainId: Int, amount: String): Map<String, String> =''')

rep(API, '"chain" to chainId.toString(),', '"chain" to withdrawChainWord(chainId),')

# ---- TradingApi: to_address receiver key ----
rep(API, '"receiver", "to", "wallet", "address", "user", "recipient")', '"receiver", "to_address", "to", "wallet", "address", "user", "recipient")')
rep(API, '.ifBlank { text(data, "receiver", "to") }', '.ifBlank { text(data, "receiver", "to_address", "to") }')

# ---- WalletLink: setup signature return channel ----
rep(WL, "data class LinkedReturn(val session: String?, val address: String?)", "data class LinkedReturn(val session: String?, val address: String?, val setupSign: String? = null, val setupTimestamp: String? = null)")

rep(WL, r'''    var session: String? = null
    var address: String? = null''', r'''    var session: String? = null
    var address: String? = null
    var setupSign: String? = null
    var setupTimestamp: String? = null''')

rep(WL, r'''            "session" -> session = value.takeIf { it.isNotBlank() }
            "address" -> address = value.takeIf { it.isNotBlank() }''', r'''            "session" -> session = value.takeIf { it.isNotBlank() }
            "address" -> address = value.takeIf { it.isNotBlank() }
            "setup_sign" -> setupSign = value.takeIf { it.isNotBlank() }
            "setup_timestamp" -> setupTimestamp = value.takeIf { it.isNotBlank() }''')

rep(WL, "return LinkedReturn(session, address)", "return LinkedReturn(session, address, setupSign, setupTimestamp)")

rep(WL, "/** True when a URL is the link-page return the app should catch. */", r'''/** What wallet setup does next for a register_status answer. */
enum class WalletSetupStep { SignSetup, AlreadyRegistered, RetryCheck }

/**
 * A registered wallet skips the setup signature. An unregistered
 * wallet signs. A failed register read is unknown, never
 * registered, so setup retries the check instead of continuing.
 */
fun walletSetupStep(registered: Boolean?): WalletSetupStep = when (registered) {
    true -> WalletSetupStep.AlreadyRegistered
    false -> WalletSetupStep.SignSetup
    null -> WalletSetupStep.RetryCheck
}

/** The link page address that runs the setup signature for a wallet. */
fun setupPageUrl(nonce: String?, timestamp: String?, message: String?): String {
    var url = linkPageUrl(nonce)
    val sep = if (url.contains("?")) "&" else "?"
    url += sep + "setup=1"
    if (!timestamp.isNullOrBlank()) url += "&setup_timestamp=" + timestamp
    if (!message.isNullOrBlank()) {
        url += "&setup_message=" + java.net.URLEncoder.encode(message, "UTF-8")
    }
    return url
}

/** True when a URL is the link-page return the app should catch. */''')

# ---- AppViewModel: imports and setup flag ----
rep(VM, "import xyz.prognoslabs.app.data.LinkedReturn", r'''import xyz.prognoslabs.app.data.LinkedReturn
import xyz.prognoslabs.app.data.RegisterMessage
import xyz.prognoslabs.app.data.WalletSetupStep
import xyz.prognoslabs.app.data.setupPageUrl
import xyz.prognoslabs.app.data.walletSetupStep''')

with open(VM, encoding="utf-8") as f:
    vm = f.read()
vm2, n = re.subn(r"(private var pendingMoveFromWithdraw[^\n]*\n)", r"\1    private var setupSigningOpened: Boolean = false\n", vm, count=1)
if n == 1:
    with open(VM, "w", encoding="utf-8") as f:
        f.write(vm2)
    print("OK setupSigningOpened field")
else:
    FAIL.append("setupSigningOpened field anchor")

# ---- AppViewModel: Ready must not skip setup ----
rep(VM, r'''            is TradingState.Ready -> {
                pendingAfterLink = null
                continueAfterLink(pendingAction, basketAmount)
            }''', r'''            is TradingState.Ready -> {
                if (_link.value.setupNeeded) {
                    // A live session with setup incomplete runs
                    // setup first; the money flow continues only
                    // after registered is true.
                    pendingAfterLink = pendingAction
                    pendingBasketAmount = basketAmount
                    runWalletSetup()
                } else {
                    pendingAfterLink = null
                    continueAfterLink(pendingAction, basketAmount)
                }
            }''')

# ---- AppViewModel: move retry refreshes state first ----
rep(VM, r'''                    tokens.clearTradingSession()
                    pendingMoveRetry = intent
                    pendingMoveFromWithdraw = fromWithdraw
                    _money.value = _money.value.copy(
                        moveBusy = false, moveProcessing = true,
                        moveMessage = "Link your wallet again to finish this move."
                    )
                    requestWalletConnect("move-retry")''', r'''                    tokens.clearTradingSession()
                    // Refresh to the unlinked state first, or the
                    // stale Ready state makes connect continue at
                    // once with no session and the move is dropped.
                    _tradingState.value = TradingState.Linked(intent.walletAddress)
                    pendingMoveRetry = intent
                    pendingMoveFromWithdraw = fromWithdraw
                    _money.value = _money.value.copy(
                        moveIntent = intent,
                        moveBusy = false, moveProcessing = true,
                        moveMessage = "Link your wallet again to finish this move."
                    )
                    requestWalletConnect("move-retry")''')

# ---- AppViewModel: move retry never drops on stale state ----
rep(VM, r'''            "move-retry" -> {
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
            }''', r'''            "move-retry" -> {
                val intent = pendingMoveRetry
                val fromWithdraw = pendingMoveFromWithdraw
                pendingMoveRetry = null
                val session = tradingRepo.sessionToken()
                // The fresh session just landed; the trading state
                // refresh may not have caught up, so the intent
                // wallet address is the fallback, never a drop.
                val address = (_tradingState.value as? TradingState.Ready)?.address
                    ?: intent?.walletAddress
                if (intent != null && address != null && session != null) {
                    _money.value = _money.value.copy(moveBusy = true, moveProcessing = false)
                    viewModelScope.launch {
                        runMove(address, session, intent, fromWithdraw, retriedAfterLink = true)
                    }
                }
            }''')

# ---- AppViewModel: Min total from each pick exact minimum ----
rep(VM, r'''                            val minTotal = basketMinimumTotalUsdt(
                                List(picks.size) { minimum }
                            )''', r'''                            val minTotal = basketMinimumTotalUsdt(
                                quotes.map { minimumTradeAmount(it.quote?.price?.toDoubleOrNull()) }
                            )''')

# ---- AppViewModel: setup runs the signature in the same flow ----
rep(VM, r'''        if (!registered) {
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
        }''', r'''        if (walletSetupStep(registered) == WalletSetupStep.SignSetup) {
            val setup = when (val m = tradingRepo.registerMessage(address, session)) {
                is ApiResult.Success -> m.data
                is ApiResult.Error -> null
            }
            _link.value = _link.value.copy(
                linkedAddress = address,
                setupNeeded = true,
                setupUnknown = setup == null,
                setupMessage = setup?.message,
                setupTimestamp = setup?.timestamp,
                message = if (setup == null) {
                    "We could not load wallet setup. Tap Finish wallet setup to try again."
                } else {
                    "Sign the setup message to finish. No transaction. No gas."
                },
                isError = setup == null
            )
            refreshTrading(force = true)
            // Run the setup signature in the same flow as linking,
            // once. A cancelled signature returns without a sign
            // and leaves the Finish wallet setup retry in place.
            if (setup != null && !setupSigningOpened) {
                setupSigningOpened = true
                openSetupSigning(setup)
            }
            return
        }''')

rep(VM, r'''            setupTimestamp = null,
            message = "Wallet linked",
            isError = false
        )
        refreshTrading(force = true)''', r'''            setupTimestamp = null,
            message = "Wallet linked",
            isError = false
        )
        setupSigningOpened = false
        refreshTrading(force = true)''')

# ---- AppViewModel: Finish wallet setup bypasses the Ready shortcut ----
rep(VM, r'''    fun runWalletSetup() {
        val address = _link.value.linkedAddress ?: tokens.linkedWallet
        val session = tradingRepo.sessionToken()
        if (_link.value.setupUnknown && address != null && session != null) {
            viewModelScope.launch { finishWalletLink(address, session) }
            return
        }
        requestWalletConnect(pendingAfterLink, pendingBasketAmount)
    }''', r'''    fun runWalletSetup() {
        val address = _link.value.linkedAddress ?: tokens.linkedWallet
        val session = tradingRepo.sessionToken()
        if (address == null || session == null) {
            // No live session yet: link first, then setup runs.
            requestWalletConnect(pendingAfterLink, pendingBasketAmount)
            return
        }
        // A live session must not skip setup through the Ready
        // shortcut. Re-check registration here: registered skips
        // the signature, unregistered signs, a failed read retries.
        setupSigningOpened = false
        viewModelScope.launch { finishWalletLink(address, session) }
    }

    /**
     * Opens the setup signature page. The wallet signs the setup
     * message there and returns through /linked with setup_sign,
     * which submitSetupSignature sends with its timestamp.
     */
    private suspend fun openSetupSigning(setup: RegisterMessage) {
        val nonce = tradingRepo.requestLinkNonce()
        if (nonce == null) {
            _link.value = _link.value.copy(
                setupNeeded = true,
                setupUnknown = true,
                message = "Could not start wallet setup. Tap Finish wallet setup to try again.",
                isError = true
            )
            return
        }
        tokens.pendingLinkNonce = nonce
        val url = setupPageUrl(nonce, setup.timestamp, setup.message)
        _link.value = _link.value.copy(
            linkUrl = url,
            message = "Sign the setup message to finish. No transaction. No gas.",
            isError = false
        )
        _openBrowser.emit(url)
    }''')

# ---- AppViewModel: submit sends sign and timestamp, then re-checks ----
rep(VM, r'''    fun submitWalletSetup(signature: String) {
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
    }''', r'''    fun submitWalletSetup(signature: String) {
        val address = _link.value.linkedAddress ?: tokens.linkedWallet ?: return
        val session = tradingRepo.sessionToken() ?: return
        val timestamp = _link.value.setupTimestamp?.takeIf { it.isNotBlank() }
            ?: (System.currentTimeMillis() / 1000).toString()
        viewModelScope.launch { submitSetupSignature(address, session, signature, timestamp) }
    }

    /**
     * Sends a setup signature with its timestamp (sign and
     * timestamp, the fields the server reads), then re-checks
     * registration so the waiting flow can continue only once
     * registered is true.
     */
    private suspend fun submitSetupSignature(address: String, session: String, signature: String, timestamp: String) {
        when (val r = tradingRepo.registerSubmit(address, session, signature, timestamp)) {
            is ApiResult.Success -> finishWalletLink(address, session)
            is ApiResult.Error -> _link.value = _link.value.copy(
                setupNeeded = true,
                setupUnknown = true,
                message = r.message,
                isError = true
            )
        }
    }''')

# ---- AppViewModel: setup signature return submits, prompt survives ----
rep(VM, r'''            tokens.saveTradingSession(address, session)
            finishWalletLink(address, session)
            _link.value = _link.value.copy(
                linkedAddress = normalizedWalletAddress(address),
                address = address,
                pendingAddress = null,
                linkUrl = null,
                message = "Wallet linked",
                isError = false
            )''', r'''            tokens.saveTradingSession(address, session)
            val setupSign = parsed.setupSign?.trim()
            if (!setupSign.isNullOrBlank()) {
                // Setup signature returned: submit sign and
                // timestamp, then re-check registration before
                // any waiting money flow continues.
                val timestamp = parsed.setupTimestamp?.takeIf { it.isNotBlank() }
                    ?: _link.value.setupTimestamp?.takeIf { it.isNotBlank() }
                    ?: (System.currentTimeMillis() / 1000).toString()
                submitSetupSignature(address, session, setupSign, timestamp)
            } else {
                finishWalletLink(address, session)
            }
            _link.value = _link.value.copy(
                linkedAddress = normalizedWalletAddress(address),
                address = address,
                pendingAddress = null,
                linkUrl = null,
                message = if (_link.value.setupNeeded) {
                    _link.value.message
                        ?: "Sign the setup message to finish. No transaction. No gas."
                } else {
                    "Wallet linked"
                },
                isError = _link.value.setupNeeded && _link.value.isError
            )''')

# ---- Gate tests: chain words, 409 split, new rerun tests ----
rep(GT, "import xyz.prognoslabs.app.data.buildWithdrawSignBody", r'''import xyz.prognoslabs.app.data.WalletSetupStep
import xyz.prognoslabs.app.data.buildWithdrawSignBody
import xyz.prognoslabs.app.data.okFromJson
import xyz.prognoslabs.app.data.parseLinkedReturn
import xyz.prognoslabs.app.data.transferErrorIsProcessing
import xyz.prognoslabs.app.data.walletSetupStep
import xyz.prognoslabs.app.model.basketMinimumTotalUsdt''')

rep(GT, r'''    @Test fun withdrawSignBodySendsChainAndTokenAmount() {
        val body = buildWithdrawSignBody(wallet, "session", 56, "4")
        assertEquals("56", body["chain"])
        assertEquals("4", body["token_amount"])
        assertFalse(body.containsKey("chain_id"))
        assertFalse(body.containsKey("amount"))
    }''', r'''    @Test fun withdrawSignBodySendsChainAndTokenAmount() {
        val body = buildWithdrawSignBody(wallet, "session", 56, "4")
        assertEquals("bsc", body["chain"])
        assertEquals("ethereum", buildWithdrawSignBody(wallet, "session", 1, "4")["chain"])
        assertEquals("arbitrum", buildWithdrawSignBody(wallet, "session", 42161, "4")["chain"])
        assertEquals("4", body["token_amount"])
        assertFalse(body.containsKey("chain_id"))
        assertFalse(body.containsKey("amount"))
    }''')

rep(GT, 'assertTrue(api.contains("r.code == 202 || r.code == 409"))', 'assertTrue(api.contains("transferErrorIsProcessing(r.code, r.message, r.body)"))')

rep(GT, 'assertTrue(vm.contains("runMove(state.address, session, intent, fromWithdraw, retriedAfterLink = true)"))', r'''assertTrue(runMove.contains("_tradingState.value = TradingState.Linked(intent.walletAddress)"))
        assertTrue(runMove.indexOf("TradingState.Linked(intent.walletAddress)") < runMove.indexOf("requestWalletConnect(\"move-retry\")"))
        assertTrue(runMove.contains("moveIntent = intent"))
        assertTrue(vm.contains("runMove(address, session, intent, fromWithdraw, retriedAfterLink = true)"))
        val retry = vm.substringAfter("\"move-retry\" -> {").substringBefore("else -> Unit")
        assertTrue(retry.contains("intent?.walletAddress"))
        assertTrue(retry.contains("tradingRepo.sessionToken()"))''')

rep(GT, r'''    @Test fun withdrawSubmitDeadCodeRemoved() {
        val api = source("data/TradingApi.kt")
        assertFalse(api.contains("withdraw_submit"))
        assertFalse(api.contains("buildWithdrawSubmitBody"))
    }
}''', r'''    @Test fun withdrawSubmitDeadCodeRemoved() {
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
}''')

# ---- Header 320 test: measured 44dp targets ----
rep(HT, "import androidx.compose.ui.test.onRoot", r'''import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.onRoot''')

rep(HT, r'''        assertTrue("chip has width", chip.width > 0f)
        assertTrue("root is 320dp wide in px: " + root.width, root.width > 0f)''', r'''        assertTrue("chip has width", chip.width > 0f)
        assertTrue("root is 320dp wide in px: " + root.width, root.width > 0f)
        // The chip is a real button: its touch target measures at
        // least 44dp tall and wide at this 320dp width.
        var target: SemanticsNode? = composeRule.onNodeWithText(text, substring = true)
            .fetchSemanticsNode()
        while (target != null && !target.config.contains(SemanticsActions.OnClick)) {
            target = target.parent
        }
        assertTrue("chip has a click target", target != null)
        val bounds = target!!.boundsInRoot
        val minTargetPx = root.width * 44f / 320f
        assertTrue(
            "chip target at least 44dp tall: " + bounds.height + " >= " + minTargetPx,
            bounds.height >= minTargetPx - 1f
        )
        assertTrue(
            "chip target at least 44dp wide: " + bounds.width + " >= " + minTargetPx,
            bounds.width >= minTargetPx - 1f
        )''')

if FAIL:
    print("FAILURES:")
    for item in FAIL:
        print(" -", item)
    sys.exit(1)
print("ALL PATCHES APPLIED")
