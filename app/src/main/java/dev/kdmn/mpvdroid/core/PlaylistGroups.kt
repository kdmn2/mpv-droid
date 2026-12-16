package dev.kdmn.mpvdroid.core

import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/** One parsed playlist entry. The URL is the key used for exact matching. */
data class GroupMetadataEntry(
    val url: String,
    val group: String?,
    /** Guide matching keys: `tvg-id`, `tvg-name` and the entry title. */
    val tvgId: String? = null,
    val tvgName: String? = null,
    val title: String? = null,
)

/** Metadata extracted from a playlist, in its original entry order. */
data class PlaylistGroupMetadata(
    val entries: List<GroupMetadataEntry>,
    /** The guide URL named by the playlist header, if any. */
    val epgUrl: String? = null,
)

/**
 * Extracts optional group names from an M3U playlist.
 *
 * Only entry metadata is interpreted. HLS playlists are deliberately ignored:
 * an `#EXT-X` line means this is a media playlist whose URLs are segments, not
 * channels, so no metadata is returned.
 *
 * Absolute URLs are preserved byte-for-byte (apart from surrounding whitespace)
 * because mpv uses the playlist entry text as its playlist filename. A relative
 * URL is resolved against [baseUrl], which must be the final response URL after
 * redirects. Query strings, fragments and embedded credentials are never
 * stripped.
 */
object PlaylistGroupParser {
    private const val MAX_TEXT_LENGTH = 16 * 1024 * 1024
    private const val MAX_ENTRIES = 20_000
    private const val MAX_GROUP_LENGTH = 120

    private val uriCredentials = '@'
    private val unsafeSchemes = listOf(
        "http:", "https:", "file:", "rtsp:", "rtmp:", "udp:", "tcp:", "ftp:",
    )

    fun parse(text: String, baseUrl: String): PlaylistGroupMetadata {
        if (text.length > MAX_TEXT_LENGTH) return PlaylistGroupMetadata(emptyList())

        val source = text.removePrefix("\uFEFF")
        if (source.isEmpty()) return PlaylistGroupMetadata(emptyList())

        val baseUri = runCatching { URI(baseUrl.trim()) }.getOrNull()
        val entries = ArrayList<GroupMetadataEntry>()

        // A pending #EXTINF describes the next stream URL. #EXTGRP acts both as
        // an override for the pending entry and as a section group for entries
        // that follow it, which handles both common layouts found in IPTV lists.
        var pendingEntry = false
        var entryGroupSpecified = false
        var entryGroup: String? = null
        var pendingGroupOverride = false
        var pendingGroup: String? = null
        var sectionGroup: String? = null
        var epgUrl: String? = null
        var tvgId: String? = null
        var tvgName: String? = null
        var title: String? = null

        for (rawLine in source.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            if (line.startsWith("#")) {
                if (line.startsWith("#EXT-X", ignoreCase = true)) {
                    // HLS media playlist: every URL is a segment, never a channel.
                    return PlaylistGroupMetadata(emptyList())
                }

                if (line.startsWith("#EXTM3U", ignoreCase = true)) {
                    val header = line.substring("#EXTM3U".length)
                    val named = attribute(header, "url-tvg") ?: attribute(header, "x-tvg-url")
                    // Several guides may be listed; the first one is used.
                    epgUrl = named?.substringBefore(',')?.trim()?.takeIf { it.isNotEmpty() }
                        ?.let { resolveUrl(it, baseUri) }
                    continue
                }

                val extinf = directivePayload(line, "#EXTINF")
                if (extinf != null) {
                    pendingEntry = true
                    entryGroupSpecified = false
                    entryGroup = null
                    pendingGroupOverride = false
                    pendingGroup = null

                    val head = attributesBeforeTitle(extinf)
                    tvgId = attribute(head, "tvg-id")?.trim()?.takeIf { it.isNotEmpty() }
                    tvgName = attribute(head, "tvg-name")?.trim()?.takeIf { it.isNotEmpty() }
                    title = extinf.substring(head.length).removePrefix(",").trim()
                        .takeIf { it.isNotEmpty() }

                    val rawGroup = attribute(head, "group-title")
                    if (rawGroup != null) {
                        entryGroupSpecified = true
                        entryGroup = sanitizeGroup(rawGroup)
                    }
                    continue
                }

                val extgrp = directivePayload(line, "#EXTGRP")
                if (extgrp != null) {
                    val group = sanitizeGroup(extgrp)
                    if (pendingEntry) {
                        pendingGroupOverride = true
                        pendingGroup = group
                    }
                    sectionGroup = group
                }
                continue
            }

            if (entries.size >= MAX_ENTRIES) break

            val group = when {
                pendingEntry && entryGroupSpecified -> entryGroup
                pendingGroupOverride -> pendingGroup
                else -> sectionGroup
            }
            entries.add(
                GroupMetadataEntry(resolveUrl(line, baseUri), group, tvgId, tvgName, title),
            )
            tvgId = null
            tvgName = null
            title = null

            pendingEntry = false
            entryGroupSpecified = false
            entryGroup = null
            pendingGroupOverride = false
            pendingGroup = null
        }

        return PlaylistGroupMetadata(entries, epgUrl)
    }

