package dev.kdmn.mpvdroid

import dev.kdmn.mpvdroid.core.FollowedTeams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FollowedTeamsTest {
    @Test
    fun readsBothSidesOfAGame() {
        assertEquals(
            listOf("San Francisco 49ers", "Los Angeles Chargers"),
            FollowedTeams.teamsIn("San Francisco 49ers at Los Angeles Chargers"),
        )
        assertEquals(listOf("Arsenal", "Chelsea"), FollowedTeams.teamsIn("Arsenal vs. Chelsea"))
        assertEquals(listOf("Lakers", "Celtics"), FollowedTeams.teamsIn("Lakers @ Celtics"))
    }

    @Test
    fun aChannelThatIsNotAGameHasNoTeams() {
        assertEquals(emptyList<String>(), FollowedTeams.teamsIn("NFL Network"))
        assertEquals(emptyList<String>(), FollowedTeams.teamsIn("Sky Sports F1"))
    }

    @Test
    fun matchesWholeWordsOnly() {
        val game = "San Francisco 49ers at Los Angeles Chargers"
        assertTrue(FollowedTeams.matches(game, listOf("49ers")))
        assertTrue(FollowedTeams.matches(game, listOf("los angeles chargers")))
        assertTrue(FollowedTeams.matches(game, listOf("San Francisco 49ers")))
        assertFalse(FollowedTeams.matches(game, listOf("Angels")))
        assertFalse(FollowedTeams.matches("Super Bowl 349ers", listOf("49ers")))
        assertFalse(FollowedTeams.matches(game, emptyList()))
        assertFalse(FollowedTeams.matches(game, listOf("  ")))
    }

    @Test
    fun oneChannelPerGame() {
        val labels = listOf("A at B", "49ers at Rams", "49ers at Rams", "NFL Network", "Giants at 49ers")
        assertEquals(listOf(1, 4), FollowedTeams.channels(labels, listOf("49ers")))
    }
}
