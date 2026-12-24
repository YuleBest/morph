package com.yule.morph.conversion

object PageRangeParser {
    /** Parses expressions like "1-3, 5, 8-10" (1-based) into sorted distinct 0-based page indices. */
    fun parse(spec: String, totalPages: Int): List<Int> {
        if (totalPages < 0) throw IllegalArgumentException("总页数无效")
        val cleaned = spec.trim().replace('，', ',').replace('；', ',').replace(';', ',')
        if (cleaned.isEmpty()) {
            if (totalPages == 0) throw IllegalArgumentException("PDF 没有可导出的页面")
            return (0 until totalPages).toList()
        }

        val result = sortedSetOf<Int>()
        for (rawToken in cleaned.split(',')) {
            val token = rawToken.trim()
            if (token.isEmpty()) continue
            val dash = token.indexOf('-')
            if (dash >= 0) {
                val start = token.substring(0, dash).trim().toIntOrNull()
                    ?: throw IllegalArgumentException("无效的页码范围：$token")
                val end = token.substring(dash + 1).trim().toIntOrNull()
                    ?: throw IllegalArgumentException("无效的页码范围：$token")
                if (start < 1 || end < start) throw IllegalArgumentException("页码范围起始不能大于结束：$token")
                if (end > totalPages) throw IllegalArgumentException("页码 $end 超出 PDF 总页数（共 $totalPages 页）")
                for (p in start..end) result.add(p - 1)
            } else {
                val page = token.toIntOrNull()
                    ?: throw IllegalArgumentException("无效的页码：$token")
                if (page < 1 || page > totalPages) {
                    throw IllegalArgumentException("页码 $page 超出范围（1–$totalPages）")
                }
                result.add(page - 1)
            }
        }
        if (result.isEmpty()) throw IllegalArgumentException("未指定有效页码")
        return result.toList()
    }
}