    /**
     * Cleans a group name for display and preference storage.
     *
     * Control characters are collapsed to a single space. Values that could
     * expose URI credentials (a URL, userinfo or an unsafe scheme) are rejected
     * outright. A missing/empty group maps to null, which the UI renders as
     * "Ungrouped"; long values are capped, never rejected.
     */
    internal fun sanitizeGroup(raw: String?): String? {
        if (raw == null) return null

        val cleaned = StringBuilder(raw.length)
        var pendingSpace = false
        for (character in raw) {
            if (character.isISOControl() || character.isWhitespace()) {
                pendingSpace = cleaned.isNotEmpty()
                continue
            }
            if (pendingSpace) {
                cleaned.append(' ')
                pendingSpace = false
            }
            cleaned.append(character)
        }

        val value = cleaned.toString()
        if (value.isEmpty()) return null
        if (value.contains("://")) return null
        if (value.contains(uriCredentials)) return null
        if (value.startsWith("//")) return null

        val lower = value.lowercase()
        if (unsafeSchemes.any { lower.startsWith(it) }) return null

        return if (value.length > MAX_GROUP_LENGTH) {
            value.take(MAX_GROUP_LENGTH).trimEnd()
        } else {
            value
        }
    }

    private fun directivePayload(line: String, name: String): String? {
        if (!line.startsWith(name, ignoreCase = true)) return null
        if (line.length == name.length) return ""
        if (line[name.length] != ':') return null
        return line.substring(name.length + 1)
    }

    /**
     * Returns the raw value of [name], or null when the attribute is absent. An
     * explicitly empty attribute returns an empty string so that an empty
     * group-title can override an inherited section group.
     */
    private fun attribute(head: String, name: String): String? {
        var index = 0

        while (index < head.length) {
            while (index < head.length && head[index].isWhitespace()) index++
            if (index >= head.length) break

            val keyStart = index
            while (index < head.length &&
                !head[index].isWhitespace() &&
                head[index] != '='
            ) {
                index++
            }
            val key = head.substring(keyStart, index)

            while (index < head.length && head[index].isWhitespace()) index++
            if (index >= head.length || head[index] != '=') {
                // Duration or other bare token; the outer loop skips the gap.
                continue
            }
            index++

            while (index < head.length && head[index].isWhitespace()) index++
            val value = if (index < head.length && (head[index] == '"' || head[index] == '\'')) {
                readQuotedValue(head, index)
            } else {
                readUnquotedValue(head, index)
            }

            if (key.equals(name, ignoreCase = true)) return value.first
            index = value.second
        }

        return null
    }

    private fun readQuotedValue(source: String, quoteIndex: Int): Pair<String, Int> {
        val quote = source[quoteIndex]
        val builder = StringBuilder()
        var index = quoteIndex + 1
        while (index < source.length) {
            val character = source[index]
            if (character == '\\' && index + 1 < source.length) {
                builder.append(source[index + 1])
                index += 2
                continue
            }
            if (character == quote) return builder.toString() to (index + 1)
            builder.append(character)
            index++
        }
        return builder.toString() to index
    }

    private fun readUnquotedValue(source: String, start: Int): Pair<String, Int> {
        var index = start
        while (index < source.length && !source[index].isWhitespace()) index++
        return source.substring(start, index) to index
    }

    /** Everything before the first comma outside quotes. */
    private fun attributesBeforeTitle(extinf: String): String {
        var quote: Char? = null
        var escaped = false
        for (index in extinf.indices) {
            val character = extinf[index]
            if (escaped) {
                escaped = false
                continue
            }
            if (quote != null) {
                if (character == '\\') {
                    escaped = true
                } else if (character == quote) {
                    quote = null
                }
                continue
            }
            when (character) {
                '"', '\'' -> quote = character
                ',' -> return extinf.substring(0, index)
            }
        }
        return extinf
    }

