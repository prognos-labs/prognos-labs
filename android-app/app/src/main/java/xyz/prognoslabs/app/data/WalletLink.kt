package xyz.prognoslabs.app.data

/**
 * Wallet linking, pure helpers. The app holds no wallet and no private
 * key. Linking works like this:
 *
 * 1. The app asks api.php for a single-use nonce (10 minutes).
 * 2. The app opens the link page on prognoslabs.xyz in the system
 *    browser, with the nonce in the URL (?app_link_nonce=). The user
 *    signs the link message there with their own wallet app.
 * 3. Back in the app, the app polls link_status for the wallet
 *    address the user entered. When the server says linked, the
 *    wallet shows as linked.
 * 4. The trading session token is created by link_wallet and returned
 *    to whoever called it, which is the browser page, so the session
 *    lives in the browser. The app gets it back when the link page
 *    sends the user back to the app: the page redirects to
 *    https://prognoslabs.xyz/linked#session=<token>&address=<wallet>,
 *    which the app
 *    catches. The redirect is never trusted on its own: the app stores
 *    the session only after the server confirms it belongs to the
 *    wallet the app itself asked to link (session_status), and only
 *    for that wallet. Until the site sends that redirect, a linked
 *    wallet shows as linked in the app but trading stays locked,
 *    because the app holds no session. Nothing is faked.
 */

/** The message a wallet signs to link it. Free signature, no funds moved. */
fun linkMessageText(nonce: String?): String {
    if (nonce.isNullOrBlank()) return "Link this wallet to Prognos Labs"
    return "Link this wallet to Prognos Labs\nNonce: ${nonce.lowercase()}"
}

/** EVM 0x address (40 hex) or a Solana base58 address, as the server checks. */
fun isValidWalletAddress(v: String): Boolean {
    val s = v.trim()
    if (s.isEmpty()) return false
    if (Regex("^0x[0-9a-fA-F]{40}$").matches(s)) return true
    if (Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$").matches(s)) return true
    return false
}

/**
 * v1.1.10: coarse wallet type for the wallet_linked analytics
 * event. "evm" for a 0x address, "solana" otherwise. Never the
 * address itself.
 */
fun walletAddressType(address: String): String =
    if (address.trim().startsWith("0x", ignoreCase = true)) "evm" else "solana"

/**
 * v1.1.74: which package opens a Prognos link page. The link page
 * is https://prognoslabs.xyz/ and the app claims that exact path
 * as a verified App Link for referral links, so a plain ACTION_VIEW
 * from inside the app resolved back to the app itself and Link
 * wallet / Link again did nothing on screen. The browser intent
 * must name a handler that is not this app. Null means no browser
 * handler exists and the UI must say so, never fail silently.
 */
/** Wallet apps that also claim https links. Opening one lands on
 * the wallet home and drops the link page URL (Daniel video
 * 2026-12-27 23:16: MetaMask home, copy-paste search, nonce lost,
 * web linked but app kept Finish linking). Never pick one. */
val WALLET_PACKAGES = setOf(
    "io.metamask", "com.wallet.crypto.trustapp", "app.phantom",
    "com.coinbase.wallet", "com.binance.dev", "org.toshi",
    "com.okinc.okex.gp", "io.zerion.android", "me.rainbow"
)

fun chooseBrowserPackage(
    candidates: List<String>,
    ownPackage: String,
    browserPackages: List<String> = emptyList()
): String? {
    val usable = candidates.filter {
        it.isNotBlank() && it != ownPackage && it !in WALLET_PACKAGES
    }
    // A real browser (CATEGORY_APP_BROWSER) first, in handler order.
    return usable.firstOrNull { it in browserPackages } ?: usable.firstOrNull()
}

/** Plain words when no browser can open the link page. */
const val BROWSER_OPEN_FAILED_MESSAGE =
    "Could not open your browser. Copy the link in Wallet and paste it in your wallet app, then sign there."

/** The browser URL that starts the link, carrying the fresh nonce. */
fun linkPageUrl(nonce: String?, referralRef: String? = null): String {
    val base = AppConfig.LINK_PAGE_URL
    if (nonce.isNullOrBlank()) return base
    val sep = if (base.contains("?")) "&" else "?"
    var url = base + sep + "app_link_nonce=" + nonce.lowercase()
    val ref = cleanReferralCode(referralRef)
    if (ref != null) {
        // The link page sends ref in the link_wallet body, so
        // the referral is tied to the wallet that signs.
        url += "&ref=" + ref
    }
    return url
}

/** Parses the redirect the link page sends back: session + address. */
data class LinkedReturn(val session: String?, val address: String?, val setupSign: String? = null, val setupTimestamp: String? = null)

fun parseLinkedReturn(url: String?): LinkedReturn {
    if (url.isNullOrBlank()) return LinkedReturn(null, null)
    // The site sends the session in the fragment so it never reaches
    // server logs. Accept the fragment first, then the query for
    // older links.
    val fragment = url.substringAfter("#", "")
    // A "?" after the fragment values is a stray query marker, not
    // part of the session value. Cut it off first.
    val query = if (fragment.contains("session=")) fragment.substringBefore("?") else url.substringAfter("?", "")
    if (query.isBlank()) return LinkedReturn(null, null)
    var session: String? = null
    var address: String? = null
    var setupSign: String? = null
    var setupTimestamp: String? = null
    for (part in query.split("&")) {
        val kv = part.split("=", limit = 2)
        if (kv.size != 2) continue
        val value = try {
            java.net.URLDecoder.decode(kv[1], "UTF-8")
        } catch (e: Exception) {
            kv[1]
        }
        when (kv[0].lowercase()) {
            "session" -> session = value.takeIf { it.isNotBlank() }
            "address" -> address = value.takeIf { it.isNotBlank() }
            "setup_sign" -> setupSign = value.takeIf { it.isNotBlank() }
            "setup_timestamp" -> setupTimestamp = value.takeIf { it.isNotBlank() }
        }
    }
    return LinkedReturn(session, address, setupSign, setupTimestamp)
}

/** What wallet setup does next for a register_status answer. */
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

/** True when a URL is the link-page return the app should catch. */
/**
 * Whether this URL is the wallet-link return page. The path must be
 * exactly /linked: a plain startsWith also matched /linkedXYZ, which
 * is not the return page. The server-side session check is the real
 * gate; this only decides which page the app treats as a return.
 */
fun isLinkedReturnUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val lower = url.lowercase()
    // Custom scheme return from the linked page inside a wallet
    // browser, which does not honour https App Links.
    if (lower.startsWith("prognoslabs://linked")) {
        val rest = lower.removePrefix("prognoslabs://linked")
        return rest.isEmpty() || rest.startsWith("?") || rest.startsWith("#") || rest == "/" || rest.startsWith("/?") || rest.startsWith("/#")
    }
    if (lower.startsWith("https://prognoslabs.xyz/linked")) {
        val rest = lower.removePrefix("https://prognoslabs.xyz/linked")
        // "/#" is the same return with a trailing slash before the
        // fragment; the wallet browser can land on that form.
        return rest.isEmpty() || rest.startsWith("?") || rest.startsWith("#") || rest == "/" || rest.startsWith("/?") || rest.startsWith("/#")
    }
    return false
}

