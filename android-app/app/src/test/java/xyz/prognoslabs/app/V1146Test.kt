package xyz.prognoslabs.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.AppConfig

class V1146Test {

    @Test fun withdrawUrlOpensWithdrawScreen() {
        assertEquals("https://prognoslabs.xyz/?withdraw=1", AppConfig.WITHDRAW_PAGE_URL)
        assertTrue(AppConfig.WITHDRAW_PAGE_URL.startsWith(AppConfig.LINK_PAGE_URL))
    }

    @Test fun versionIs1146() {
        assertEquals(61, BuildConfig.VERSION_CODE)
        assertEquals("1.1.51", BuildConfig.VERSION_NAME)
    }
}
