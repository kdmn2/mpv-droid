package dev.kdmn.mpvdroid.core

/**
 * Pure Back destinations for the player surfaces.
 *
 * Back from the player must never open the channel browser: doing that made
 * Back alternate between PLAYER and LIST forever. The browser remains
 * available from the transport and the playback menu.
 */
enum class PlayerBackDestination {
    CONFIRM_EXIT,
    URL_SCREEN,
}

enum class BrowserBackDestination {
    PLAYER,
    URL_SCREEN,
}

object BackRouting {
    /** A loaded stream leaves through an explicit exit confirmation. */
    fun fromPlayer(streamLoaded: Boolean): PlayerBackDestination =
        if (streamLoaded) {
            PlayerBackDestination.CONFIRM_EXIT
        } else {
            PlayerBackDestination.URL_SCREEN
        }

    /** The browser is an overlay on the player, so Back uncovers the stream. */
    fun fromBrowser(streamLoaded: Boolean): BrowserBackDestination =
        if (streamLoaded) {
            BrowserBackDestination.PLAYER
        } else {
            BrowserBackDestination.URL_SCREEN
        }
}