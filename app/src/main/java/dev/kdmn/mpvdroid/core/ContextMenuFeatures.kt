package dev.kdmn.mpvdroid.core

/**
 * User-selectable entries in the playback menu.
 *
 * [id] is the stable key written to preferences. Never rename an existing id:
 * doing so would make a previously hidden entry visible again on upgrade.
 * The list order is the display order used by the menu.
 */
enum class ContextMenuFeature(val id: String) {
    AUDIO("audio"),
    SUBTITLES("subtitles"),
    VIDEO("video"),
    CHANNELS("channels"),
    SECOND_STREAM("second_stream"),
    STREAM_INFORMATION("stream_information"),
    STATISTICS("statistics"),
    ;

    companion object {
        /** New installs start with every menu entry visible. */
        val DEFAULT_VISIBLE: Set<ContextMenuFeature> = entries.toSet()

        /** Resolves a persisted id; unknown or missing ids are ignored. */
        fun fromId(id: String?): ContextMenuFeature? {
            val value = id?.trim() ?: return null
            return entries.firstOrNull { it.id == value }
        }

        /** Visible entries in stable display order, regardless of set order. */
        fun visible(hidden: Set<ContextMenuFeature>): List<ContextMenuFeature> =
            entries.filterNot { it in hidden }

        /** Converts persisted ids to known features, silently dropping unknown keys. */
        fun hiddenFromIds(ids: Set<String>): Set<ContextMenuFeature> =
            ids.mapNotNull(::fromId).toSet()
    }
}