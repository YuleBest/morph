package com.yule.morph.conversion

data class FfmpegProgress(
    val outTimeUs: Long? = null,
    val speed: Double? = null,
    val isEnd: Boolean = false
)

object FfmpegProgressParser {
    /**
     * Parses one `key=value` line emitted by `ffmpeg -progress pipe:1`.
     * Note: FFmpeg's historical `out_time_ms` field is actually in MICROSECONDS (same as `out_time_us`).
     */
    fun parseLine(line: String, current: FfmpegProgress = FfmpegProgress()): FfmpegProgress {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || !trimmed.contains('=')) return current
        val key = trimmed.substringBefore('=')
        val value = trimmed.substringAfter('=')
        return when (key) {
            "out_time_us" -> value.toLongOrNull()?.let { current.copy(outTimeUs = it.coerceAtLeast(0L)) } ?: current
            "out_time_ms" -> if (current.outTimeUs == null) {
                value.toLongOrNull()?.let { current.copy(outTimeUs = it.coerceAtLeast(0L)) } ?: current
            } else {
                current
            }
            "speed" -> value.removeSuffix("x").trim().toDoubleOrNull()?.let { current.copy(speed = it) } ?: current
            "progress" -> if (value.trim() == "end") current.copy(isEnd = true) else current
            else -> current
        }
    }

    /** Returns 0f..0.99f while running (1f is reserved for confirmed success), or null when indeterminate. */
    fun fraction(durationUs: Long?, outTimeUs: Long?): Float? {
        if (durationUs == null || durationUs <= 0L || outTimeUs == null) return null
        return (outTimeUs.toDouble() / durationUs.toDouble()).toFloat().coerceIn(0f, 0.99f)
    }
}
