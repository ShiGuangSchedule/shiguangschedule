package com.xingheyuzhuan.shiguangschedule.tool.calendar

import com.xingheyuzhuan.shiguangschedule.data.repository.CourseTableRepository
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import ohos_ffi.replaceCalendars
import org.koin.core.annotation.Single

/** OHOS 系统日历写入：先删除本应用创建的日历，再按传入课表逐个重建。 */
@Single
class OhosCalendarWriteSupport(
    private val courseTableRepository: CourseTableRepository,
    private val calendarEventBuilder: CalendarEventBuilder,
) : CalendarWriteSupport {

    override suspend fun write(tableIds: List<String>): Result<Unit> = runCatching {
        val tables = courseTableRepository.getAllCourseTables().first()
        val payloads = tableIds.map { tableId ->
            val table = tables.firstOrNull { it.id == tableId }
                ?: error("Course table not found")
            val events = calendarEventBuilder.buildForTableWithBuiltInAlarm(tableId)
            CalendarTablePayload(
                displayName = table.name,
                events = events.map { it.toCalendarEventPayload() },
            )
        }
        val applied = replaceCalendars(Json.encodeToString(payloads))
        check(applied) { "Calendar replacement was rejected" }
    }

    private fun CalendarEvent.toCalendarEventPayload(): CalendarEventPayload {
        val zone = TimeZone.of(timeZoneId)
        return CalendarEventPayload(
            title = title,
            startTime = start.toInstant(zone).toEpochMilliseconds(),
            endTime = end.toInstant(zone).toEpochMilliseconds(),
            description = description,
            location = location,
            timeZone = timeZoneId,
            reminderMinutes = alarmMinutes,
        )
    }
}

/** 课表日历内容。 */
@Serializable
private data class CalendarTablePayload(
    val displayName: String,
    val events: List<CalendarEventPayload>,
)

/** 日程内容；reminderMinutes 为 null 时不设置提醒。 */
@Serializable
private data class CalendarEventPayload(
    val title: String,
    val startTime: Long,
    val endTime: Long,
    val description: String,
    val location: String,
    val timeZone: String,
    val reminderMinutes: Int?,
)
