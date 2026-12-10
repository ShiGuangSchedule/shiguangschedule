package com.xingheyuzhuan.shiguangschedule.tool.calendar

import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseWithWeeks
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeSlot
import com.xingheyuzhuan.shiguangschedule.data.repository.AppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.CourseTableRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.TimeScheduleRepository
import kotlinx.coroutines.flow.first
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.getString
import org.koin.core.annotation.Single
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.course_teacher_prefix

/** 将课表数据转换为 [CalendarEvent] 列表。 */
@Single
class CalendarEventBuilder(
    private val courseTableRepository: CourseTableRepository,
    private val appSettingsRepository: AppSettingsRepository,
    private val timeScheduleRepository: TimeScheduleRepository
) {

    private val dayOfWeekMap = mapOf(
        1 to DayOfWeek.MONDAY,
        2 to DayOfWeek.TUESDAY,
        3 to DayOfWeek.WEDNESDAY,
        4 to DayOfWeek.THURSDAY,
        5 to DayOfWeek.FRIDAY,
        6 to DayOfWeek.SATURDAY,
        7 to DayOfWeek.SUNDAY
    )

    /**
     * 按课表 ID 构建事件；无开学日期时返回空列表。
     * [alarmMinutes] 由调用方决定，null 表示不提醒。
     */
    suspend fun buildForTable(tableId: String, alarmMinutes: Int?): List<CalendarEvent> {
        val config = appSettingsRepository.getCourseConfigOnce(tableId) ?: return emptyList()
        val startDate = config.semesterStartDate?.let { LocalDate.parse(it) } ?: return emptyList()
        val courses = courseTableRepository.getCoursesWithWeeksByTableId(tableId).first()
        val holidays = appSettingsRepository.getAppSettingsOnce().holidays
            .filter { it.isHoliday }
            .flatMap { it.dates }
            .toSet()
        return build(
            courses = courses,
            getTimeSlotsForDate = { date -> timeScheduleRepository.getEffectiveTimeSlotsOnce(tableId, date) },
            semesterStartDate = startDate,
            semesterTotalWeeks = config.semesterTotalWeeks,
            firstDayOfWeekInt = config.firstDayOfWeek,
            alarmMinutes = alarmMinutes,
            isHolidayDate = { date -> date in holidays }
        )
    }

    /** 使用应用内置的提醒设置构建事件，供 CalDAV 同步等自动写入使用。 */
    suspend fun buildForTableWithBuiltInAlarm(tableId: String): List<CalendarEvent> =
        buildForTable(tableId, appSettingsRepository.getAppSettingsOnce().remindBeforeMinutes)
    suspend fun build(
        courses: List<CourseWithWeeks>,
        getTimeSlotsForDate: suspend (LocalDate) -> List<TimeSlot>,
        semesterStartDate: LocalDate,
        semesterTotalWeeks: Int,
        firstDayOfWeekInt: Int,
        alarmMinutes: Int? = null,
        isHolidayDate: suspend (LocalDate) -> Boolean = { false },
        timeZoneId: String = CalendarEvent.DEFAULT_TIME_ZONE_ID
    ): List<CalendarEvent> {
        if (semesterTotalWeeks <= 0) return emptyList()

        val firstDayOfWeek = dayOfWeekMap[firstDayOfWeekInt] ?: DayOfWeek.MONDAY
        val diff = (semesterStartDate.dayOfWeek.isoDayNumber - firstDayOfWeek.isoDayNumber + 7) % 7
        val alignedSemesterStart = semesterStartDate.minus(diff.toLong(), DateTimeUnit.DAY)

        val result = mutableListOf<CalendarEvent>()
        val safeAlarm = alarmMinutes?.takeIf { it in 0..60 }

        courses.forEach { courseWithWeeks ->
            val course = courseWithWeeks.course
            val dayOfWeek = dayOfWeekMap[course.day] ?: return@forEach
            val description = if (course.teacher.isNotBlank()) {
                getString(Res.string.course_teacher_prefix, course.teacher)
            } else ""

            courseWithWeeks.weeks.map { it.weekNumber }.forEach { week ->
                val dayOffset = (dayOfWeek.isoDayNumber - firstDayOfWeek.isoDayNumber + 7) % 7
                val date = alignedSemesterStart
                    .plus((week - 1).toLong(), DateTimeUnit.WEEK)
                    .plus(dayOffset.toLong(), DateTimeUnit.DAY)

                if (alignedSemesterStart.daysUntil(date) / 7 + 1 > semesterTotalWeeks) return@forEach
                if (isHolidayDate(date)) return@forEach

                val startTime: LocalTime
                val endTime: LocalTime
                if (course.isCustomTime) {
                    val s = course.customStartTime ?: return@forEach
                    val e = course.customEndTime ?: return@forEach
                    startTime = runCatching { LocalTime.parse(s) }.getOrElse { return@forEach }
                    endTime = runCatching { LocalTime.parse(e) }.getOrElse { return@forEach }
                } else {
                    val slots = getTimeSlotsForDate(date).associateBy { it.number }
                    val s = course.startSection?.let { slots[it]?.startTime } ?: return@forEach
                    val e = course.endSection?.let { slots[it]?.endTime } ?: return@forEach
                    startTime = runCatching { LocalTime.parse(s) }.getOrElse { return@forEach }
                    endTime = runCatching { LocalTime.parse(e) }.getOrElse { return@forEach }
                }

                result += CalendarEvent(
                    title = course.name,
                    start = LocalDateTime(date, startTime),
                    end = LocalDateTime(date, endTime),
                    location = course.position,
                    description = description,
                    alarmMinutes = safeAlarm,
                    timeZoneId = timeZoneId
                )
            }
        }

        return result
    }
}
