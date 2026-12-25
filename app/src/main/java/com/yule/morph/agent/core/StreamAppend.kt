package com.yule.morph.agent.core

/**
 * Computes the incremental suffix to append to an append-only StreamingMarkdownState.
 * Returns null when target is NOT a prefix-extension of fed (e.g. model retry reset) so caller recreates state.
 * Tolerates trailing-whitespace/newline trimming applied by committed messages.
 */
fun computeAppendDelta(fed: String, target: String): String? {
    if (target.startsWith(fed)) return target.substring(fed.length)
    if (target.trimEnd() == fed.trimEnd()) return ""
    return null
}
