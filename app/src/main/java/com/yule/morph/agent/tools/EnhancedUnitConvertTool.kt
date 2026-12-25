package com.yule.morph.agent.tools

import com.yule.morph.agent.core.AgentTool
import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.agent.core.ToolOutput
import com.yule.morph.conversion.UnitConverter
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * Extends the standard 8 physical categories with data size, duration, angle and energy conversions,
 * embeds the complete unit-id list in the description so the model never guesses ids like kg vs g,
 * and returns Levenshtein-close suggestions on invalid ids.
 */
class EnhancedUnitConvertTool : AgentTool {
    private data class LinearUnit(val id: String, val shortLabel: String, val label: String, val toBase: BigDecimal)

    private val extraCategories: List<Triple<String, String, List<LinearUnit>>> by lazy {
        listOf(
            Triple("data", "数据量", listOf(
                LinearUnit("bit", "bit", "比特", BigDecimal("0.125")),
                LinearUnit("B", "B", "字节", BigDecimal("1")),
                LinearUnit("KB", "KB", "千字节(十进制1000)", BigDecimal("1000")),
                LinearUnit("MB", "MB", "兆字节(十进制)", BigDecimal("1000000")),
                LinearUnit("GB", "GB", "吉字节(十进制)", BigDecimal("1000000000")),
                LinearUnit("TB", "TB", "太字节(十进制)", BigDecimal("1000000000000")),
                LinearUnit("KiB", "KiB", "二进制千字节(1024)", BigDecimal("1024")),
                LinearUnit("MiB", "MiB", "二进制兆字节(1024²)", BigDecimal("1048576")),
                LinearUnit("GiB", "GiB", "二进制吉字节(1024³)", BigDecimal("1073741824")),
                LinearUnit("TiB", "TiB", "二进制太字节", BigDecimal("1099511627776"))
            )),
            Triple("time", "时间时长", listOf(
                LinearUnit("ms", "ms", "毫秒", BigDecimal("0.001")),
                LinearUnit("s", "s", "秒", BigDecimal("1")),
                LinearUnit("min", "min", "分钟", BigDecimal("60")),
                LinearUnit("h", "h", "小时", BigDecimal("3600")),
                LinearUnit("day", "d", "天", BigDecimal("86400")),
                LinearUnit("week", "周", "星期", BigDecimal("604800"))
            )),
            Triple("angle", "角度", listOf(
                LinearUnit("deg", "°", "角度", BigDecimal("0.017453292519943295769236907684886")), // in rad base below
                LinearUnit("rad", "rad", "弧度", BigDecimal("1")),
                LinearUnit("grad", "gon", "百分度", BigDecimal("0.015707963267948966192313216916398")),
                LinearUnit("arcmin", "′", "角分", BigDecimal("0.000290888208665721596153948461415")),
                LinearUnit("arcsec", "″", "角秒", BigDecimal("0.000004848136811095359935899141023"))
            )),
            Triple("energy", "能量热量", listOf(
                LinearUnit("J", "J", "焦耳", BigDecimal("1")),
                LinearUnit("kJ", "kJ", "千焦", BigDecimal("1000")),
                LinearUnit("MJ", "MJ", "兆焦", BigDecimal("1000000")),
                LinearUnit("cal", "cal", "卡路里", BigDecimal("4.184")),
                LinearUnit("kcal", "kcal", "千卡(大卡)", BigDecimal("4184")),
                LinearUnit("Wh", "Wh", "瓦时", BigDecimal("3600")),
                LinearUnit("kWh", "kWh", "千瓦时(度电)", BigDecimal("3600000"))
            ))
        )
    }

    private val allCategoryIds: List<String>
        get() = UnitConverter.standardCategories.map { it.id } + extraCategories.map { it.first }

    private val fullUnitCatalogText: String by lazy {
        buildString {
            UnitConverter.standardCategories.forEach { cat ->
                appendLine("${cat.id}（${cat.label}）：" + cat.items.joinToString(", ") { "${it.id}(${it.shortLabel})" })
            }
            extraCategories.forEach { (id, label, units) ->
                appendLine("$id（$label）：" + units.joinToString(", ") { "${it.id}(${it.shortLabel})" })
            }
        }.trim()
    }

