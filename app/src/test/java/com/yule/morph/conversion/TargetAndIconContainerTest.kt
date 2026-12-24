package com.yule.morph.conversion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TargetAndIconContainerTest {
    private val png1 = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4)
    private val png2 = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 5, 6, 7, 8, 9, 10)

    @Test
    fun icnsRoundTripExtractsLargestEmbeddedPng() {
        val packed = IcnsCodec.pack(listOf(png1, png2), listOf(16, 512))
        assertEquals('i'.code.toByte(), packed[0])
        assertEquals('c'.code.toByte(), packed[1])
        // Big-endian total size
        assertEquals(packed.size, ((packed[4].toInt() and 0xFF) shl 24) or ((packed[5].toInt() and 0xFF) shl 16) or ((packed[6].toInt() and 0xFF) shl 8) or (packed[7].toInt() and 0xFF))

        val extracted = IcnsCodec.extractLargestPng(packed)
        assertNotNull(extracted)
        assertEquals(png2.size, extracted!!.size)
        assertEquals(png2.last(), extracted.last())
    }

    @Test
    fun catalogSearchFindsToolsByChineseAndFormatKeywords() {
        val mp3Results = TargetCatalog.search("mp3")
        assertTrue(mp3Results.any { it.targetToken == "MP3" })

        val pdfSearch = TargetCatalog.search("pdf 图片")
        assertTrue(pdfSearch.any { it.mode.name == "PDF_TO_IMAGES" || it.mode.name == "IMAGES_TO_PDF" })

        val iconSearch = TargetCatalog.search("苹果图标")
        assertTrue(iconSearch.any { it.targetToken == "ICNS" })
    }

    @Test
    fun recommendedTargetsPreferPeerFormatsOverIdentity() {
        val mp3Recs = TargetCatalog.recommendedTargets(listOf(SourceFormat.MP3))
        assertTrue(mp3Recs.isNotEmpty())
        assertTrue(mp3Recs.first().targetToken != "MP3")
        assertTrue(mp3Recs.none { it.mode == com.yule.morph.job.ConversionMode.SUBTITLE })

        val xlsxRecs = TargetCatalog.recommendedTargets(listOf(SourceFormat.XLSX))
        assertTrue(xlsxRecs.any { it.targetToken == "csv" })

        val pdfRecs = TargetCatalog.recommendedTargets(listOf(SourceFormat.PDF))
        assertTrue(pdfRecs.take(2).all { it.mode == com.yule.morph.job.ConversionMode.PDF_TO_IMAGES })
        assertTrue(pdfRecs.any { it.id == "pdf_merge" })

        val srtRecs = TargetCatalog.recommendedTargets(listOf(SourceFormat.SRT))
        assertTrue(srtRecs.first().targetToken != "srt")
    }

    @Test
    fun videoSourceOffersAudioExtractionAndGif() {
        val recs = TargetCatalog.recommendedTargets(listOf(SourceFormat.MP4))
        assertTrue(recs.any { it.mode == com.yule.morph.job.ConversionMode.AUDIO })
        assertTrue(recs.any { it.id == "video_gif" })
        assertFalse(recs.any { it.mode == com.yule.morph.job.ConversionMode.PDF_TO_IMAGES })
    }

    @Test
    fun multipleMixedSourcesTakeCompatibleIntersection() {
        val mixed = listOf(SourceFormat.JPG, SourceFormat.PDF)
        val recs = TargetCatalog.recommendedTargets(mixed)
        assertTrue(recs.all { TargetCatalog.isCompatible(it, SourceFormat.JPG) && TargetCatalog.isCompatible(it, SourceFormat.PDF) })
        assertEquals(recs.size, recs.distinctBy { it.id }.size)
    }
}
