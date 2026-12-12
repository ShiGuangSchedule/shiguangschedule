package com.xingheyuzhuan.shiguangschedule.tool.calendar

import kotlinx.datetime.LocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** 与后端无关的日历事件模型，可转换为 ICS、系统日历等格式。 */
data class CalendarEvent(
    /** 事件全局唯一标识，写入 ICS 的 UID；默认随机 UUID，每次构建都是新值。 */
    val uid: String = Uuid.random().toString(),
    /** 事件标题，对应 ICS 的 SUMMARY。 */
    val title: String,
    /** 开始时间（本地时间，时区由 [timeZoneId] 解释）。 */
    val start: LocalDateTime,
    /** 结束时间（本地时间，必须晚于 [start]）。 */
    val end: LocalDateTime,
    /** 地点，对应 ICS 的 LOCATION；为空则不写入。 */
    val location: String = "",
    /** 描述，对应 ICS 的 DESCRIPTION；为空则不写入。 */
    val description: String = "",
    /** 提前提醒的分钟数，取值范围 0..60，0 表示准时；为 null 时不生成提醒。 */
    val alarmMinutes: Int? = null,
    /** 解释 [start]/[end] 的时区 ID，用于转换为 ICS 的 UTC 时间。 */
    val timeZoneId: String = DEFAULT_TIME_ZONE_ID
) {
    init {
        require(end > start) { "CalendarEvent end must be after start" }
    }

    companion object {
        const val DEFAULT_TIME_ZONE_ID = "Asia/Shanghai"

        fun nowUtcStamp(): String {
            fun Instant.icsUtc(): String =
                toString().replace("-", "").replace(":", "").substringBefore(".") + "Z"
            return Clock.System.now().icsUtc()
        }
    }
}
