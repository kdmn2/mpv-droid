package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpgTest {
    private val xml = """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE tv SYSTEM "xmltv.dtd">
<tv>
  <channel id="One.uk"><display-name>Channel One HD</display-name></channel>
  <channel id="two.uk"><display-name>Channel Two</display-name></channel>
  <programme start="20261216180000 +0100" stop="20261216190000 +0100" channel="One.uk">
    <title>Early</title><desc>ignored</desc>
  </programme>
  <programme start="20261216180000 +0000" stop="20261216190000 +0000" channel="One.uk">
    <title>News &amp; Weather</title>
  </programme>
  <programme start="20261216170000 +0000" stop="20261216190000 +0000" channel="two.uk">
    <title>Film</title>
  </programme>
</tv>"""

    private val byId = GroupMetadataEntry("u1", null, tvgId = "one.UK")
    private val byName = GroupMetadataEntry("u2", null, title = "channel two")

    private fun guide() = XmltvParser.parse(
        xml.byteInputStream(),
        listOf(byId, byName),
        XmltvParser.time("20261216000000")!!,
        XmltvParser.time("20261217000000")!!,
    )

    @Test
    fun timesHonourTheOffset() {
        assertEquals(XmltvParser.time("20261216170000"), XmltvParser.time("20261216180000 +0100"))
    }

    @Test
    fun matchesByIdThenByName() {
        val guide = guide()
        val at = XmltvParser.time("20261216173000")!!
        assertEquals("Early", guide.nowNext(byId, at)?.now?.title)
        assertEquals("News & Weather", guide.nowNext(byId, at)?.next?.title)
        assertEquals("Film", guide.nowNext(byName, at)?.now?.title)
        assertNull(guide.nowNext(GroupMetadataEntry("u3", null, title = "Other"), at))
    }

    @Test
    fun playlistHeaderAndTagsAreRead() {
        val metadata = PlaylistGroupParser.parse(
            "#EXTM3U url-tvg=\"http://h/g.xml.gz,http://h/b.xml\"\n" +
                "#EXTINF:-1 tvg-id=\"one.uk\" tvg-name=\"One\" group-title=\"News\",Channel One\n" +
                "http://h/1\n",
            "http://h/list.m3u",
        )
        assertEquals("http://h/g.xml.gz", metadata.epgUrl)
        assertEquals(
            GroupMetadataEntry("http://h/1", "News", "one.uk", "One", "Channel One"),
            metadata.entries.single(),
        )
    }
}

class EpgGuideCacheTest {
    @Test
    fun savedGuideAnswersLikeTheOriginal() {
        val guide = EpgGuide(
            mapOf("one" to listOf(Programme(10, 20, "Новости"), Programme(20, 30, "Film"))),
            mapOf("channelone" to "one"),
        )
        val bytes = java.io.ByteArrayOutputStream()
        guide.write(java.io.DataOutputStream(bytes))
        val copy = EpgGuide.read(java.io.DataInputStream(bytes.toByteArray().inputStream()))
        val entry = GroupMetadataEntry("u", null, null, null, "Channel One")
        assertEquals(guide.nowNext(entry, 15), copy.nowNext(entry, 15))
    }
}
