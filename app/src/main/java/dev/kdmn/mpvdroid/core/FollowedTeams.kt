package dev.kdmn.mpvdroid.core

/** Teams the user follows, matched against the names of games in the channel list. */
object FollowedTeams {
    private val SEPARATORS = Regex("""\s+(?:at|vs\.?|v|@|-|–|—)\s+""", RegexOption.IGNORE_CASE)

    /** The sides named in a title such as "San Francisco 49ers at Los Angeles Chargers". */
    fun teamsIn(title: String): List<String> {
        val parts = title.split(SEPARATORS).map { it.trim() }.filter { it.isNotEmpty() }
        return if (parts.size in 2..3) parts.take(2) else emptyList()
    }

    /** True when every word of a followed team appears, in order, as whole words in [title]. */
    fun matches(title: String, followed: Collection<String>): Boolean {
        if (followed.isEmpty()) return false
        val words = " ${normalize(title)} "
        return followed.any { team ->
            val wanted = normalize(team)
            wanted.isNotEmpty() && words.contains(" $wanted ")
        }
    }

    /** Games of followed teams, one channel per game: the first with each name wins. */
    fun channels(labels: List<String>, followed: Collection<String>): List<Int> {
        val seen = HashSet<String>()
        return labels.indices.filter { index ->
            matches(labels[index], followed) && seen.add(normalize(labels[index]))
        }
    }

    private fun normalize(text: String): String =
        text.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
            .trim().replace(Regex(" +"), " ")
}
