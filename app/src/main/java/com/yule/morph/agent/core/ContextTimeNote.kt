package com.yule.morph.agent.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Pure helpers for formatting current time and long-turn-gap context notes. */
object ContextTimeNote {
    const val DEFAULT_GAP_THRESHOLD_MS: Long = 30L * 60_000L
    private val dateTimeFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val dateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val timeFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun chineseWeekday(day: DayOfWeek): String = when (day) {
        DayOfWeek.MONDAY -> "星期一"
        DayOfWeek.TUESDAY -> "星期二"
        DayOfWeek.WEDNESDAY -> "星期三"
        DayOfWeek.THURSDAY -> "星期四"
        DayOfWeek.FRIDAY -> "星期五"
        DayOfWeek.SATURDAY -> "星期六"
        DayOfWeek.SUNDAY -> "星期日"
    }

    fun shortWeekday(day: DayOfWeek): String = chineseWeekday(day).removePrefix("星").let { "周$it" }

    fun formatDateTime(zdt: ZonedDateTime): String = zdt.format(dateTimeFmt)
    fun formatDate(zdt: ZonedDateTime): String = zdt.format(dateFmt)
    fun formatTime(zdt: ZonedDateTime): String = zdt.format(timeFmt)

    fun offsetString(zdt: ZonedDateTime): String {
        val totalSec = zdt.offset.totalSeconds
        val sign = if (totalSec >= 0) "+" else "-"
        val absSec = kotlin.math.abs(totalSec)
        val h = absSec / 3600
        val m = (absSec % 3600) / 60
        return "%s%02d:%02d".format(sign, h, m)
    }

    fun formatGapDuration(gapMs: Long): String {
        val totalMin = (gapMs / 60_000L).coerceAtLeast(1L)
        val hours = totalMin / 60
        val mins = totalMin % 60
        return when {
            hours >= 24 -> {
                val days = hours / 24
                val remH = hours % 24
                if (remH > 0) "${days} 天 ${remH} 小时" else "${days} 天"
            }
            hours > 0 -> if (mins > 0) "${hours} 小时 ${mins} 分钟" else "${hours} 小时"
            else -> "${totalMin} 分钟"
        }
    }

    /** Returns a note for model context when the turn gap is >= threshold (default 30 minutes), else null. */
    fun computeGapNote(
        previousCreatedAtMs: Long?,
        nowMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        thresholdMs: Long = DEFAULT_GAP_THRESHOLD_MS
    ): String? {
        if (previousCreatedAtMs == null || previousCreatedAtMs <= 0L) return null
        val gapMs = nowMs - previousCreatedAtMs
        if (gapMs < thresholdMs) return null
        val zdt = Instant.ofEpochMilli(nowMs).atZone(zone)
        val gapDesc = formatGapDuration(gapMs)
        return "当前本地时间 ${formatDateTime(zdt)} ${chineseWeekday(zdt.dayOfWeek)}（时区 ${zone.id}，UTC偏移 ${offsetString(zdt)}，Unix 秒 ${zdt.toEpochSecond()}）。" +
            "距离上一轮对话已过去约 $gapDesc。涉及「今年/今天/现在/本月」等相对时间时请以当前时间或 get_current_time 工具为准。"
    }
}
