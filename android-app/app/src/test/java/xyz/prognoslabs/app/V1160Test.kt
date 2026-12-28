package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.otpScreenMessage

class V1160Test {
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

    @Test fun versionIs1161() {
        assertEquals("1.1.78", BuildConfig.VERSION_NAME)
        assertEquals(88, BuildConfig.VERSION_CODE)
    }

    @Test fun authBusyAlwaysClears() {
        val vm = source("ui/AppViewModel.kt")
        assertTrue(vm.contains("private fun runAuth"))
        assertTrue(vm.contains("finally"))
        assertTrue(vm.contains("runAuth { authStore.logIn(email, password) }"))
    }

    @Test fun otpMessageIsShort() {
        assertEquals("Code sent to a@example.com. Check spam if needed.", otpScreenMessage("a@example.com", "login"))
    }

    @Test fun tokensTabHiddenName() {
        val main = File(
            listOf(
                File("src/main/java/xyz/prognoslabs/app/MainActivity.kt"),
                File("app/src/main/java/xyz/prognoslabs/app/MainActivity.kt"),
                File("android-app/app/src/main/java/xyz/prognoslabs/app/MainActivity.kt")
            ).first { it.exists() }.path
        ).readText()
        assertFalse(main.contains("Tab(\"tokens\", \"Tokens\""))
        assertTrue(main.contains("composable(\"tokens\")"))
        val tokens = source("ui/TokensScreen.kt")
        assertTrue(tokens.contains("NEW / USDC"))
        assertTrue(tokens.contains("Not open yet"))
        assertFalse(tokens.contains("\"Earn\""))
        assertFalse(tokens.contains("\"Trade\", \"Invite\", \"Post\""))
        assertFalse(tokens.contains("GM"))
        assertFalse(tokens.lowercase().contains("sample"))
    }
}
