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
    EnhancedUnitConvertTool(),
    ConvertBaseTool(),
    ConvertTimestampTool(),
    ValidatePlanTool(),
    SubmitConversionJobsTool(autoApproveProvider),
    AwaitTasksTool(),
    AskUserTool(),
    CalculateTool(),
    DeliverFilesTool(),
    RenameDeliveredFileTool(),
    GetCurrentTimeTool(),
    ExchangeRateTool(),
    GetTaskStatusTool(),
    CancelTasksTool()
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
            put("description", "转换任务项列表")
            put("items", buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject {
                    put("presetId", stringProp("目标预设 id"))
                    put("fileIds", stringArrayProp("输入引用：f1、taskId 或 taskId:序号"))
                    put("options", buildJsonObject {
                        put("type", "object")
                        put("description", "预设参数，用 get_preset_schema 查询")
                    })
                    put("outputBaseName", stringProp("输出文件名（不含扩展名）"))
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
        "识别会话附加文件的真实格式（读文件头魔数），返回大小、检测格式与兼容目标预设。附文件后规划转换前优先调用。"
    override val systemPromptHint: String =
        "fileIds 只能来自会话附件列表或工具返回，禁止编造。"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("fileIds", stringArrayProp("输入引用：f1、taskId 或 taskId:序号"))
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
                    put("message", "fileIds 不能为空，可传会话附件编号（f1）或已成功任务的 taskId")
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
        "批量查询目标预设的参数说明、示例参数、最小输入文件数与源格式白名单。规划 options 前调用。"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("presetIds", stringArrayProp("目标预设 id 列表"))
            put("presetId", stringProp("单个预设 id（兼容写法）"))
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
                    put("multiFileBehavior", when {
                        p.combineInputs -> "多文件合一：同一项 fileIds 传多个文件，合并生成 1 个输出（文件顺序按 fileIds 顺序）"
                        p.mode.multiInput -> "多文件批处理：按预设规则处理多个输入"
                        else -> "单文件独立转换：同一项 fileIds 传多个文件会各自单独转换，每个文件生成 1 个输出"
                    })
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
        "按关键词搜索转换目标预设，返回预设 id、名称与说明。"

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

internal class ConvertBaseTool : AgentTool {
    override val name: String = "convert_base"
    override val description: String =
        "进制转换（2–36 进制）；不传 toRadix 时返回 2/8/10/16 进制结果。"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("input", stringProp("待转换数字字符串，如 255"))
            put("fromRadix", buildJsonObject {
                put("type", "integer")
                put("description", "源进制 2–36")
            })
            put("toRadix", buildJsonObject {
                put("type", "integer")
                put("description", "目标进制 2–36，不传返回 2/8/10/16 进制")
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
        "时间戳与日期时间互转：数字按 Unix 时间戳解析，其他按日期时间字符串解析。"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("input", stringProp("时间戳或日期时间，如 1700000000、2024-01-01 12:00:00"))
            put("unit", buildJsonObject {
                put("type", "string")
                put("enum", buildJsonArray {
                    listOf("auto", "seconds", "millis").forEach { add(JsonPrimitive(it)) }
                })
                put("description", "时间戳单位，默认 auto")
            })
            put("utc", buildJsonObject {
                put("type", "boolean")
                put("description", "是否用 UTC，默认 false（本地时区）")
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
        "对转换计划做纯本地预检（不执行）：检查预设、文件编号、源格式兼容、最小文件数与参数合法性，返回修正建议。复杂任务提交前可先自查。"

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
        "将转换计划提交到后台转换队列。会先自动本地预检，失败返回错误供修正；需要确认时先请用户确认。"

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
                put("message", "本地预检未通过（程序在入队前自动拦截，未进入用户确认环节，也不是用户拒绝操作）。请阅读 errors 修正 presetId、fileIds（支持 f1、taskId 或 taskId:序号）或 options 后重新提交。")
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
        "等待一批已入队任务完成，返回产物路径、大小或失败原因。等待不消耗 token；超时可告知用户后台继续，或最多再等一次。"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("taskIds", stringArrayProp("任务 id 列表"))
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
        "缺少关键信息或需在多个方案中选择且无法推断时向用户提问，可附建议选项。小事用默认值不要频繁问。"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("questions", buildJsonObject {
                put("type", "array")
                put("items", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("id", stringProp("问题编号，如 q1"))
                        put("question", stringProp("问题内容"))
                        put("options", stringArrayProp("可选建议选项"))
                        put("selection_type", buildJsonObject {
                            put("type", "string")
                            put("enum", buildJsonArray {
                                listOf("text", "single", "multi").forEach { add(JsonPrimitive(it)) }
                            })
                            put("description", "回答类型：text/single/multi")
                        })
                    })
                    put("required", requiredArray("id", "question"))
                })
            })
        })
        put("required", requiredArray("questions"))
    }

    override val alwaysRequiresUserInteraction: Boolean = true

    override fun needsApproval(arguments: JsonObject): Boolean = true

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput = ToolOutput(
        payloadJson = """{"ok":false,"code":"HITL_ONLY","message":"ask_user 由用户交互直接处理"}""",
        summary = "等待用户回答"
    )
}
