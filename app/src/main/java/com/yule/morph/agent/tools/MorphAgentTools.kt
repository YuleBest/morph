package com.yule.morph.agent.tools

import com.yule.morph.agent.core.AgentTool
import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.agent.core.ToolOutput
import com.yule.morph.conversion.TargetCatalog
import com.yule.morph.conversion.UnitConverter
import com.yule.morph.job.PresetOptionsSpec
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

fun createMorphAgentTools(autoApproveProvider: () -> Boolean = { false }): List<AgentTool> = listOf(
    InspectFilesTool(),
    GetPresetSchemaTool(),
    SearchPresetsTool(),
    UnitConvertTool(),
    ConvertBaseTool(),
    ConvertTimestampTool(),
    ValidatePlanTool(),
    SubmitConversionJobsTool(autoApproveProvider),
    AwaitTasksTool(),
    AskUserTool(),
    CalculateTool(),
    DeliverFilesTool()
)

private fun toolJson(block: JsonObjectBuilder.() -> Unit): String = buildJsonObject(block).toString()

private fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.trim()

private fun JsonObject.intArg(key: String): Int? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.toIntOrNull()

private fun JsonObject.boolArg(key: String, default: Boolean): Boolean {
    val raw = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase() ?: return default
    return when (raw) {
        "true", "1", "yes" -> true
        "false", "0", "no" -> false
        else -> default
    }
}

private fun JsonObject.stringList(key: String): List<String> {
    val el = this[key] ?: return emptyList()
    if (el is JsonArray) {
        return el.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotBlank) }
    }
    val single = (el as? JsonPrimitive)?.contentOrNull?.trim()
    return if (!single.isNullOrEmpty()) listOf(single) else emptyList()
}

private fun stringProp(description: String? = null): JsonObject = buildJsonObject {
    put("type", "string")
    if (description != null) put("description", description)
}

private fun stringArrayProp(description: String? = null): JsonObject = buildJsonObject {
    put("type", "array")
    put("items", stringProp())
    if (description != null) put("description", description)
}

private fun requiredArray(vararg keys: String): JsonArray = buildJsonArray {
    keys.forEach { add(JsonPrimitive(it)) }
}

private fun jobsParametersSchema(): JsonObject = buildJsonObject {
    put("type", "object")
    put("properties", buildJsonObject {
        put("jobs", buildJsonObject {
            put("type", "array")
            put("description", "转换任务项列表，每项对应一个预设与若干会话文件")
            put("items", buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject {
                    put("presetId", stringProp("目标预设 id，可通过 search_presets 或 get_preset_schema 查询"))
                    put("fileIds", stringArrayProp("会话文件编号，如 f1、f2"))
                    put("options", buildJsonObject {
                        put("type", "object")
                        put("description", "预设参数，可通过 get_preset_schema 查询支持项与示例")
                    })
                    put("outputBaseName", stringProp("可选，输出文件名（不含扩展名）"))
                })
                put("required", requiredArray("presetId", "fileIds"))
            })
        })
    })
    put("required", requiredArray("jobs"))
}

internal class InspectFilesTool : AgentTool {
    override val name: String = "inspect_files"
    override val description: String =
        "识别当前会话附加文件的真实格式（读取文件头魔数而非只看后缀），返回文件大小、检测格式以及每个文件兼容的转换目标预设。当用户附加文件后，在规划转换前优先调用。"
    override val systemPromptHint: String =
        "文件编号 f1/f2 只能来自会话附件列表或工具返回，禁止编造。"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("fileIds", stringArrayProp("会话文件编号，如 f1、f2"))
        })
        put("required", requiredArray("fileIds"))
    }

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
        val ids = arguments.stringList("fileIds")
        if (ids.isEmpty()) {
            return ToolOutput(
                payloadJson = toolJson {
                    put("ok", false)
                    put("code", "EMPTY_FILE_IDS")
                    put("message", "fileIds 不能为空，请传入用户已附加文件的编号（f1 等）")
                },
                summary = "fileIds 不能为空"
            )
        }
        val raw = env.inspectFilesJson(ids)
        val parsed = runCatching { Json.parseToJsonElement(raw) }.getOrNull()
        val payload = if (parsed is JsonObject || parsed is JsonArray) {
            raw
        } else {
            toolJson {
                put("ok", true)
                put("raw", raw)
            }
        }
        val fileCount = ((parsed as? JsonObject)?.get("files") as? JsonArray)?.size ?: ids.size
        return ToolOutput(
            payloadJson = payload,
            summary = "已检查 $fileCount 个文件的格式"
        )
    }
}

