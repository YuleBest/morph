package com.yule.morph.conversion

import java.util.Locale

enum class MediaKind {
    AUDIO,
    IMAGE
}

/**
 * Audio formats Morph can encode with the bundled FFmpeg executable.
 * Input decoding is handled by FFmpeg and supports a broader set of demuxers/decoders.
 */
enum class AudioOutputFormat(
    val extension: String,
    val mimeType: String,
    val label: String,
    val codecName: String,
    val containerName: String? = null,
    val defaultBitrate: String? = null,
    val supportsSampleRate: Boolean = true,
    val supportsChannels: Boolean = true
) {
    MP3(
        extension = "mp3",
        mimeType = "audio/mpeg",
        label = "MP3",
        codecName = "libmp3lame",
        defaultBitrate = "192k"
    ),
    WAV(
        extension = "wav",
        mimeType = "audio/wav",
        label = "WAV",
        codecName = "pcm_s16le"
    ),
    FLAC(
        extension = "flac",
        mimeType = "audio/flac",
        label = "FLAC",
        codecName = "flac"
    ),
    M4A(
        extension = "m4a",
        mimeType = "audio/mp4",
        label = "M4A (AAC)",
        codecName = "aac",
        containerName = "ipod",
        defaultBitrate = "192k"
    ),
    OGG(
        extension = "ogg",
        mimeType = "audio/ogg",
        label = "OGG (Vorbis)",
        codecName = "libvorbis",
        containerName = "ogg",
        defaultBitrate = "192k"
    ),
    OPUS(
        extension = "opus",
        mimeType = "audio/opus",
        label = "OPUS",
        codecName = "libopus",
        containerName = "opus",
        defaultBitrate = "128k"
    );

    val supportsBitrate: Boolean
        get() = defaultBitrate != null
}

enum class ImageOutputFormat(
    val extension: String,
    val mimeType: String,
    val label: String,
    val supportsQuality: Boolean,
    val supportsAlpha: Boolean
) {
    JPG("jpg", "image/jpeg", "JPG", supportsQuality = true, supportsAlpha = false),
    PNG("png", "image/png", "PNG", supportsQuality = false, supportsAlpha = true),
    WEBP("webp", "image/webp", "WebP", supportsQuality = true, supportsAlpha = true),
    BMP("bmp", "image/bmp", "BMP", supportsQuality = false, supportsAlpha = false),
    TIFF("tiff", "image/tiff", "TIFF", supportsQuality = false, supportsAlpha = true),
    ICO("ico", "image/x-icon", "ICO 图标（多尺寸）", supportsQuality = false, supportsAlpha = true)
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
