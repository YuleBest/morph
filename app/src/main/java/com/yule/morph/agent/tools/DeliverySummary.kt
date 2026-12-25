package com.yule.morph.agent.tools

/** Formats a concise grouped-by-extension summary for the collapsed delivery tray. */
fun summarizeDeliveryFormats(items: List<DeliveryUiItem>): String {
    if (items.isEmpty()) return "Agent 交付了 0 个文件"
    val groups = LinkedHashMap<String, Int>()
    items.forEach { item ->
        val ext = item.format.trim().lowercase().ifBlank { "file" }
        val label = if (ext == "file") "个" else ext
        groups[label] = (groups[label] ?: 0) + 1
    }
    val phrases = groups.entries.map { (label, count) ->
        if (label == "个") "$count 个文件" else "$count 个 $label 文件"
    }
    val joined = when (phrases.size) {
        1 -> phrases[0]
        else -> phrases.dropLast(1).joinToString("、") + "和 " + phrases.last()
    }
    return "Agent 交付了 $joined"
}