internal class GetPresetSchemaTool : AgentTool {
    override val name: String = "get_preset_schema"
    override val description: String =
        "查询一个或多个转换目标预设的详细参数说明、示例参数、最小输入文件数与源格式白名单。在规划 options 前调用。"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("presetIds", stringArrayProp("目标预设 id 列表，如 image_jpg、pdf_merge"))
            put("presetId", stringProp("单个目标预设 id（可选，兼容写法）"))
        })
    }

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
        val ids = (arguments.stringList("presetIds") + arguments.stringList("presetId")).distinct()
        val found = mutableListOf<com.yule.morph.conversion.TargetPreset>()
        val notFound = mutableListOf<String>()
        for (id in ids) {
            val preset = TargetCatalog.byId(id)
            if (preset != null) found += preset else notFound += id
        }
        val presetsJson = buildJsonArray {
            found.forEach { p ->
                add(buildJsonObject {
                    put("id", p.id)
                    put("label", p.label)
                    put("shortName", p.shortName)
                    put("description", p.description)
                    put("combineInputs", p.combineInputs)
                    put("minInputs", PresetOptionsSpec.minInputCount(p))
                    put("targetToken", p.targetToken)
                    put("optionsNotes", PresetOptionsSpec.schemaNotes(p))
                    put("exampleOptions", PresetOptionsSpec.exampleOptions(p))
                    val whitelist = p.sourceWhitelist
                    if (whitelist == null) {
                        put("whitelist", JsonNull)
                    } else {
                        put("whitelist", buildJsonArray {
                            whitelist.forEach { add(JsonPrimitive(it.name)) }
                        })
                    }
                })
            }
        }
        val payload = toolJson {
            put("ok", found.isNotEmpty())
            put("presets", presetsJson)
            put("notFound", buildJsonArray { notFound.forEach { add(JsonPrimitive(it)) } })
        }
        return ToolOutput(payload, "查询了 ${found.size} 个预设的参数说明")
    }
}

internal class SearchPresetsTool : AgentTool {
    override val name: String = "search_presets"
    override val description: String =
        "按关键词搜索可用的转换目标预设，返回预设 id、名称与说明。不确定预设 id 时先搜索。"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("query", stringProp("搜索关键词，如 pdf、图片、mp3；留空返回常用预设"))
            put("limit", buildJsonObject {
                put("type", "integer")
                put("description", "返回数量上限，默认 12，范围 1–25")
            })
        })
        put("required", requiredArray("query"))
    }

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
        val query = arguments.str("query").orEmpty()
        val limit = (arguments.intArg("limit") ?: 12).coerceIn(1, 25)
        val results = TargetCatalog.search(query).take(limit)
        val resultsJson = buildJsonArray {
            results.forEach { p ->
                add(buildJsonObject {
                    put("id", p.id)
                    put("label", p.label)
                    put("shortName", p.shortName)
                    put("description", p.description)
                    put("mode", p.mode.label)
                    put("combineInputs", p.combineInputs)
                })
            }
        }
        val payload = toolJson {
            put("ok", true)
            put("query", query)
            put("count", results.size)
            put("results", resultsJson)
        }
        val summary = if (query.isBlank()) "常用预设 ${results.size} 个" else "找到 ${results.size} 个匹配「$query」的预设"
        return ToolOutput(payload, summary)
    }
}

