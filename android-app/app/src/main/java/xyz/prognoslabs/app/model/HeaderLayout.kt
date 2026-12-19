package xyz.prognoslabs.app.model

/** Wallet states the header row must fit without clipping. */
enum class HeaderWalletState { Disconnected, ConnectedUnlinked, Linked }

/** Header row sizes in dp. Every tap target is at least 44dp. */
object HeaderSizes {
    const val SCREEN_PADDING = 16
    const val LOGO = 28
    const val BELL = 44
    const val MIC = 44
    const val AVATAR = 44
    const val GAP = 8
    const val CHIP_HEIGHT = 44
    const val MENU_ITEM_HEIGHT = 44
    const val CONNECT_CHIP_WIDTH = 112
    const val LINK_CHIP_WIDTH = 104
    const val LINKED_CHIP_WIDTH = 108
    const val TITLE_MIN = 64
}

/** The chip width a wallet state needs. */
fun headerChipWidth(state: HeaderWalletState): Int = when (state) {
    HeaderWalletState.Disconnected -> HeaderSizes.CONNECT_CHIP_WIDTH
    HeaderWalletState.ConnectedUnlinked -> HeaderSizes.LINK_CHIP_WIDTH
    HeaderWalletState.Linked -> HeaderSizes.LINKED_CHIP_WIDTH
}

/** One header audit: overflow, clipped text and small targets, all in dp counts. */
data class HeaderAudit(val overflowDp: Int, val clipped: Int, val smallTargets: Int)

/**
 * Audits the header row at a screen width: logo, title, mic, bell and
 * the wallet chip, inside the screen padding. The title takes what is
 * left and truncates, so nothing clips and nothing overflows.
 */
fun headerAudit(widthDp: Int, state: HeaderWalletState, withMic: Boolean = false, withAvatar: Boolean = false): HeaderAudit {
    val titleOrLogo = if (withAvatar) HeaderSizes.LOGO else HeaderSizes.TITLE_MIN
    val fixed = titleOrLogo + HeaderSizes.BELL + headerChipWidth(state) +
        (if (withMic) HeaderSizes.MIC else 0) + (if (withAvatar) HeaderSizes.AVATAR else 0)
    val items = 3 + (if (withMic) 1 else 0) + (if (withAvatar) 1 else 0)
    val gaps = HeaderSizes.GAP * (items - 1)
    val needed = fixed + gaps + HeaderSizes.SCREEN_PADDING * 2
    val overflow = maxOf(0, needed - widthDp)
    val targets = listOf(HeaderSizes.BELL, HeaderSizes.CHIP_HEIGHT, HeaderSizes.MENU_ITEM_HEIGHT) +
        (if (withMic) listOf(HeaderSizes.MIC) else emptyList()) +
        (if (withAvatar) listOf(HeaderSizes.AVATAR) else emptyList())
    return HeaderAudit(
        overflowDp = overflow,
        clipped = if (overflow > 0) 1 else 0,
        smallTargets = targets.count { it < 44 }
    )
}

/** Shortens an address in the middle: 0x1234...5678 style with a real ellipsis char. */
fun shortWalletAddress(address: String): String {
    val clean = address.trim()
    if (clean.length <= 13) return clean
    return clean.take(6) + "\u2026" + clean.takeLast(4)
}

/** The chip words for a wallet state. */
fun headerChipLabel(state: HeaderWalletState, address: String?, tradingBalance: String?): String = when (state) {
    HeaderWalletState.Disconnected -> "Connect wallet"
    HeaderWalletState.ConnectedUnlinked -> "Link wallet"
    HeaderWalletState.Linked -> shortWalletAddress(address ?: "") +
        (tradingBalance?.let { " \u00b7 $" + it } ?: "")
}
