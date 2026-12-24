package com.yule.morph.job

import android.content.Context
import android.net.Uri
import com.yule.morph.conversion.DetectionResult
import com.yule.morph.conversion.FormatDetector
import com.yule.morph.conversion.SourceFormat
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Collections
import java.util.LinkedHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object InputInspector {
    private const val MAX_HEADER_BYTES = 256 * 1024

    private val cache: MutableMap<String, DetectionResult> = Collections.synchronizedMap(
        object : LinkedHashMap<String, DetectionResult>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DetectionResult>?): Boolean =
                size > 300
        }
    )

    suspend fun inspectCached(context: Context, input: InputFileInfo): DetectionResult {
        synchronized(cache) {
            cache[input.uri]?.let { return it }
        }
        val result = withContext(Dispatchers.IO) { inspectNow(context, input) }
        cache[input.uri] = result
        return result
    }

    fun inspectNow(context: Context, input: InputFileInfo): DetectionResult {
        val header = try {
            context.contentResolver.openInputStream(Uri.parse(input.uri))?.use { stream ->
                readUpTo(stream, MAX_HEADER_BYTES)
            }
        } catch (_: Exception) {
            null
        }
        return if (header != null && header.isNotEmpty()) {
            FormatDetector.detect(header, input.displayName)
        } else {
            DetectionResult(
                SourceFormat.forExtension(input.extension) ?: SourceFormat.UNKNOWN,
                byContent = false
            )
        }
    }

    private fun readUpTo(stream: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var remaining = maxBytes
        while (remaining > 0) {
            val read = try {
                stream.read(buffer, 0, minOf(buffer.size, remaining))
            } catch (_: IOException) {
                break
            }
            if (read <= 0) break
            out.write(buffer, 0, read)
            remaining -= read
        }
        return out.toByteArray()
    }
}