internal class UnitConvertTool : AgentTool {
    override val name: String = "unit_convert"
    override val description: String =
        "单位换算（长度、面积、体积、重量、温度、速度、压强、功率），支持小数与负数。"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("category", buildJsonObject {
                put("type", "string")
                put("enum", buildJsonArray {
                    listOf("length", "area", "volume", "weight", "temperature", "speed", "pressure", "power")
                        .forEach { add(JsonPrimitive(it)) }
                })
                put("description", "单位分类 id")
            })
            put("value", stringProp("十进制数字字符串，如 1.5 或 -40"))
            put("fromUnit", stringProp("源单位 id，如 m、km、in、cm；温度使用 c/f/k"))
            put("toUnit", stringProp("目标单位 id，如 cm、ft；温度使用 c/f/k"))
        })
        put("required", requiredArray("category", "value", "fromUnit", "toUnit"))
    }

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
        val category = arguments.str("category").orEmpty()
        val valueText = arguments.str("value").orEmpty()
        val fromUnit = arguments.str("fromUnit").orEmpty()
        val toUnit = arguments.str("toUnit").orEmpty()
        val value = valueText.toBigDecimalOrNull()
        if (value == null) {
            return ToolOutput(
                payloadJson = toolJson {
                    put("ok", false)
                    put("code", "INVALID_NUMBER")
                    put("message", "value 必须是合法数字字符串，如 1.5 或 -40")
                },
                summary = "数值格式不正确"
            )
        }
        val firstAttempt = runCatching { UnitConverter.convertBig(category, value, fromUnit, toUnit) }
        val result = firstAttempt.getOrElse {
            runCatching {
                UnitConverter.convertBig(category, value, fromUnit.lowercase(), toUnit.lowercase())
            }.getOrNull()
        }
        if (result == null) {
            val cat = UnitConverter.categoryById(category)
            val message = if (cat == null) {
                val categories = UnitConverter.standardCategories.joinToString("、") { "${it.id}(${it.label})" }
                "未知的单位类别：$category。可用分类：$categories"
            } else {
                val units = cat.items.joinToString("、") { it.id }
                val reason = firstAttempt.exceptionOrNull()?.message ?: "转换失败"
                "$reason。${cat.label}（${cat.id}）可用单位 id：$units"
            }
            return ToolOutput(
                payloadJson = toolJson {
                    put("ok", false)
                    put("code", "UNIT_ERROR")
                    put("message", message)
                },
                summary = "单位转换失败"
            )
        }
        val formatted = UnitConverter.formatDecimal(result, 12)
        val payload = toolJson {
            put("ok", true)
            put("category", category)
            put("value", valueText)
            put("fromUnit", fromUnit)
            put("toUnit", toUnit)
            put("result", formatted)
            put("resultNumber", result.toPlainString())
        }
        return ToolOutput(payload, "$valueText $fromUnit = $formatted $toUnit")
    }
}

internal class ConvertBaseTool : AgentTool {
    override val name: String = "convert_base"
    override val description: String =
        "进制转换，支持 2–36 进制；不传 toRadix 时同时返回 2/8/10/16 进制结果。"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("input", stringProp("待转换的数字字符串，如 255"))
            put("fromRadix", buildJsonObject {
                put("type", "integer")
                put("description", "源进制，2–36，如 10、16")
            })
            put("toRadix", buildJsonObject {
                put("type", "integer")
                put("description", "目标进制，2–36；不传则返回 2/8/10/16 进制结果")
            })
        })
        put("required", requiredArray("input", "fromRadix"))
    }

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
        val input = arguments.str("input").orEmpty()
        if (input.isEmpty()) {
            return ToolOutput(
                payloadJson = toolJson {
                    put("ok", false)
                    put("code", "INVALID_INPUT")
                    put("message", "input 不能为空，请输入待转换的数字字符串")
                },
                summary = "进制转换失败"
            )
        }
        val fromRadix = arguments.intArg("fromRadix")
        if (fromRadix == null || fromRadix !in 2..36) {
            return ToolOutput(
                payloadJson = toolJson {
                    put("ok", false)
                    put("code", "INVALID_RADIX")
                    put("message", "fromRadix 必须是 2 到 36 之间的整数")
                },
                summary = "进制转换失败"
            )
        }
        val toRadix = arguments.intArg("toRadix")
        if (toRadix != null && toRadix in 2..36) {
            val converted = runCatching { UnitConverter.convertBase(input, fromRadix, toRadix) }
            return converted.fold(
                onSuccess = { value ->
                    val payload = toolJson {
                        put("ok", true)
                        put("input", input)
                        put("fromRadix", fromRadix)
                        put("toRadix", toRadix)
                        put("result", value)
                    }
                    ToolOutput(payload, "$input（$fromRadix 进制）= $value（$toRadix 进制）")
                },
                onFailure = { e ->
                    val message = "进制转换失败：${e.message ?: "请检查输入是否为合法的 $fromRadix 进制数字"}。示例：input=\"255\", fromRadix=10, toRadix=16"
                    ToolOutput(
                        toolJson {
                            put("ok", false)
                            put("code", "BASE_ERROR")
                            put("message", message)
                        },
                        "进制转换失败"
                    )
                }
            )
        }
        val all = runCatching { UnitConverter.convertBaseToAll(input, fromRadix) }
        return all.fold(
            onSuccess = { map ->
                val mapJson = buildJsonObject {
                    map.forEach { (radix, value) -> put(radix.toString(), value) }
                }
                val payload = buildJsonObject {
                    put("ok", true)
                    put("input", input)
                    put("fromRadix", fromRadix)
                    put("results", mapJson)
                    map.forEach { (radix, value) -> put(radix.toString(), value) }
                }.toString()
                ToolOutput(payload, "$input（$fromRadix 进制）已转换为 2/8/10/16 进制")
            },
            onFailure = { e ->
                val message = "进制转换失败：${e.message ?: "请检查输入是否为合法的 $fromRadix 进制数字"}。示例：input=\"255\", fromRadix=10"
                ToolOutput(
                    toolJson {
                        put("ok", false)
                        put("code", "BASE_ERROR")
                        put("message", message)
                    },
                    "进制转换失败"
                )
            }
        )
    }
}

