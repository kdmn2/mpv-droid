package dev.kdmn.mpvdroid.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.StringReader
import java.util.GregorianCalendar
import java.util.TimeZone
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

data class Programme(val start: Long, val stop: Long, val title: String)

data class NowNext(val now: Programme?, val next: Programme?)

/** Programmes for the channels of one playlist. Times are epoch milliseconds. */
class EpgGuide(
    private val programmes: Map<String, List<Programme>>,
    private val idsByName: Map<String, String>,
) {
    val isEmpty: Boolean get() = programmes.isEmpty()

    /** Compact form of the already filtered guide, to show it at once next time. */
    fun write(out: DataOutputStream) {
        out.writeInt(programmes.size)
        programmes.forEach { (id, list) ->
            out.writeUTF(id)
            out.writeInt(list.size)
            list.forEach {
                out.writeLong(it.start)
                out.writeLong(it.stop)
                out.writeUTF(it.title)
            }
        }
        out.writeInt(idsByName.size)
        idsByName.forEach { (name, id) ->
            out.writeUTF(name)
            out.writeUTF(id)
        }
    }

    /** Matches on `tvg-id` first, then on the channel's names. */
    fun nowNext(entry: GroupMetadataEntry, time: Long): NowNext? {
        val list = entry.tvgId?.let { programmes[it.lowercase()] }
            ?: listOfNotNull(entry.tvgName, entry.title)
                .firstNotNullOfOrNull { name -> idsByName[normalize(name)]?.let(programmes::get) }
            ?: return null
        val now = list.lastOrNull { it.start <= time && time < it.stop }
        val next = list.firstOrNull { it.start > time }
        return if (now == null && next == null) null else NowNext(now, next)
    }

    companion object {
        fun read(input: DataInputStream): EpgGuide {
            val programmes = HashMap<String, List<Programme>>()
            repeat(input.readInt()) {
                val id = input.readUTF()
                programmes[id] = List(input.readInt()) {
                    Programme(input.readLong(), input.readLong(), input.readUTF())
                }
            }
            val idsByName = HashMap<String, String>()
            repeat(input.readInt()) { idsByName[input.readUTF()] = input.readUTF() }
            return EpgGuide(programmes, idsByName)
        }

        fun normalize(name: String): String =
            name.lowercase().filter { it.isLetterOrDigit() || it == '+' }
    }
}

/**
 * Streaming XMLTV reader. Only the wanted channels and the programmes that
 * overlap the time window are kept, because guide files are often very large.
 */
object XmltvParser {
    private const val MAX_BYTES = 400L * 1024 * 1024
    private const val MAX_PROGRAMMES = 150_000
    private const val MAX_TEXT = 200

    fun parse(
        input: InputStream,
        entries: List<GroupMetadataEntry>,
        from: Long,
        to: Long,
    ): EpgGuide {
        val wantedIds = entries.mapNotNullTo(HashSet()) { it.tvgId?.lowercase() }
        val wantedNames = HashSet<String>()
        for (entry in entries) {
            entry.tvgName?.let { wantedNames.add(EpgGuide.normalize(it)) }
            entry.title?.let { wantedNames.add(EpgGuide.normalize(it)) }
        }
        wantedNames.remove("")

        val idsByName = HashMap<String, String>()
        val programmes = HashMap<String, MutableList<Programme>>()

        val handler = object : DefaultHandler() {
            private var channelId: String? = null
            private var programmeId: String? = null
            private var start = 0L
            private var stop = 0L
            private var title: String? = null
            private var text: StringBuilder? = null
            private var count = 0

            // Never fetch the DTD or any other external entity.
            override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
                InputSource(StringReader(""))

            override fun startElement(uri: String?, local: String?, name: String, attrs: Attributes) {
                when (name) {
                    "channel" -> channelId = attrs.getValue("id")?.trim()?.lowercase()
                    "programme" -> {
                        val id = attrs.getValue("channel")?.trim()?.lowercase() ?: return
                        if (id !in wantedIds && id !in idsByName.values) return
                        start = time(attrs.getValue("start")) ?: return
                        stop = time(attrs.getValue("stop")) ?: (start + 60 * 60 * 1000L)
                        if (stop <= from || start >= to) return
                        programmeId = id
                        title = null
                    }
                    "display-name" -> if (channelId != null) text = StringBuilder()
                    "title" -> if (programmeId != null && title == null) text = StringBuilder()
                }
            }

            override fun characters(chars: CharArray, offset: Int, length: Int) {
                val builder = text ?: return
                if (builder.length < MAX_TEXT) builder.append(chars, offset, length)
            }

            override fun endElement(uri: String?, local: String?, name: String) {
                when (name) {
                    "display-name" -> {
                        val id = channelId
                        val key = text?.let { EpgGuide.normalize(it.toString()) }
                        if (id != null && key != null && key in wantedNames) {
                            idsByName.getOrPut(key) { id }
                        }
                        text = null
                    }
                    "title" -> {
                        if (programmeId != null && title == null) {
                            title = text?.toString()?.trim()
                        }
                        text = null
                    }
                    "channel" -> channelId = null
                    "programme" -> {
                        val id = programmeId ?: return
                        programmeId = null
                        val label = title?.takeIf { it.isNotEmpty() } ?: return
                        if (count++ >= MAX_PROGRAMMES) return
                        programmes.getOrPut(id) { ArrayList() }.add(Programme(start, stop, label))
                    }
                }
            }
        }

        SAXParserFactory.newInstance().newSAXParser().parse(Bounded(input), handler)
        programmes.values.forEach { list -> list.sortBy { it.start } }
        return EpgGuide(programmes, idsByName)
    }

    /** XMLTV time: `yyyyMMddHHmm[ss] [+-HHmm]`; no offset means UTC. */
    fun time(raw: String?): Long? {
        val value = raw?.trim() ?: return null
        val digits = value.takeWhile { it.isDigit() }
        if (digits.length < 12) return null
        fun part(from: Int, to: Int) = digits.substring(from, to).toInt()
        val calendar = GregorianCalendar(TimeZone.getTimeZone("UTC"))
        calendar.clear()
        calendar.set(
            part(0, 4), part(4, 6) - 1, part(6, 8), part(8, 10), part(10, 12),
            if (digits.length >= 14) part(12, 14) else 0,
        )
        var millis = calendar.timeInMillis
        val zone = value.substring(digits.length).trim()
        if (zone.length >= 5 && (zone[0] == '+' || zone[0] == '-')) {
            val hours = zone.substring(1, 3).toIntOrNull() ?: return null
            val minutes = zone.substring(3, 5).toIntOrNull() ?: return null
            val offset = (hours * 60 + minutes) * 60_000L
            millis += if (zone[0] == '+') -offset else offset
        }
        return millis
    }

    private class Bounded(input: InputStream) : FilterInputStream(input) {
        private var total = 0L

        override fun read(): Int = super.read().also { if (it >= 0) count(1) }

        override fun read(b: ByteArray, off: Int, len: Int): Int =
            super.read(b, off, len).also { if (it > 0) count(it) }

        private fun count(read: Int) {
            total += read
            if (total > MAX_BYTES) throw IOException("Guide too large")
        }
    }
}
