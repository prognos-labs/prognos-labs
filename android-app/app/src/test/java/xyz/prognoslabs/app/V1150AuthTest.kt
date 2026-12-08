package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.AppConfig
import xyz.prognoslabs.app.data.authReadTimeoutSeconds
import xyz.prognoslabs.app.data.loginOtpPurpose
import xyz.prognoslabs.app.data.otpScreenMessage
import xyz.prognoslabs.app.data.userFacingLoginError

/**
 * v1.1.50 auth email fix. The server sends code emails before it
 * answers, and its verify and reset answers are generic so they
 * never reveal whether an email is registered. These tests pin
 * the app side of that contract: code-sending calls wait long
 * enough, an unverified login waits on the verify code the server
 * actually sent, and the code screen never claims a code was
 * sent when the answer was generic.
 */
class V1150AuthTest {

    private fun mainRoot(): File {
        val cwd = System.getProperty("user.dir") ?: "."
        return listOf(
            File("src/main"),
            File("app/src/main"),
            File("$cwd/src/main"),
            File("$cwd/app/src/main")
        ).firstOrNull { it.isDirectory }
            ?: throw AssertionError("Cannot find src/main from $cwd")
    }

    private fun readSource(relative: String): String {
        val root = mainRoot()
        val f = File(root, relative)
        assertTrue("Missing source file $relative", f.isFile)
        return f.readText()
    }

    /** Text of one suspend function, from its declaration to the next. */
    private fun functionBody(source: String, declaration: String): String {
        val start = source.indexOf(declaration)
        assertTrue("Cannot find $declaration", start >= 0)
        val next = source.indexOf("\n    suspend fun ", start + declaration.length)
        return if (next < 0) source.substring(start) else source.substring(start, next)
    }

    @Test
    fun codeSendingActionsGetTheLongerReadTimeout() {
        // These actions wait for the server to send a code email
        // before they answer, so they get 30 seconds.
        assertEquals(30, authReadTimeoutSeconds("signup"))
        assertEquals(30, authReadTimeoutSeconds("login"))
        assertEquals(30, authReadTimeoutSeconds("send_otp"))
        assertEquals(30, authReadTimeoutSeconds("reset_request"))
        // Everything else keeps the fast limit.
        assertEquals(10, authReadTimeoutSeconds("verify_otp"))
        assertEquals(10, authReadTimeoutSeconds("reset_confirm"))
        assertEquals(10, authReadTimeoutSeconds("refresh"))
        assertEquals(10, authReadTimeoutSeconds("me"))
        assertEquals(10, authReadTimeoutSeconds(null))
    }

    @Test
    fun authApiAppliesThePerActionTimeout() {
        val api = readSource("java/xyz/prognoslabs/app/data/AuthApi.kt")
        assertTrue(
            "createAuthApi must apply the per-action read timeout",
            api.contains("withReadTimeout(authReadTimeoutSeconds(action)")
        )
        assertTrue(
            "the base client keeps the fast 10s read timeout",
            api.contains("readTimeout(10, TimeUnit.SECONDS)")
        )
    }

    @Test
    fun unverifiedLoginWaitsOnTheVerifyCode() {
        // The server sends a verify code for an unverified account
        // and answers verify_email: true. Waiting on purpose
        // "login" would make that code unmatchable.
        assertEquals("verify", loginOtpPurpose(true))
        assertEquals("login", loginOtpPurpose(false))
        assertEquals("login", loginOtpPurpose(null))
    }

    @Test
    fun loginErrorAddsTheCreateAccountWayOut() {
        assertEquals(
            "Email or password is not correct. If you do not have an account yet, create one.",
            userFacingLoginError("Email or password is not correct.")
        )
        // Other server words pass through unchanged.
        assertEquals(
            "Too many sign in tries. Please wait 15 minutes and try again.",
            userFacingLoginError("Too many sign in tries. Please wait 15 minutes and try again.")
        )
    }

    @Test
    fun codeScreenCopyStaysHonest() {
        val login = otpScreenMessage("a@example.com", "login")
        assertTrue(login.contains("A 6-digit code was sent to a@example.com"))
        assertTrue(login.contains("Check spam"))

        val reset = otpScreenMessage("a@example.com", "reset")
        assertTrue(reset.contains("If an account exists for a@example.com"))
        assertTrue(reset.contains("create an account"))
        assertFalse("reset copy must not claim a code was sent", reset.contains("was sent"))

        val verify = otpScreenMessage("a@example.com", "verify")
        assertTrue(verify.contains("If a@example.com needs verification"))
        assertTrue(verify.contains("Already have an account? Log in below"))
        assertFalse("verify copy must not claim a code was sent", verify.contains("was sent"))
    }

    @Test
    fun sendFailuresUseSendSpecificWords() {
        assertTrue(AppConfig.AUTH_SEND_NOT_READY.contains("Check your connection"))
        assertTrue(AppConfig.AUTH_SEND_NOT_READY.contains("use the newest code"))
        assertTrue(AppConfig.SIGNUP_NOT_READY.contains("Check your connection"))
        assertTrue(AppConfig.SIGNUP_NOT_READY.contains("log in with the same password"))
    }

    @Test
    fun authStoreWiresTheFix() {
        val repo = readSource("java/xyz/prognoslabs/app/data/Repository.kt")

        val signUp = functionBody(repo, "suspend fun signUp(")
        assertTrue("signUp failure must use the sign-up words", signUp.contains("SIGNUP_NOT_READY"))

        val login = functionBody(repo, "suspend fun logIn(")
        assertTrue(
            "logIn must wait on the purpose the server sent",
            login.contains("loginOtpPurpose(r.response.verifyEmail)")
        )
        assertTrue(
            "logIn must add the create-account way out",
            login.contains("userFacingLoginError(r.message)")
        )
        assertTrue("logIn failure must use the send words", login.contains("AUTH_SEND_NOT_READY"))

        val resend = functionBody(repo, "suspend fun resendOtp(")
        assertTrue("resend failure must use the send words", resend.contains("AUTH_SEND_NOT_READY"))

        val reset = functionBody(repo, "suspend fun requestPasswordReset(")
        assertTrue("reset failure must use the send words", reset.contains("AUTH_SEND_NOT_READY"))
    }

    @Test
    fun codeScreenOffersTheWayOut() {
        val screens = readSource("java/xyz/prognoslabs/app/ui/Screens.kt")
        assertTrue(
            "the code screen must use the honest per-purpose line",
            screens.contains("otpScreenMessage(pending!!.email, purpose)")
        )
        assertTrue(
            "the reset code screen must offer account creation",
            screens.contains("No account yet? Create one")
        )
        assertTrue(
            "the verify code screen must offer log in",
            screens.contains("Already have an account? Log in")
        )
        assertTrue(
            "the forgot-password form must stay conditional",
            screens.contains("If an account exists, we will send a 6-digit code")
        )
    }
}