internal class ConvertTimestampTool : AgentTool {
    override val name: String = "convert_timestamp"
    override val description: String =
        "时间戳与日期时间互转：数字输入按 Unix 时间戳解析，其他输入按日期时间字符串解析。"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("input", stringProp("时间戳或日期时间字符串，如 0、1700000000、2024-01-01 12:00:00"))
            put("unit", buildJsonObject {
                put("type", "string")
                put("enum", buildJsonArray {
                    listOf("auto", "seconds", "millis").forEach { add(JsonPrimitive(it)) }
                })
                put("description", "时间戳单位，默认 auto（按位数自动判断）")
            })
            put("utc", buildJsonObject {
                put("type", "boolean")
                put("description", "是否按 UTC 输出与解析，默认 false（本地时区）")
            })
        })
        put("required", requiredArray("input"))
    }

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
        val input = arguments.str("input").orEmpty()
        val unit = arguments.str("unit")?.lowercase().orEmpty().ifEmpty { "auto" }
        val utc = arguments.boolArg("utc", false)
        val zone: ZoneId = if (utc) ZoneOffset.UTC else ZoneId.systemDefault()
        val mode = when (unit) {
            "seconds" -> UnitConverter.TimestampUnitMode.SECONDS
            "millis" -> UnitConverter.TimestampUnitMode.MILLIS
            else -> UnitConverter.TimestampUnitMode.AUTO
        }
        if (input.isEmpty()) {
            return ToolOutput(
                payloadJson = toolJson {
                    put("ok", false)
                    put("code", "TIMESTAMP_ERROR")
                    put("message", "input 不能为空，示例：时间戳 0 或日期 \"2024-01-01 12:00:00\"")
                },
                summary = "时间解析失败"
            )
        }
        val trimmed = input.trim()
        val instant = runCatching {
            if (Regex("""-?\d+""").matches(trimmed)) {
                UnitConverter.timestampToInstant(trimmed, mode)
            } else {
                UnitConverter.dateTimeToInstant(trimmed, zone)
            }
        }.getOrElse { e ->
            return ToolOutput(
                payloadJson = toolJson {
                    put("ok", false)
                    put("code", "TIMESTAMP_ERROR")
                    put(
                        "message",
                        "无法解析时间或时间戳：$input。示例：时间戳 0 或 1700000000；日期 \"2024-01-01 12:00:00\" 或 \"2024-01-01T12:00:00Z\"（${e.message ?: "格式不支持"}）"
                    )
                },
                summary = "时间解析失败"
            )
        }
        val datetime = UnitConverter.formatDateTime(instant, zone)
        val payload = toolJson {
            put("ok", true)
            put("datetime", datetime)
            put("iso8601", UnitConverter.formatIso(instant, zone))
            put("epochSeconds", UnitConverter.formatEpochSeconds(instant))
            put("epochMillis", UnitConverter.formatEpochMillis(instant))
            put("utc", utc)
        }
        return ToolOutput(payload, datetime)
    }
}

internal class ValidatePlanTool : AgentTool {
    override val name: String = "validate_plan"
    override val description: String =
        "对一批转换计划做纯本地预检（不真正执行）：检查预设存在、文件编号有效、源格式兼容、最小文件数与参数合法性，返回修正建议与任务摘要。复杂任务在 submit_conversion_jobs 之前可先调用自查。"

