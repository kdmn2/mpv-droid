package dev.kdmn.mpvdroid.core

/** A channel the user marked, and the source it was marked in. */
data class Favorite(val url: String, val name: String, val source: Int) {
    /**
     * Its position in the loaded playlist, or null. The address decides; within
     * the source it came from the name is a fallback for changed addresses.
     */
    fun indexIn(urls: List<String>, names: List<String>, loadedSource: Int): Int? =
        urls.indexOf(url).takeIf { it >= 0 }
            ?: names.indexOf(name).takeIf { it >= 0 && loadedSource == source }
}
