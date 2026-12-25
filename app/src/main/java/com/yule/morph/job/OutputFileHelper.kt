package com.yule.morph.job

import com.yule.morph.storage.SavedOutput

/** Pure helpers deriving clean file names with extensions from committed task outputs. */
object OutputFileHelper {
    fun cleanPathName(displayPath: String): String {
        val lastSeg = displayPath.substringAfterLast('/').trim()
        val cut = lastSeg.substringBefore('（').trim()
        return cut
    }

    fun fallbackExtForTask(task: ConversionTask): String {
        task.audioParams?.let { if (task.mode == ConversionMode.AUDIO) return it.format.extension }
        task.imageParams?.let { if (task.mode == ConversionMode.IMAGE) return it.format.extension }
        val token = task.targetToken?.lowercase()?.removePrefix(".")
        if (!token.isNullOrBlank() && token.matches(Regex("""^[a-z0-9]+(\.[a-z0-9]+)?$"""))) return token
        return "bin"
    }

    fun fromSavedOutputs(saved: SavedOutput, fallbackBaseName: String, fallbackExt: String): List<OutputFileEntry> {
        val list = saved.allOutputs.ifEmpty { listOf(saved) }
        return list.map { s -> toEntry(s.uri, s.displayPath, s.sizeBytes, fallbackBaseName, fallbackExt) }
    }

    fun taskOutputEntries(task: ConversionTask): List<OutputFileEntry> {
        val fbExt = fallbackExtForTask(task)
        if (task.outputFiles.isNotEmpty()) {
            return task.outputFiles.map { e ->
                val cleanName = ensureExtension(e.name.ifBlank { cleanPathName(e.displayPath) }, fbExt)
                e.copy(name = cleanName)
            }
        }
        if (task.outputUri.isNullOrBlank()) return emptyList()
        val cleanPath = task.outputDisplayPath?.substringBefore('（')?.trim().orEmpty()
        val name = ensureExtension(cleanPathName(cleanPath), fbExt).ifBlank {
            "${task.outputBaseName.ifBlank { "output" }}.$fbExt"
        }
        return listOf(
            OutputFileEntry(
                uri = task.outputUri,
                displayPath = cleanPath.ifBlank { name },
                name = if (name.contains('.')) name else "${task.outputBaseName}.$fbExt",
                sizeBytes = task.outputSizeBytes ?: -1L
            )
        )
    }

    private fun toEntry(uri: String, displayPath: String, size: Long, base: String, ext: String): OutputFileEntry {
        val cleanPath = displayPath.substringBefore('（').trim()
        val name = ensureExtension(cleanPathName(cleanPath), ext)
        return OutputFileEntry(
            uri = uri,
            displayPath = cleanPath,
            name = if (name.isNotBlank()) name else "$base.$ext",
            sizeBytes = size
        )
    }

    fun ensureExtension(rawName: String, fallbackExt: String): String {
        val clean = rawName.trim().substringAfterLast('/').substringBefore('（').trim()
        if (clean.isEmpty()) return ""
        val dot = clean.lastIndexOf('.')
        if (dot > 0 && dot < clean.lastIndex) return clean
        val ext = fallbackExt.trimStart('.').ifBlank { "bin" }
        return "$clean.$ext"
    }
}
