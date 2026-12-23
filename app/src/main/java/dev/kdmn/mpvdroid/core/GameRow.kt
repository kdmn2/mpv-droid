package dev.kdmn.mpvdroid.core

/** How a channel's name is laid out in the list: a game shows one side per line. */
object GameRow {
    fun title(label: String): String {
        val teams = FollowedTeams.teamsIn(label)
        return if (teams.size == 2) "${teams[0]}\n${teams[1]}" else label
    }
}
