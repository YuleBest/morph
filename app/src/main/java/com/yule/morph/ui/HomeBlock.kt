package com.yule.morph.ui

enum class HomeBlock(
    val value: String,
    val label: String,
    val canHide: Boolean
) {
    SEARCH("search", "搜索", false),
    FAVORITES("favorites", "收藏", true),
    QUICK("quick", "快捷操作", true),
    POPULAR("popular", "常用", true),
    FEATURES("features", "功能区", false);

    companion object {
        fun fromValue(value: String): HomeBlock? = entries.firstOrNull { it.value == value.trim() }
        fun defaultOrder(): List<HomeBlock> = entries.toList()
    }
}

/**
 * Normalizes a saved block list: drops unknown values and duplicates, always ensures SEARCH and
 * FEATURES exist (cannot be deleted), and appends any newly added block types missing from saved prefs.
 */
fun normalizeHomeBlockOrder(values: List<String>): List<HomeBlock> {
    val requested = values.mapNotNull { HomeBlock.fromValue(it) }.distinct()
    val withLocked = HomeBlock.defaultOrder().filter { it !in requested && !it.canHide } + requested
    val dedupLocked = withLocked.distinct()
    val missing = HomeBlock.defaultOrder().filter { it !in dedupLocked }
    return dedupLocked + missing
}

fun moveHomeBlock(current: List<HomeBlock>, index: Int, delta: Int): List<HomeBlock> {
    val target = index + delta
    if (index !in current.indices || target !in current.indices) return current
    val list = current.toMutableList()
    val tmp = list[target]
    list[target] = list[index]
    list[index] = tmp
    return list
}

fun removeHomeBlock(current: List<HomeBlock>, block: HomeBlock): List<HomeBlock> {
    if (!block.canHide) return current
    return current.filterNot { it == block }
}

/** Re-inserts a hidden block back into its canonical relative position among visible blocks. */
fun restoreHomeBlock(current: List<HomeBlock>, block: HomeBlock): List<HomeBlock> {
    if (current.contains(block)) return current
    val order = HomeBlock.defaultOrder()
    val defaultIdx = order.indexOf(block)
    val successor = order.drop(defaultIdx + 1).firstOrNull { current.contains(it) }
    return if (successor != null) {
        val insertAt = current.indexOf(successor).coerceAtLeast(0)
        current.toMutableList().apply { add(insertAt, block) }
    } else {
        current + block
    }
}