    override fun parametersSchema(): JsonObject = jobsParametersSchema()

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
        val jobs = AgentPlanValidator.extractJobs(arguments)
        val result = AgentPlanValidator(env).validate(jobs)
        val payload = toolJson {
            put("ok", result.valid)
            put("summary", result.summaryText)
            put("errors", buildJsonArray { result.errors.forEach { add(JsonPrimitive(it)) } })
            put("adjustments", buildJsonArray { result.adjustments.forEach { add(JsonPrimitive(it)) } })
            put("taskCount", result.tasks.size)
        }
        val summary = if (result.valid) {
            "方案预检通过（${result.tasks.size} 个任务）"
        } else {
            "方案预检有 ${result.errors.size} 个问题待修正"
        }
        return ToolOutput(payload, summary)
    }
}

internal class SubmitConversionJobsTool(
    private val autoApproveProvider: () -> Boolean
) : AgentTool {
    override val name: String = "submit_conversion_jobs"
    override val description: String =
        "将经过确认的转换计划提交到 Morph 后台转换队列执行。系统会先自动做本地预检，预检失败不会入队而是返回错误供你修正参数或预设；预检通过且需要确认时会先请用户确认。"

    override fun parametersSchema(): JsonObject = jobsParametersSchema()

    override fun needsApproval(arguments: JsonObject): Boolean =
        runCatching { !autoApproveProvider() }.getOrDefault(true)

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
        val jobs = AgentPlanValidator.extractJobs(arguments)
        val result = AgentPlanValidator(env).validate(jobs)
        if (!result.valid || result.tasks.isEmpty()) {
            val errors = result.errors.ifEmpty { listOf("没有可执行的转换任务") }
            val payload = toolJson {
                put("ok", false)
                put("code", "PLAN_INVALID")
                put("errors", buildJsonArray { errors.forEach { add(JsonPrimitive(it)) } })
                put("adjustments", buildJsonArray { result.adjustments.forEach { add(JsonPrimitive(it)) } })
            }
            return ToolOutput(payload, "方案预检未通过（${errors.size} 个问题）")
        }
        val submitted = env.submitJobs(result.tasks, result.summaryText)
        return ToolOutput(submitted.payloadJson, submitted.summary, submitted.taskIds)
    }
}

internal class AwaitTasksTool : AgentTool {
    override val name: String = "await_tasks"
    override val description: String =
        "在本地等待一批已入队的后台转换任务完成并返回产物保存路径、大小或失败原因。等待期间不消耗模型 token。若超时未完成，可以告知用户任务继续在后台运行，或最多再调用一次本工具等待。"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("taskIds", stringArrayProp("已提交任务返回的任务 id 列表"))
            put("timeoutSec", buildJsonObject {
                put("type", "integer")
                put("description", "最长等待秒数，默认 60，范围 5–300")
            })
        })
        put("required", requiredArray("taskIds"))
    }

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
        val ids = arguments.stringList("taskIds")
        if (ids.isEmpty()) {
            return ToolOutput(
                payloadJson = toolJson {
                    put("ok", false)
                    put("code", "EMPTY_TASK_IDS")
                    put("message", "taskIds 不能为空，请传入 submit_conversion_jobs 返回的任务 id")
                },
                summary = "taskIds 不能为空"
            )
        }
        val timeoutSec = (arguments.intArg("timeoutSec") ?: 60).coerceIn(5, 300)
        val result = env.awaitTasks(ids, timeoutSec * 1000L)
        return ToolOutput(result.payloadJson, result.summary, ids)
    }
}

internal class AskUserTool : AgentTool {
    override val name: String = "ask_user"
    override val description: String =
        "当缺少关键信息或需要在多个方案中选择而无法合理推断时，向用户提问。可附带建议选项。用户回答后会作为工具结果返回给你。不要为可以通过默认值合理处理的小事频繁提问。"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("questions", buildJsonObject {
                put("type", "array")
                put("items", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("id", stringProp("问题编号，如 q1"))
                        put("question", stringProp("向用户提出的问题"))
                        put("options", stringArrayProp("可选，建议选项列表"))
                        put("selection_type", buildJsonObject {
                            put("type", "string")
                            put("enum", buildJsonArray {
                                listOf("text", "single", "multi").forEach { add(JsonPrimitive(it)) }
                            })
                            put("description", "回答类型：text 文本 / single 单选 / multi 多选")
                        })
                    })
                    put("required", requiredArray("id", "question"))
                })
            })
        })
        put("required", requiredArray("questions"))
    }

    override fun needsApproval(arguments: JsonObject): Boolean = true

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput = ToolOutput(
        payloadJson = """{"ok":false,"code":"HITL_ONLY","message":"ask_user 由用户交互直接处理"}""",
        summary = "等待用户回答"
    )
}
