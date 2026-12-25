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
    AGENT("agent", "Morph Agent 入口", true),
    FEATURES("features", "功能区", false);

    companion object {
        fun fromValue(value: String): HomeBlock? = entries.firstOrNull { it.value == value.trim() }
        fun defaultOrder(): List<HomeBlock> = entries.toList()
    }
}

/**
 * Normalizes a saved visible-block list:
 * - drops unknown values and duplicates;
 * - treats missing hideable blocks as intentionally hidden (never auto-appends them);
 * - always guarantees locked blocks (SEARCH, FEATURES) exist.
 */
fun normalizeHomeBlockOrder(values: List<String>): List<HomeBlock> {
    val result = values.mapNotNull { HomeBlock.fromValue(it) }.distinct().toMutableList()
    for (locked in HomeBlock.defaultOrder().filter { !it.canHide }) {
        if (!result.contains(locked)) {
            val defaultIdx = HomeBlock.defaultOrder().indexOf(locked)
            result.add(defaultIdx.coerceAtMost(result.size), locked)
        }
    }
    return result
}

/** Moves element at [index] to [target] position (shift/insert semantics), ignoring out-of-bounds moves. */
fun moveHomeBlock(current: List<HomeBlock>, index: Int, delta: Int): List<HomeBlock> {
    if (index !in current.indices) return current
    val target = (index + delta).coerceIn(0, current.lastIndex)
    if (target == index) return current
    val list = current.toMutableList()
    val item = list.removeAt(index)
    list.add(target, item)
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

/** One-time migration separating the Agent card from FEATURES: inserts it visibly before FEATURES once. */
fun migrateHomeBlocksWithAgent(current: List<HomeBlock>, alreadyMigrated: Boolean): Pair<List<HomeBlock>, Boolean> {
    if (alreadyMigrated || current.contains(HomeBlock.AGENT)) return current to true
    return restoreHomeBlock(current, HomeBlock.AGENT) to true
}
