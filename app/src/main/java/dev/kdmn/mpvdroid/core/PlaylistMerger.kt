package dev.kdmn.mpvdroid.core

/**
 * Joins several playlists into one M3U for the "All sources" list. Entries keep
 * their group, guide keys and per-stream options; relative addresses are
 * resolved against the playlist they came from.
 */
object PlaylistMerger {
    /** Header lines remembering the guide each playlist named. */
    const val EPG_PREFIX = "#MPVDROID-EPG-"

    /** With [dedupe], only the first entry of each name is kept: the bridge lists a game once per feed. */
    data class Source(val index: Int, val text: String, val baseUrl: String, val dedupe: Boolean = false)

    /** Null when no source had anything playable. */
    fun merge(sources: List<Source>): String? {
        val header = StringBuilder("#EXTM3U\n")
        val body = StringBuilder()
        for (source in sources) {
            val text = source.text.removePrefix("\uFEFF").trimStart()
            if (text.isEmpty() || text.startsWith("<")) continue
            val lines = text.lineSequence().map { it.trim() }
            // An HLS playlist is one stream, not a list of channels.
            if (lines.any { it.startsWith("#EXT-X", ignoreCase = true) }) {
                val name = "Source ${source.index + 1}"
                body.append("#EXTINF:-1 group-title=\"$name\",$name\n${source.baseUrl}\n")
                continue
            }
            val parsed = PlaylistGroupParser.parse(text, source.baseUrl)
            parsed.epgUrl?.let { header.append("$EPG_PREFIX${source.index}:$it\n") }
            var next = 0
            val seen = HashSet<String>()
            val options = ArrayList<String>()
            for (line in lines) {
                if (line.startsWith("#EXTVLCOPT", true) || line.startsWith("#KODIPROP", true)) {
                    options.add(line)
                } else if (line.isNotEmpty() && !line.startsWith("#")) {
                    val entry = parsed.entries.getOrNull(next++) ?: break
                    val name = (entry.title ?: entry.tvgName).orEmpty().trim().lowercase()
                    if (source.dedupe && name.isNotEmpty() && !seen.add(name)) {
                        options.clear()
                        continue
                    }
                    body.append("#EXTINF:-1")
                    attribute(body, "tvg-id", entry.tvgId)
                    attribute(body, "tvg-name", entry.tvgName)
                    attribute(body, "group-title", entry.group.orEmpty())
                    body.append(',').append(entry.title.orEmpty()).append('\n')
                    options.forEach { body.append(it).append('\n') }
                    options.clear()
                    body.append(entry.url).append('\n')
                }
            }
        }
        return if (body.isEmpty()) null else header.append(body).toString()
    }

    fun epgUrl(headerLines: Sequence<String>, source: Int): String? {
        val prefix = "$EPG_PREFIX$source:"
        return headerLines.takeWhile { !it.startsWith("#EXTINF") }
            .firstOrNull { it.startsWith(prefix) }
            ?.removePrefix(prefix)
    }

    private fun attribute(out: StringBuilder, name: String, value: String?) {
        if (value == null) return
        out.append(' ').append(name).append("=\"")
            .append(value.replace("\\", "").replace('"', '\'')).append('"')
    }
}
