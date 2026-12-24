package com.yule.morph.conversion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistAndPaletteTest {
    @Test
    fun playlistsConvertAcrossM3uPlsAndXspf() {
        val m3u = """
            #EXTM3U
            #EXTINF:245,第一首歌
            file:///music/a.mp3
            #EXTINF:130,Second Track
            http://example.com/stream
        """.trimIndent()

        val tracks = PlaylistCodec.parse(m3u, PlaylistFormat.M3U)
        assertEquals(2, tracks.size)
        assertEquals("第一首歌", tracks[0].title)
        assertEquals(245, tracks[0].durationSeconds)

        val plsText = PlaylistCodec.serialize(tracks, PlaylistFormat.PLS)
        val fromPls = PlaylistCodec.parse(plsText, PlaylistFormat.PLS)
        assertEquals(tracks.map { it.location }, fromPls.map { it.location })
        assertEquals("第一首歌", fromPls[0].title)

        val xspf = PlaylistCodec.serialize(tracks, PlaylistFormat.XSPF)
        assertEquals(PlaylistFormat.XSPF, PlaylistCodec.detectFormat(xspf, "xspf"))
        val fromXspf = PlaylistCodec.parse(xspf, PlaylistFormat.XSPF)
        assertEquals(2, fromXspf.size)
        assertEquals("http://example.com/stream", fromXspf[1].location)
    }

    @Test
    fun palettesRoundTripAllFormatsAndJascInput() {
        val colors = listOf(PaletteColor(255, 0, 0), PaletteColor(0, 128, 255), PaletteColor(16, 32, 48))
        for (fmt in PaletteFormat.entries) {
            val encoded = PaletteCodec.serialize(colors, fmt)
            val decoded = PaletteCodec.parse(encoded, fmt)
            assertEquals("Failed for $fmt", colors, decoded)
        }

        val jasc = "JASC-PAL\n0100\n2\n255 0 0\n0 128 255\n"
        assertEquals(PaletteFormat.PAL, PaletteCodec.detectFormat(jasc.toByteArray(), "pal"))
        val fromJasc = PaletteCodec.parse(jasc.toByteArray(), PaletteFormat.PAL)
        assertEquals(listOf(PaletteColor(255, 0, 0), PaletteColor(0, 128, 255)), fromJasc)

        assertEquals(PaletteColor(255, 128, 0), PaletteColor.fromHex("#ff8000"))
    }

    @Test
    fun newFormatsAreDetectedByDetector() {
        val gpl = PaletteCodec.serialize(listOf(PaletteColor(1, 2, 3)), PaletteFormat.GPL)
        assertEquals(SourceFormat.PAL_GPL, FormatDetector.detect(gpl, "p.gpl").format)
        assertEquals(SourceFormat.PAL_RIFF, FormatDetector.detect(PaletteCodec.serialize(listOf(PaletteColor(1, 2, 3)), PaletteFormat.PAL), "p.pal").format)
        assertEquals(SourceFormat.M3U, FormatDetector.detect("#EXTM3U\n#EXTINF:10,a\na.mp3".toByteArray(), "x.txt").format)
    }
}