    override val name: String = "unit_convert"
    override val description: String =
        "精确单位换算工具（禁止心算替代）。覆盖长度/面积/体积/重量/温度/速度/压强/功率/数据量/时间时长/角度/能量12类。" +
            "fromUnit 和 toUnit 必须严格使用下方完整清单里的单位 id（例如重量千克用 kg、克用 g、马力用 hp；数据量 MB 与 MiB 不同）。" +
            "只处理标准单位互转，若还要乘倍数请配合 calculate。\n【完整可用分类与单位 id 清单（id(符号)）】\n$fullUnitCatalogText"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("category", buildJsonObject {
                put("type", "string")
                put("enum", buildJsonArray { allCategoryIds.forEach { add(JsonPrimitive(it)) } })
                put("description", "单位分类 id（见工具描述清单）")
            })
            put("value", buildJsonObject {
                put("type", "string")
                put("description", "十进制数字字符串，如 1.5、-40、1024")
            })
            put("fromUnit", buildJsonObject { put("type", "string"); put("description", "源单位 id（必须用清单中的 id）") })
            put("toUnit", buildJsonObject { put("type", "string"); put("description", "目标单位 id（必须用清单中的 id）") })
        })
        put("required", buildJsonArray { listOf("category", "value", "fromUnit", "toUnit").forEach { add(JsonPrimitive(it)) } })
    }

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
        val category = strArg(arguments, "category")
        val valueText = strArg(arguments, "value")
        val fromUnit = strArg(arguments, "fromUnit")
        val toUnit = strArg(arguments, "toUnit")
        val value = valueText.toBigDecimalOrNull()

        if (value == null) {
            return errorOut("INVALID_NUMBER", "value 必须是合法数字字符串（当前收到「$valueText」）")
        }

        val extra = extraCategories.firstOrNull { it.first == category }
        val stdCat = UnitConverter.categoryById(category)
        if (extra == null && stdCat == null) {
            return errorOut(
                "UNKNOWN_CATEGORY",
                "未知分类「$category」。可用分类：${allCategoryIds.joinToString("、")}（大小写敏感）"
            )
        }

        val result: BigDecimal? = if (extra != null) {
            val units = extra.third
            val f = findLinearUnit(units, fromUnit)
            val t = findLinearUnit(units, toUnit)
            if (f == null || t == null) null else value.multiply(f.toBase, MC).divide(t.toBase, MC)
        } else {
            val r1 = runCatching { UnitConverter.convertBig(category, value, fromUnit, toUnit) }.getOrNull()
            r1 ?: runCatching { UnitConverter.convertBig(category, value, fromUnit.lowercase(), toUnit.lowercase()) }.getOrNull()
        }

        if (result == null) {
            val validUnits: List<Triple<String, String, String>> = if (extra != null) {
                extra.third.map { Triple(it.id, it.shortLabel, it.label) }
            } else {
                stdCat!!.items.map { Triple(it.id, it.shortLabel, it.fullName) }
            }
            val suggestions = mutableListOf<String>()
            closestUnit(fromUnit, validUnits)?.let { suggestions += "源单位「$fromUnit」是否想用 $it？" }
            closestUnit(toUnit, validUnits)?.let { suggestions += "目标单位「$toUnit」是否想用 $it？" }
            val validText = validUnits.joinToString(", ") { "${it.first}(${it.second})" }
            val msg = buildString {
                append("单位 id 不存在或无法换算（category=$category，fromUnit=$fromUnit，toUnit=$toUnit）。")
                if (suggestions.isNotEmpty()) append(suggestions.joinToString(" ") + " ")
                append("该分类全部合法单位 id：$validText")
            }
            return errorOut("UNIT_ID_INVALID", msg)
        }

        val formatted = UnitConverter.formatDecimal(result, 12)
        val payload = buildJsonObject {
            put("ok", true)
            put("category", category)
            put("value", valueText)
            put("fromUnit", fromUnit)
            put("toUnit", toUnit)
            put("result", formatted)
            put("resultNumber", result.stripTrailingZeros().toPlainString())
            put("message", "程序精确计算结果，请直接采用此数值作答。")
        }.toString()
        return ToolOutput(payload, "$valueText $fromUnit = $formatted $toUnit")
    }

    private fun findLinearUnit(units: List<LinearUnit>, rawId: String): LinearUnit? {
        units.firstOrNull { it.id == rawId }?.let { return it }
        val lower = rawId.lowercase()
        val matches = units.filter { it.id.lowercase() == lower }
        return matches.firstOrNull()
    }

    private fun closestUnit(rawId: String, candidates: List<Triple<String, String, String>>): String? {
        if (rawId.isBlank()) return null
        val lower = rawId.lowercase()
        val ranked = candidates.map { (id, short, full) ->
            val idD = levenshtein(lower, id.lowercase())
            val shortD = if (short.isNotBlank()) levenshtein(lower, short.lowercase()) else Int.MAX_VALUE
            val score = minOf(idD, shortD)
            Triple(score, id, "$id($short · $full)")
        }.sortedBy { it.first }
        val best = ranked.firstOrNull() ?: return null
        return if (best.first <= 3) best.third else null
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return dp[b.length]
    }

    private fun strArg(obj: JsonObject, key: String): String = (obj[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

    private fun errorOut(code: String, msg: String): ToolOutput = ToolOutput(
        payloadJson = buildJsonObject {
            put("ok", false)
            put("code", code)
            put("message", msg)
        }.toString(),
        summary = "单位换算失败：$msg".take(90)
    )

    private companion object {
        val MC = MathContext(28, RoundingMode.HALF_UP)
    }
}
