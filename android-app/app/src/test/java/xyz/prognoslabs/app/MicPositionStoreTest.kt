package xyz.prognoslabs.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.prognoslabs.app.data.MicPosition
import xyz.prognoslabs.app.data.MicPositionStore

/**
 * v1.1.52: the microphone position setting round-trips through
 * the prefs store. Nothing stored reads Tab bar (the default);
 * a written Header reads back as Header from a fresh store
 * instance, which is what an app restart does.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MicPositionStoreTest {

    @Test
    fun micPositionRoundTripsThroughPrefs() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MicPositionStore(context)

        // Default with nothing stored: Tab bar.
        assertEquals(MicPosition.TAB_BAR, store.position.first())

        store.setPosition(MicPosition.HEADER)

        // A fresh store instance, as after a restart, reads the
        // written choice back.
        val restarted = MicPositionStore(context)
        assertEquals(MicPosition.HEADER, restarted.position.first())

        restarted.setPosition(MicPosition.TAB_BAR)
        assertEquals(MicPosition.TAB_BAR, MicPositionStore(context).position.first())
    }

    @Test
    fun unknownCodesFallBackToTabBar() {
        assertEquals(MicPosition.TAB_BAR, MicPosition.fromCode(null))
        assertEquals(MicPosition.TAB_BAR, MicPosition.fromCode(""))
        assertEquals(MicPosition.TAB_BAR, MicPosition.fromCode("sideways"))
        assertEquals(MicPosition.TAB_BAR, MicPosition.fromCode("tab_bar"))
        assertEquals(MicPosition.HEADER, MicPosition.fromCode("header"))
    }
}
