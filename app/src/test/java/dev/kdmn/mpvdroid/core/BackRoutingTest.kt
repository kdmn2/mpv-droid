package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Test

class BackRoutingTest {

    @Test
    fun playerWithStreamAsksBeforeExiting() {
        assertEquals(
            PlayerBackDestination.CONFIRM_EXIT,
            BackRouting.fromPlayer(streamLoaded = true),
        )
    }

    @Test
    fun playerWithoutStreamFallsBackToUrlScreen() {
        assertEquals(
            PlayerBackDestination.URL_SCREEN,
            BackRouting.fromPlayer(streamLoaded = false),
        )
    }

    @Test
    fun browserWithStreamReturnsToPlayer() {
        assertEquals(
            BrowserBackDestination.PLAYER,
            BackRouting.fromBrowser(streamLoaded = true),
        )
    }

    @Test
    fun browserWithoutStreamFallsBackToUrlScreen() {
        assertEquals(
            BrowserBackDestination.URL_SCREEN,
            BackRouting.fromBrowser(streamLoaded = false),
        )
    }

    @Test
    fun playerBackNeverEntersTheBrowserCycle() {
        // The old PLAYER -> LIST -> PLAYER loop cannot be expressed by the
        // model: every loaded-stream player Back asks for confirmation.
        assertEquals(
            PlayerBackDestination.CONFIRM_EXIT,
            BackRouting.fromPlayer(streamLoaded = true),
        )
        assertEquals(
            BrowserBackDestination.PLAYER,
            BackRouting.fromBrowser(streamLoaded = true),
        )
    }

    @Test
    fun urlScreenOpenedFromAStreamReturnsToIt() {
        assertEquals(UrlBackDestination.PLAYER, BackRouting.fromUrlScreen(streamLoaded = true))
        assertEquals(UrlBackDestination.EXIT_APP, BackRouting.fromUrlScreen(streamLoaded = false))
    }
}