/**
 * The stored form of a wallet address. EVM addresses (0x...) are
 * hex, so case carries no meaning and they are lowercased.
 * Solana addresses are base58, where case is part of the
 * address: lowercasing one corrupts it, so the case is kept.
 */
fun normalizedWalletAddress(address: String): String {
    val trimmed = address.trim()
    return if (trimmed.startsWith("0x", ignoreCase = true)) trimmed.lowercase() else trimmed
}

/**
 * The specific problem with a typed wallet address, in plain words,
 * or null when it looks valid. Shown live under the address field
 * so the user can check the full address before linking.
 */
fun walletAddressProblem(address: String): String? {
    val s = address.trim()
    if (s.isEmpty()) return null
    if (isValidWalletAddress(s)) return null
    if (s.startsWith("0x", ignoreCase = true)) {
        if (s.length != 42) return "An address starting with 0x needs 42 characters. This one has ${s.length}."
        return "An address starting with 0x uses only 0 to 9 and a to f after the 0x."
    }
    if (s.length < 32) return "That address looks too short. Check for missing characters."
    if (s.length > 44) return "That address looks too long. Check for extra characters."
    return "That address has characters a wallet address cannot have."
}

/** True when two addresses name the same wallet: case-blind for
 * EVM hex addresses, exact for case-sensitive ones. */
fun walletAddressEquals(a: String?, b: String?): Boolean {
    val x = a?.trim().orEmpty()
    val y = b?.trim().orEmpty()
    if (x.isEmpty() || y.isEmpty()) return false
    return if (x.startsWith("0x", ignoreCase = true) && y.startsWith("0x", ignoreCase = true)) {
        x.equals(y, ignoreCase = true)
    } else x == y
}

/** A trading session token is 64 lowercase-or-uppercase hex chars. */
fun isValidTradingSession(session: String?): Boolean {
    if (session.isNullOrBlank()) return false
    return Regex("^[0-9a-fA-F]{64}$").matches(session.trim())
}

/**
 * Whether a redirect return may be stored for this wallet. The token
 * must be well formed AND the wallet must be one the app itself asked
 * to link (the pending link address, kept across the browser trip) or
 * one the server already confirmed as linked. Anything else is
 * ignored: a page or another app firing the return URL with an
 * attacker-chosen token or a different wallet must not plant a
 * session in the app. The server check itself happens separately in
 * TradingRepository.validateSession.
 */
fun isAcceptableLinkedReturn(
    session: String?,
    address: String?,
    pendingLinkAddress: String?,
    linkedWallet: String?,
    connectOutstanding: Boolean = false
): Boolean {
    if (!isValidTradingSession(session)) return false
    if (address.isNullOrBlank() || !isValidWalletAddress(address)) return false
    // Case-blind for EVM hex addresses, exact for Solana base58:
    // lowercasing a Solana address changes the address.
    if (walletAddressEquals(address, pendingLinkAddress)) return true
    if (walletAddressEquals(address, linkedWallet)) return true
    // Connect flow: the address is learned from the wallet approval on
    // the link page. Accept it only while this device has a connect
    // nonce outstanding; the session_status check still binds the
    // token to this address before anything is stored.
    return connectOutstanding && pendingLinkAddress.isNullOrBlank()
}