    private fun resolveUrl(raw: String, baseUri: URI?): String {
        val value = raw.trim()
        if (value.isEmpty() || baseUri == null) return value

        val relative = runCatching { URI(value) }.getOrNull() ?: return value
        // Absolute URLs stay exactly as written: mpv uses this text as its key.
        if (relative.isAbsolute) return value
        return runCatching { baseUri.resolve(relative).toString() }.getOrDefault(value)
    }
}

/**
 * Maps mpv playlist URLs to metadata groups by exact URL, using occurrence order
 * only within identical URLs. A playlist URL with no metadata counterpart stays
 * null, so the UI shows it as "Ungrouped" rather than guessing by position.
 */
object PlaylistGroupMatcher {
    fun groupsFor(
        playlistUrls: List<String>,
        metadata: PlaylistGroupMetadata,
    ): List<String?> = entriesFor(playlistUrls, metadata).map { it?.group }

    fun entriesFor(
        playlistUrls: List<String>,
        metadata: PlaylistGroupMetadata,
    ): List<GroupMetadataEntry?> {
        val entriesByUrl = HashMap<String, MutableList<GroupMetadataEntry>>()
        for (entry in metadata.entries) {
            entriesByUrl.getOrPut(entry.url) { ArrayList() }.add(entry)
        }

        val used = HashMap<String, Int>()
        return playlistUrls.map { url ->
            val entries = entriesByUrl[url] ?: return@map null
            val index = used[url] ?: 0
            if (index >= entries.size) return@map null
            used[url] = index + 1
            entries[index]
        }
    }
}

/** One canonical mpv playlist position with its optional group. */
data class PlaylistGroupItem(val index: Int, val group: String?)

/** A display section. [name] is null for ungrouped entries. */
data class PlaylistGroupSection(
    val name: String?,
    val displayName: String,
    val items: List<PlaylistGroupItem>,
)

/**
 * Pure grouping helpers for the channel list.
 *
 * Every item keeps its original [PlaylistGroupItem.index]; filtering or
 * grouping for display never rewrites the position used with mpv.
 */
object PlaylistGroupLayout {
    const val UNGROUPED_LABEL = "Ungrouped"

    fun displayName(group: String?): String = group ?: UNGROUPED_LABEL

    fun items(
        playlistUrls: List<String>,
        metadata: PlaylistGroupMetadata,
    ): List<PlaylistGroupItem> {
        val groups = PlaylistGroupMatcher.groupsFor(playlistUrls, metadata)
        return playlistUrls.indices.map { index ->
            PlaylistGroupItem(index = index, group = groups[index])
        }
    }

    fun visibleItems(
        playlistUrls: List<String>,
        metadata: PlaylistGroupMetadata,
        hiddenGroups: Set<String> = emptySet(),
        showUngrouped: Boolean = true,
    ): List<PlaylistGroupItem> = items(playlistUrls, metadata).filter { item ->
        val visibleGroup = item.group == null || item.group !in hiddenGroups
        visibleGroup && (item.group != null || showUngrouped)
    }

    /**
     * Sections in first-appearance order, including the null/Ungrouped section
     * at the position where it first occurs. Duplicate group names share one
     * section and unknown hidden names are simply ignored.
     */
    fun sections(
        playlistUrls: List<String>,
        metadata: PlaylistGroupMetadata,
        hiddenGroups: Set<String> = emptySet(),
        showUngrouped: Boolean = true,
    ): List<PlaylistGroupSection> {
        val grouped = LinkedHashMap<String?, MutableList<PlaylistGroupItem>>()
        for (item in visibleItems(playlistUrls, metadata, hiddenGroups, showUngrouped)) {
            grouped.getOrPut(item.group) { ArrayList() }.add(item)
        }

        return grouped.map { (name, items) ->
            PlaylistGroupSection(
                name = name,
                displayName = displayName(name),
                items = items,
            )
        }
    }
}

/**
 * Pure preference-set update used by GroupSettingsStore. Kept separate so the
 * decision logic is testable without Android.
 */
internal object GroupVisibility {
    fun sanitize(group: String?): String? = PlaylistGroupParser.sanitizeGroup(group)

    fun withVisible(
        hiddenGroups: Set<String>,
        group: String,
        visible: Boolean,
    ): Set<String>? {
        val safe = sanitize(group) ?: return null
        return if (visible) hiddenGroups - safe else hiddenGroups + safe
    }
}

/** Decodes a fetched playlist body without adding any logging or URL output. */
internal object PlaylistGroupText {
    fun decode(bytes: ByteArray): String {
        val offset = if (
            bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            3
        } else {
            0
        }

        if (offset >= bytes.size) return ""

        return try {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset))
                .toString()
        } catch (_: CharacterCodingException) {
            String(bytes, offset, bytes.size - offset, StandardCharsets.ISO_8859_1)
        }
    }
}