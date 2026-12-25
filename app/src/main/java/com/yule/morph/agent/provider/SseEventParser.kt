package com.yule.morph.agent.provider

data class SseFrame(
    val event: String,
    val data: String
)

/**
 * Incremental Server-Sent Events parser. Chunks may split lines at arbitrary positions
 * (including between '\r' and '\n'); frames are dispatched on blank lines.
 */
class SseEventParser {
    private val lineBuffer = StringBuilder()
    private val dataLines = mutableListOf<String>()
    private var eventName: String = DEFAULT_EVENT
    private var skipNextLf = false

    fun feed(chunk: String): List<SseFrame> {
        val frames = mutableListOf<SseFrame>()
        for (ch in chunk) {
            when (ch) {
                '\r' -> {
                    finishLine(frames)
                    skipNextLf = true
                }
                '\n' -> {
                    if (skipNextLf) {
                        skipNextLf = false
                    } else {
                        finishLine(frames)
                    }
                }
                else -> {
                    skipNextLf = false
                    lineBuffer.append(ch)
                }
            }
        }
        return frames
    }

    fun finish(): List<SseFrame> {
        val frames = mutableListOf<SseFrame>()
        if (lineBuffer.isNotEmpty()) {
            finishLine(frames)
        }
        dispatch(frames)
        return frames
    }

    private fun finishLine(frames: MutableList<SseFrame>) {
        val line = lineBuffer.toString()
        lineBuffer.setLength(0)
        if (line.isEmpty()) {
            dispatch(frames)
            return
        }
        if (line.startsWith(":")) return
        val colon = line.indexOf(':')
        val field = if (colon < 0) line else line.substring(0, colon)
        var value = if (colon < 0) "" else line.substring(colon + 1)
        if (value.startsWith(" ")) value = value.substring(1)
        when (field) {
            "event" -> eventName = value
            "data" -> dataLines.add(value)
            else -> Unit
        }
    }

    private fun dispatch(frames: MutableList<SseFrame>) {
        if (dataLines.isNotEmpty()) {
            val data = dataLines.joinToString("\n")
            if (data.isNotBlank()) {
                frames.add(SseFrame(event = eventName.ifEmpty { DEFAULT_EVENT }, data = data))
            }
        }
        dataLines.clear()
        eventName = DEFAULT_EVENT
    }

    private companion object {
        const val DEFAULT_EVENT = "message"
    }
}
