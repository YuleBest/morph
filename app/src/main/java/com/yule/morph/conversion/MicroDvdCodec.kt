package com.yule.morph.conversion

import kotlin.math.roundToLong

data class MicroCue(val startMs: Long, val endMs: Long, val text: String)

object MicroDvdCodec {
    private val lineRegex = Regex("""^\s*\{(\d+)\}\{(\d+)\}(.*)$""")
    private val tagRegex = Regex("""\{[^}]*\}""")

    fun parse(text: String, fps: Double): List<MicroCue> {
        require(fps > 0.0) { "帧率必须大于 0" }
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val cues = ArrayList<MicroCue>()
        for (line in normalized.split('\n')) {
            val match = lineRegex.matchEntire(line) ?: continue
            val startFrame = match.groupValues[1].toLongOrNull() ?: continue
            val endFrame = match.groupValues[2].toLongOrNull() ?: continue
            val startMs = (startFrame * 1000.0 / fps).roundToLong()
            val endMs = maxOf(startMs, (endFrame * 1000.0 / fps).roundToLong())
            val cueText = match.groupValues[3].removeSuffix("\r").replace('|', '\n')
            cues.add(MicroCue(startMs, endMs, cueText))
        }
        return cues.sortedBy { it.startMs }
    }

    fun serialize(cues: List<MicroCue>, fps: Double, stripTags: Boolean = true): String {
        require(fps > 0.0) { "帧率必须大于 0" }
        if (cues.isEmpty()) return ""
        val sb = StringBuilder()
        for (cue in cues) {
            val startFrame = (cue.startMs * fps / 1000.0).roundToLong()
            val endFrame = maxOf(startFrame + 1L, (cue.endMs * fps / 1000.0).roundToLong())
            var clean = cue.text.replace("\r\n", "\n").replace('\r', '\n')
            if (stripTags) clean = tagRegex.replace(clean, "")
            clean = clean.replace('\n', '|')
            sb.append('{').append(startFrame).append('}').append('{').append(endFrame).append('}').append(clean).append('\n')
        }
        return sb.toString()
    }
}
