package com.yule.morph.agent.tools

import com.yule.morph.agent.core.AgentTool
import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.agent.core.ToolOutput
import com.yule.morph.agent.data.AiSettingsRepository
import com.yule.morph.agent.net.FxCalculator
import com.yule.morph.agent.net.FxFormat
import com.yule.morph.agent.net.FxQueryPlanner
import com.yule.morph.agent.net.FxRatesRequest
import com.yule.morph.agent.net.FrankfurterGateway
import com.yule.morph.agent.net.FrankfurterParser
import com.yule.morph.agent.net.OkHttpFrankfurterGateway
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** Online exchange-rate tool powered by Frankfurter v2 (https://frankfurter.dev). */
class ExchangeRateTool(
    private val gateway: FrankfurterGateway = OkHttpFrankfurterGateway.shared,
    private val networkDisabledProvider: () -> Boolean = { AiSettingsRepository.networkDisabled.value },
    private val networkToolsVisibleProvider: () -> Boolean = { AiSettingsRepository.networkToolsVisible.value }
) : AgentTool {
    override val name: String = "exchange_rate"
    override val isNetworkTool: Boolean = true

    override val description: String =
        "查询在线汇率（Frankfurter 免费央行/官方参考中间价，支持 250+ 币种含主流加密货币与贵金属 XAU 等）。" +
            "支持最新汇率、指定历史日期汇率、时间序列（from/to + group 周/月降采样）、币种列表与数据源列表；" +
            "传入 amount 会直接算好换算金额返回。仅查询参考汇率，非实时盘口价。"

    override val systemPromptHint: String =
        "用户问汇率/外币换算（如 100 美元合多少人民币、某历史日汇率、近一月汇率走势）时调用 exchange_rate（需联网工具）；" +
            "若返回 code=NETWORK_DISABLED，明确提醒用户当前「禁用联网工具」已开启，请其去「设置 → AI 助手（BYOK）」关闭该开关后再试，严禁编造汇率"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("mode", buildJsonObject {
                put("type", "string")
                put("description", "查询模式：latest（最新，默认）、historical（指定历史日期）、series（时间序列）、currencies（可用币种列表）、providers（数据源列表或单来源详情）")
            })
            put("amount", buildJsonObject {
                put("type", "string")
                put("description", "可选：要换算的金额数值（如 \"100\"），工具会精确计算 convertedAmount 返回；不传只查汇率")
            })
            put("base", buildJsonObject {
                put("type", "string")
                put("description", "基准/源币种 ISO 代码，如 CNY、USD、EUR、JPY、GBP，或贵金属 XAU、加密货币 BTC；默认 CNY")
            })
            put("quotes", buildJsonObject {
                put("type", "array")
                put("items", buildJsonObject { put("type", "string") })
                put("description", "目标币种代码数组，如 [\"USD\",\"EUR\"]（也可传逗号分隔字符串）；默认 USD（若 base 为 USD 则默认 CNY）")
            })
            put("date", buildJsonObject {
                put("type", "string")
                put("description", "指定汇率日期 YYYY-MM-DD（历史查询用，数据最早回溯至 1948 年；最新模式传入则查该日）")
            })
            put("from", buildJsonObject {
                put("type", "string")
                put("description", "时间序列起始日期 YYYY-MM-DD（mode=series 用；不传默认 30 天前）")
            })
            put("to", buildJsonObject {
                put("type", "string")
                put("description", "时间序列结束日期 YYYY-MM-DD（可选，默认今天）")
            })
            put("group", buildJsonObject {
                put("type", "string")
                put("description", "时间序列降采样粒度：week（按周）或 month（按月），省略则按日")
            })
            put("providers", buildJsonObject {
                put("type", "string")
                put("description", "可选：限定混合汇率贡献来源的 key（如 ECB 或逗号分隔多个来源 key），省略则默认所有来源混合")
            })
            put("provider", buildJsonObject {
                put("type", "string")
                put("description", "可选：用该来源专用路由直查（/v2/providers/{provider}/rates，如 ECB 或 NBP.B），适合查特定央行官方表")
            })
            put("expandProviders", buildJsonObject {
                put("type", "boolean")
                put("description", "可选：为每行汇率附带各贡献来源明细（Frankfurter expand=providers 参数），默认 false")
            })
            put("scopeAll", buildJsonObject {
                put("type", "boolean")
                put("description", "mode=currencies 时可选：true 返回全部范围（含历史/退市货币等 scope=all），默认 false")
            })
            put("providerKey", buildJsonObject {
                put("type", "string")
                put("description", "mode=providers 时可选：传入来源 key（如 ECB）查询该来源详情与覆盖币种列表")
            })
            put("format", buildJsonObject {
                put("type", "string")
                put("description", "可选：请求响应格式 json（默认）、csv 或 ndjson（大段时间序列推荐 ndjson）；最终统一解析为结构化 JSON 行返回")
            })
        })
    }

    private fun strArg(args: JsonObject, key: String): String =
        (args[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

    private fun readBool(args: JsonObject, key: String): Boolean =
        (args[key] as? JsonPrimitive)?.booleanOrNull ?: false

    private fun readQuotes(el: kotlinx.serialization.json.JsonElement?): List<String> = when (el) {
        is JsonArray -> el.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.uppercase() }.filter { it.isNotEmpty() }.distinct()
        is JsonPrimitive -> el.contentOrNull?.split(',')?.map { it.trim().uppercase() }?.filter { it.isNotEmpty() }?.distinct().orEmpty()
        else -> emptyList()
    }

    private fun errorOut(code: String, message: String, summary: String): ToolOutput = ToolOutput(
        payloadJson = buildJsonObject {
            put("ok", false)
            put("code", code)
            put("message", message)
        }.toString(),
        summary = summary
    )

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
        if (!networkToolsVisibleProvider()) {
            return errorOut(
                code = "NETWORK_TOOLS_HIDDEN",
                message = "用户已在设置中关闭「联网工具展示」，汇率等联网工具当前未启用。请使用本地功能或提示用户在设置中重新开启「联网工具展示」。",
                summary = "联网工具展示已关闭"
            )
        }
        // Agent network switch OFF -> tool still visible to Agent, but returns explicit error and asks model to remind user.
        if (networkDisabledProvider()) {
            return errorOut(
                code = "NETWORK_DISABLED",
                message = "AI 联网开关当前已关闭（用户在设置中开启了「禁用联网工具」），本次汇率查询未发起任何网络请求（与你的正常文字对话互不影响）。" +
                    "请务必在回复中明确提醒用户：查询汇率需要联网，但当前「禁用联网工具」开关已开启；请用户前往「设置 → AI 助手（BYOK）」关闭「禁用联网工具」开关后再让我重试。" +
                    "本地的离线单位换算（长度、温度等）不受影响，汇率数据请勿编造。",
                summary = "AI 联网未开启，无法查询汇率"
            )
        }

        val mode = strArg(arguments, "mode").lowercase().ifBlank { "latest" }
        try {
            return when (mode) {
                "currencies" -> {
                    val scopeAll = readBool(arguments, "scopeAll")
                    val body = gateway.getBody(FxQueryPlanner.currenciesUrl(scopeAll))
                    val list = FrankfurterParser.parseCurrenciesJson(body)
                    val queryFilter = strArg(arguments, "query").lowercase()
                    val filtered = if (queryFilter.isBlank()) list else list.filter {
                        it.code.lowercase().contains(queryFilter) || it.name.lowercase().contains(queryFilter)
                    }
                    val arr = buildJsonArray {
                        filtered.take(400).forEach { c ->
                            add(buildJsonObject {
                                put("code", c.code)
                                put("name", c.name)
                                if (c.symbol.isNotBlank()) put("symbol", c.symbol)
                                put("type", c.type)
                                put("startDate", c.startDate)
                                put("endDate", c.endDate)
                            })
                        }
                    }
                    ToolOutput(
                        payloadJson = buildJsonObject {
                            put("ok", true)
                            put("mode", "currencies")
                            put("count", filtered.size)
                            put("returned", filtered.take(400).size)
                            put("scopeAll", scopeAll)
                            put("currencies", arr)
                            put("source", "Frankfurter (https://frankfurter.dev)")
                            put("message", "type 包括 currency（法币）、metal（贵金属，如 XAU 黄金）、crypto（加密货币，如 BTC）。用 base 或 quotes 传对应代码即可查询其汇率。")
                        }.toString(),
                        summary = "可用币种 ${filtered.size} 个"
                    )
                }
                "providers" -> {
                    val providerKey = strArg(arguments, "providerKey").ifBlank { strArg(arguments, "provider") }
                    if (providerKey.isNotEmpty()) {
                        val body = gateway.getBody(FxQueryPlanner.providerUrl(providerKey))
                        val p = FrankfurterParser.parseProviderDetailJson(body)
                        ToolOutput(
                            payloadJson = buildJsonObject {
                                put("ok", true)
                                put("mode", "provider_detail")
                                put("key", p.key)
                                put("name", p.name)
                                put("countryCode", p.countryCode)
                                put("pivotCurrency", p.pivotCurrency)
                                put("frequency", p.frequency)
                                put("rateType", p.rateType)
                                put("startDate", p.startDate)
                                put("endDate", p.endDate)
                                put("currencies", JsonArray(p.currencies.map { JsonPrimitive(it) }))
                                put("datasetKeys", JsonArray(p.datasetKeys.map { JsonPrimitive(it) }))
                                put("message", "查询该来源专用汇率可在后续调用时传 provider=\"${p.key}\"（配合 date/from/to/group/quotes）。")
                            }.toString(),
                            summary = "来源 ${p.name}（${p.key}）"
                        )
                    } else {
                        val body = gateway.getBody(FxQueryPlanner.providersUrl())
                        val list = FrankfurterParser.parseProvidersJson(body)
                        ToolOutput(
                            payloadJson = buildJsonObject {
                                put("ok", true)
                                put("mode", "providers")
                                put("count", list.size)
                                put("providers", buildJsonArray {
                                    list.forEach { p ->
                                        add(buildJsonObject {
                                            put("key", p.key)
                                            put("name", p.name)
                                            if (p.countryCode.isNotBlank()) put("countryCode", p.countryCode)
                                            if (p.pivotCurrency.isNotBlank()) put("pivotCurrency", p.pivotCurrency)
                                            if (p.frequency.isNotBlank()) put("frequency", p.frequency)
                                        })
                                    }
                                })
                                put("message", "默认汇率为多来源混合参考价。传 providerKey 可查单个来源详情与覆盖币种；查汇率时传 providers 可过滤来源，传 provider 可走来源专用路由。")
                            }.toString(),
                            summary = "数据源 ${list.size} 个"
                        )
                    }
                }
                else -> {
                    val base = strArg(arguments, "base").uppercase().ifBlank { "CNY" }
                    var quotes = readQuotes(arguments["quotes"])
                    if (quotes.isEmpty()) quotes = listOf(if (base == "USD") "CNY" else "USD")
                    val date = FxQueryPlanner.validateDate(strArg(arguments, "date"))
                    var from = FxQueryPlanner.validateDate(strArg(arguments, "from"))
                    var to = FxQueryPlanner.validateDate(strArg(arguments, "to"))
                    val group = strArg(arguments, "group").lowercase()
                    if (mode == "historical" && date.isEmpty()) {
                        return errorOut(
                            code = "DATE_REQUIRED",
                            message = "查询历史汇率（mode=historical）需要提供 date 参数（YYYY-MM-DD），例如 \"2024-05-15\"。",
                            summary = "缺少历史日期 date"
                        )
                    }
                    if (mode == "series") {
                        if (from.isEmpty()) from = LocalDate.now().minusDays(30).toString()
                        if (to.isEmpty()) to = LocalDate.now().toString()
                    }
                    if (group.isNotEmpty() && group != "week" && group != "month") {
                        return errorOut(code = "INVALID_GROUP", message = "group 仅支持 week 或 month，留空表示按日。", summary = "group 参数无效")
                    }

                    val amountRaw = strArg(arguments, "amount")
                    val amount = amountRaw.takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()
                    if (amountRaw.isNotEmpty() && amount == null) {
                        return errorOut(code = "INVALID_AMOUNT", message = "amount 不是有效数字：「$amountRaw」。", summary = "金额格式错误")
                    }

                    val format = when (strArg(arguments, "format").lowercase()) {
                        "csv" -> FxFormat.CSV
                        "ndjson" -> FxFormat.NDJSON
                        else -> FxFormat.JSON
                    }
                    val req = FxRatesRequest(
                        base = base,
                        quotes = quotes,
                        date = date,
                        from = from,
                        to = to,
                        group = group,
                        providers = strArg(arguments, "providers"),
                        expandProviders = readBool(arguments, "expandProviders"),
                        providerRoute = strArg(arguments, "provider")
                    )
                    val url = FxQueryPlanner.ratesUrl(req, format)
                    val body = gateway.getBody(url, format)
                    val allRows = FrankfurterParser.parseRates(body, format)
                    if (allRows.isEmpty()) {
                        return errorOut(
                            code = "NO_RATES_FOUND",
                            message = "该日期或条件下没有汇率数据（周末/节假日可能休市，可换工作日或相邻日期再试）。",
                            summary = "无匹配汇率数据"
                        )
                    }

                    val maxRows = if (req.expandProviders) 80 else 300
                    val rowsJson = buildJsonArray {
                        allRows.take(maxRows).forEach { r ->
                            add(buildJsonObject {
                                put("date", r.date)
                                put("base", r.base)
                                put("quote", r.quote)
                                put("rate", r.rate)
                                if (amount != null) {
                                    r.rate.toBigDecimalOrNull()?.let { rt ->
                                        put("convertedAmount", FxCalculator.multiply(amount, rt))
                                    }
                                }
                                if (req.expandProviders && r.providers.isNotEmpty()) {
                                    put("providers", buildJsonArray {
                                        r.providers.forEach { p ->
                                            add(buildJsonObject {
                                                put("key", p.key)
                                                put("date", p.date)
                                                put("rate", p.rate)
                                                if (p.excluded) put("excluded", true)
                                            })
                                        }
                                    })
                                }
                            })
                        }
                    }
                    val statsJson = buildJsonArray {
                        FxCalculator.summarize(allRows).forEach { s ->
                            add(buildJsonObject {
                                put("quote", s.quote)
                                put("count", s.count)
                                put("firstDate", s.firstDate)
                                put("firstRate", s.firstRate)
                                put("lastDate", s.lastDate)
                                put("lastRate", s.lastRate)
                                put("minRate", s.minRate)
                                put("maxRate", s.maxRate)
                                s.changePercent?.let { put("changePercent", it) }
                            })
                        }
                    }

                    ToolOutput(
                        payloadJson = buildJsonObject {
                            put("ok", true)
                            put("mode", mode)
                            put("base", req.base.uppercase())
                            put("quotes", JsonArray(req.quotes.map { JsonPrimitive(it) }))
                            if (amount != null) put("inputAmount", amount.toPlainString())
                            put("totalRows", allRows.size)
                            put("returnedRows", minOf(allRows.size, maxRows))
                            if (allRows.size > maxRows) put("truncated", true)
                            put("latestDateInResult", allRows.maxOfOrNull { it.date } ?: "")
                            put("quoteSummaries", statsJson)
                            put("rates", rowsJson)
                            put("source", "Exchange rates: Frankfurter (frankfurter.dev)")
                            put(
                                "message",
                                "汇率为官方/央行参考中间价（非实时盘口价），每日更新一次或数次，请以各行 date 标注的实际数据日期为准。" +
                                    "向用户汇报时保留必要的有效数字（不要抄十几位小数），若带了 convertedAmount 直接引用工具算好的数值无需再心算。"
                            )
                        }.toString(),
                        summary = if (allRows.size == 1) "${allRows.first().base}/${allRows.first().quote} 汇率 ${allRows.first().rate}" else "查到 ${allRows.size} 条汇率（${allRows.maxOfOrNull { it.date }}）",
                        taskIds = emptyList()
                    )
                }
            }
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return errorOut(
                code = "FX_QUERY_FAILED",
                message = e.message ?: "汇率查询失败，请稍后重试",
                summary = "汇率查询失败：${(e.message ?: "错误").take(30)}"
            )
        }
    }
}
