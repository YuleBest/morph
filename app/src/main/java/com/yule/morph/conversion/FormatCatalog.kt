package com.yule.morph.conversion

import java.util.Locale

enum class MediaKind {
    AUDIO,
    IMAGE
}

enum class AudioOutputFormat(
    val extension: String,
    val mimeType: String,
    val label: String,
    val shortName: String,
    val codecName: String,
    val containerName: String? = null,
    val defaultBitrate: String? = null,
    val supportsSampleRate: Boolean = true,
    val supportsChannels: Boolean = true
) {
    MP3("mp3", "audio/mpeg", "MP3", "MP3", "libmp3lame", defaultBitrate = "192k"),
    M4A("m4a", "audio/mp4", "M4A (AAC)", "M4A", "aac", containerName = "ipod", defaultBitrate = "192k"),
    FLAC("flac", "audio/flac", "FLAC 无损", "FLAC", "flac"),
    WAV("wav", "audio/wav", "WAV 16-bit", "WAV", "pcm_s16le"),
    WAV24("wav", "audio/wav", "WAV 24-bit 高解析", "WAV 24", "pcm_s24le"),
    OGG("ogg", "audio/ogg", "OGG (Vorbis)", "OGG", "libvorbis", containerName = "ogg", defaultBitrate = "192k"),
    OPUS("opus", "audio/opus", "OPUS", "OPUS", "libopus", containerName = "opus", defaultBitrate = "128k"),
    ALAC("m4a", "audio/mp4", "ALAC 苹果无损", "ALAC", "alac", containerName = "ipod"),
    AAC_RAW("aac", "audio/aac", "AAC 裸流 (.aac)", "AAC", "aac", containerName = "adts", defaultBitrate = "192k"),
    AC3("ac3", "audio/ac3", "AC3 杜比环绕", "AC3", "ac3", containerName = "ac3", defaultBitrate = "192k"),
    WMA("wma", "audio/x-ms-wma", "WMA", "WMA", "wmav2", containerName = "asf", defaultBitrate = "128k"),
    AIFF("aiff", "audio/aiff", "AIFF 无损", "AIFF", "pcm_s16be"),
    CAF("caf", "audio/x-caf", "CAF 音频 (Apple CoreAudio)", "CAF", "pcm_s16le", containerName = "caf"),
    AU("au", "audio/basic", "AU 音频 (.au)", "AU", "pcm_s16be", containerName = "au"),
    WAV_MULAW("wav", "audio/wav", "WAV 电话录音 (μ-law 8k)", "μ-law", "pcm_mulaw", containerName = "wav", supportsSampleRate = false, supportsChannels = false),
    WAV_ALAW("wav", "audio/wav", "WAV 电话录音 (A-law 8k)", "A-law", "pcm_alaw", containerName = "wav", supportsSampleRate = false, supportsChannels = false);

    val supportsBitrate: Boolean
        get() = defaultBitrate != null
}

enum class ImageOutputFormat(
    val extension: String,
    val mimeType: String,
    val label: String,
    val shortName: String,
    val supportsQuality: Boolean,
    val supportsAlpha: Boolean,
    val inSystemGallery: Boolean = true
) {
    JPG("jpg", "image/jpeg", "JPG", "JPG", supportsQuality = true, supportsAlpha = false),
    PNG("png", "image/png", "PNG", "PNG", supportsQuality = false, supportsAlpha = true),
    WEBP("webp", "image/webp", "WebP", "WebP", supportsQuality = true, supportsAlpha = true),
    BMP("bmp", "image/bmp", "BMP", "BMP", supportsQuality = false, supportsAlpha = false),
    TIFF("tiff", "image/tiff", "TIFF", "TIFF", supportsQuality = false, supportsAlpha = true, inSystemGallery = false),
    ICO("ico", "image/x-icon", "ICO 图标（多尺寸）", "ICO", supportsQuality = false, supportsAlpha = true, inSystemGallery = false),
    ICNS("icns", "image/icns", "ICNS 苹果图标（多尺寸）", "ICNS", supportsQuality = false, supportsAlpha = true, inSystemGallery = false),
    TGA("tga", "image/x-targa", "TGA 贴图", "TGA", supportsQuality = false, supportsAlpha = true, inSystemGallery = false),
    PCX("pcx", "image/x-pcx", "PCX 图像", "PCX", supportsQuality = false, supportsAlpha = false, inSystemGallery = false),
    QOI("qoi", "image/qoi", "QOI 快速无损", "QOI", supportsQuality = false, supportsAlpha = true, inSystemGallery = false),
    SGI("sgi", "image/x-sgi-rgb", "SGI 图像", "SGI", supportsQuality = false, supportsAlpha = true, inSystemGallery = false),
    PPM("ppm", "image/x-portable-pixmap", "PPM 位图", "PPM", supportsQuality = false, supportsAlpha = false, inSystemGallery = false),
    PGM("pgm", "image/x-portable-graymap", "PGM 灰度位图", "PGM", supportsQuality = false, supportsAlpha = false, inSystemGallery = false),
    PBM("pbm", "image/x-portable-bitmap", "PBM 二值位图", "PBM", supportsQuality = false, supportsAlpha = false, inSystemGallery = false),
    PAM("pam", "image/x-portable-arbitrarymap", "PAM 通用位图", "PAM", supportsQuality = false, supportsAlpha = true, inSystemGallery = false),
    JP2("jp2", "image/jp2", "JPEG 2000 (.jp2)", "JP2", supportsQuality = false, supportsAlpha = true, inSystemGallery = false)
}

enum class SpecialImageWorkflow(val label: String, val outputLabel: String) {
    GIF_TO_WEBP("GIF → 动态 WebP", "WebP 动图"),
    GIF_TO_FRAMES("GIF → 逐帧图片（ZIP）", "PNG 序列 ZIP"),
    IMAGES_TO_GIF("图片序列 → GIF 动图", "GIF 动图")
}

fun fileExtensionOf(fileName: String): String {
    val trimmed = fileName.trim().trimStart('.')
    val lastDot = trimmed.lastIndexOf('.')
    val raw = if (lastDot >= 0) trimmed.substring(lastDot + 1) else trimmed
    return raw.trim().lowercase(Locale.ROOT)
}

fun findAudioOutputFormat(extension: String): AudioOutputFormat? =
    AudioOutputFormat.entries.firstOrNull { it.extension == fileExtensionOf(extension) }
