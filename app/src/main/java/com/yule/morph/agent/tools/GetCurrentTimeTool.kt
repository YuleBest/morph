package com.yule.morph.agent.tools

import com.yule.morph.agent.core.AgentTool
import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.agent.core.ContextTimeNote
import com.yule.morph.agent.core.ToolOutput
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** Fetches real device current date/time. Default permission ALLOW (no approval prompt). */
class GetCurrentTimeTool(
    private val instantProvider: () -> Instant = { Instant.now() },
    private val defaultZoneProvider: () -> ZoneId = { ZoneId.systemDefault() }
) : AgentTool {
    override val name: String = "get_current_time"

    override val description: String =
        "获取当前真实的日期与时间（精确到秒，含星期、本地时区偏移、Unix 秒/毫秒时间戳）。" +
            "用于判断「现在几点」「今年/今天/本周是哪一天」等需要当前时间的问题，不要凭训练记忆猜测当前年份日期。"

    override val systemPromptHint: String =
        "涉及当前时间或「今年/今天/现在/本月」等相对日期时先调 get_current_time（默认放行），不要凭记忆猜当前年份日期"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("timezone", buildJsonObject {
                put("type", "string")
                put("description", "可选：IANA 时区 ID（如 Asia/Shanghai、UTC、America/New_York），省略则使用本机当前时区")
            })
        })
    }

    override fun needsApproval(arguments: JsonObject): Boolean = false

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
        val tzArg = (arguments["timezone"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val zone: ZoneId = if (tzArg.isEmpty()) {
            defaultZoneProvider()
        } else {
            try {
                ZoneId.of(tzArg)
            } catch (e: DateTimeException) {
                return ToolOutput(
                    payloadJson = buildJsonObject {
                        put("ok", false)
                        put("code", "INVALID_TIMEZONE")
                        put("message", "无法识别时区「$tzArg」，请传 IANA 时区 ID（如 Asia/Shanghai、UTC）或省略 timezone 使用本机时区。")
                    }.toString(),
                    summary = "时区名无效：$tzArg"
                )
            }
        }

        val instant = instantProvider()
        val zdt = instant.atZone(zone)
        val weekday = ContextTimeNote.chineseWeekday(zdt.dayOfWeek)
        val shortWd = ContextTimeNote.shortWeekday(zdt.dayOfWeek)
        val dateStr = ContextTimeNote.formatDate(zdt)
        val timeStr = ContextTimeNote.formatTime(zdt)

        return ToolOutput(
            payloadJson = buildJsonObject {
                put("ok", true)
                put("datetime", ContextTimeNote.formatDateTime(zdt))
                put("date", dateStr)
                put("time", timeStr)
                put("iso8601", zdt.toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
                put("weekday", weekday)
                put("timezone", zone.id)
                put("utcOffset", ContextTimeNote.offsetString(zdt))
                put("epochSeconds", zdt.toEpochSecond().toString())
                put("epochMillis", instant.toEpochMilli().toString())
            }.toString(),
            summary = "当前时间 $dateStr $timeStr（$shortWd）"
        )
    }
}
