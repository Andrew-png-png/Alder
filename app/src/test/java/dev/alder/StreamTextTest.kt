package dev.alder

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StreamTextTest {
    @Test fun p2pSourcesAreRejectedAndDirectStreamMetadataStillParses() {
        val p2p = JSONObject().put("name", "Torrentio 4k").put("infoHash", "65fc916711647cfe3a5ab0e3718f776414a5914f")
        assertNull(Stream.from(p2p, allowTorrents = true))
        assertNull(Stream.from(JSONObject().put("url", "magnet:?xt=urn:btih:abcdef")))
        assertNull(Stream.from(JSONObject().put("url", "https://example.org/file.torrent")))
        val direct = JSONObject().put("url", "https://example.org/video.mkv")
            .put("title", "Night of the Living Dead 1968 2160p BluRay · 4.35 GB")
        val s = requireNotNull(Stream.from(direct))
        assertEquals(4_350_000_000L, s.size)
        assertEquals(812_000_000L, sizeIn("1080p · 812 MB · 10 MB/s"))
        assertEquals(0L, sizeIn("no size here"))
    }

    @Test fun audioReadsFormatAndChannels() {
        assertEquals("DD+ 5.1", audioSummary("movie.2160p.web-dl.ddp5.1.atmos-x".replace("atmos", "")))
        assertEquals("Atmos 7.1", audioSummary("truehd.7.1.atmos"))
        assertEquals("AAC 2.0", audioSummary("x265.10bit.aac2.0"))
        assertEquals("DTS-HD 5.1", audioSummary("dts-hd.ma.5.1"))
        assertEquals("FLAC Mono", audioSummary("h265.sdr.flac.mono"))
        assertNull(audioSummary("2160p bluray x265"))
    }

    @Test fun debridTagSaysCachedOrNot() {
        assertEquals("RD ⚡", Debrid("Real-Debrid", "RD", true).tag)
        assertEquals("RD ⏳", Debrid("Real-Debrid", "RD", false).tag)
        assertEquals("RD", Debrid("Real-Debrid", "RD", null).tag)
    }
}
