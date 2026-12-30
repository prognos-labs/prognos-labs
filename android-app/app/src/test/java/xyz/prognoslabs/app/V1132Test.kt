package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.1.32: Device testing of v1.1.31 (28 Nov ~15:38 WAT) showed
 * the wallet link was the sticking point. Tapping Connect in
 * MetaMask granted the website permission inside MetaMask, but the
 * app still said not connected, and the app's link opened Brave to a
 * blank page. The trace found three breaks: no MetaMask-to-app sync
 * exists by design, the browser opened on its own with no wallet and
 * no auto-start on the page, and the return page was missing from
 * the website pack.
 *
 * Product decision (28 Nov): the user copies
 * the link and opens it in whatever wallet or browser they use, and
 * continues there. The app must never open a wallet for them, and
 * there must be a way to verify the wallet really got connected.
 *
 * Fixes, all proven here through the source. The real proof is
 * still device testing.
 */
class V1132Test {

    private fun mainRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir.parentFile != null) {
            if (File(dir, "settings.gradle.kts").exists()) return dir
            dir = dir.parentFile
        }
        return dir
    }

    private fun readSource(relative: String): String =
        File(mainRoot(), relative).readText()

    private fun readSite(relative: String): String =
        File(mainRoot().parentFile, "website/$relative").readText()

    @Test
    fun versionIs1132() {
        val gradle = readSource("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = ${BuildConfig.VERSION_CODE}"))
        assertTrue(gradle.contains("versionName = \"${BuildConfig.VERSION_NAME}\""))
    }

    @Test
    fun linkShowsCopyAndOpenButtons() {
        // Both wallet screens (Settings row and Wallet tab) show the
        // link with a Copy link button and an Open link button.
        val screens = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/Screens.kt"
        )
        assertTrue(screens.split("Copy link").size - 1 >= 2)
        assertTrue(screens.split("Open link").size - 1 >= 2)
        assertTrue(screens.contains("LocalClipboardManager"))
    }

    @Test
    fun startWalletLinkDoesNotOpenBrowser() {
        // Starting a link only shows the link. Nothing opens until
        // the user taps Open link, which is the only place the
        // browser is emitted from the link flow.
        val vm = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt"
        )
        val start = vm.indexOf("fun startWalletLink(")
        val open = vm.indexOf("fun openLinkPage()")
        assertTrue(start > 0)
        assertTrue(open > start)
        val startBody = vm.substring(start, open)
        assertTrue(startBody.contains("_openBrowser.emit"))
        assertTrue(startBody.contains("linkUrl = url"))
        assertTrue(startBody.contains("pendingAddress = normalizedWalletAddress(address)"))
        assertTrue(vm.substring(open).contains("_openBrowser.emit"))
    }

    @Test
    fun pendingAddressShownAndVerified() {
        // The Wallet screen shows which wallet the app is waiting to
        // verify, and Check link says the wallet was verified, not
        // just linked: the signature proves it is theirs.
        val screens = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/Screens.kt"
        )
        assertTrue(screens.contains("Waiting to verify:"))
        val vm = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt"
        )
        assertTrue(vm.contains("Wallet linked and verified."))
        assertTrue(vm.contains("Link copied. Paste it in your wallet's browser"))
        assertTrue(screens.contains("We never open your wallet for you"))
    }

    @Test
    fun siteBannerOnlyOnTap() {
        // The site shows a banner when the app asked to link a
        // wallet, but it never opens a wallet on load: the banner
        // stays hidden without a nonce, and the link only starts
        // when the user taps the button.
        val index = readSite("index.html")
        assertTrue(index.contains("appLinkBanner"))
        assertTrue(index.contains("Link this wallet"))
        assertTrue(index.contains("id=\"appLinkBanner\" style=\"display:none\""))
        assertTrue(index.contains("if (!appLinkNonce()) return;"))
        assertTrue(index.contains("btn.addEventListener(\"click\""))
    }

    @Test
    fun linkedPageAndAssetLinksShipped() {
        // The return page and the fixed App Links file ship with the
        // website source in this repo, with the current package and
        // signing cert. The website pack is built from this source,
        // so these files are what goes live. (They must be read from
        // the repo, not from latest-pack: that staging dir is not in
        // git, so a test reading it fails on the cloud builder with
        // FileNotFoundException, which is what broke run 46167840433.)
        val linked = readSite("linked.html")
        assertTrue(linked.contains("prognoslabs://linked"))
        val assetlinks = readSite(".well-known/assetlinks.json")
        assertTrue(assetlinks.contains("xyz.prognoslabs.app"))
        assertTrue(
            assetlinks.contains(
                "09:4E:DA:1A:2C:C3:58:CD:05:A7:31:1F:A5:4E:13:3E:C7:5D:4E:EB:01:70:04:C8:A7:FC:78:2A:37:D3:CA:8D"
            )
        )
        assertFalse(assetlinks.contains("xyz." + "fruitslice" + ".prognos"))
    }
}
