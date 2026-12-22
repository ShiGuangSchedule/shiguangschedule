package com.xingheyuzhuan.shiguangschedule.data.repository

import com.xingheyuzhuan.shiguangschedule.data.model.NotificationCourseModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.koin.core.annotation.Single
import kotlin.time.Clock

/**
 * 课表数据查询仓库。
 */
@Single
class ScheduleQueryRepository(
    private val appSettingsRepository: AppSettingsRepository,
    private val courseTableRepository: CourseTableRepository,
    private val timeScheduleRepository: TimeScheduleRepository,
) {

    /**
     * 监听当前激活课表的课程、作息、课表配置与提醒设置变化。
     *
     * @return 相关数据变化时发射的数据流
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeScheduleDataChanges(): Flow<Unit> = appSettingsRepository.getAppSettings()
        .map { settings ->
            Triple(
                settings.currentCourseTableId,
                settings.reminderEnabled to settings.remindBeforeMinutes,
                settings.holidays,
            )
        }
        .distinctUntilChanged()
        .flatMapLatest { (tableId, _, _) ->
            if (tableId.isBlank()) {
                flowOf(Unit)
            } else {
                combine(
                    courseTableRepository.getCoursesWithWeeksByTableId(tableId),
                    appSettingsRepository.getCourseTableConfigFlow(tableId),
                    timeScheduleRepository.getTimeScheduleFlowByTableId(tableId),
                ) { _, _, _ -> Unit }
            }
        }

    /**
     * 查询当前激活课表在参考日期当天，以及其后第一个有课日期的课程。
     *
     * 当天课程不做时间过滤，结果按开始时间排序，节假日自动跳过。
     *
     * @param date 参考日期，默认取当前日期
     * @return 当天与下一个有课日期的课程列表
     */
    suspend fun getCurrentAndNextCourses(
        date: LocalDate = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date,
    ): List<NotificationCourseModel> {
        val settings = appSettingsRepository.getAppSettingsOnce()
        val tableId = settings.currentCourseTableId
        if (tableId.isBlank()) return emptyList()

        val config = appSettingsRepository.getCourseTableConfigFlow(tableId).first() ?: return emptyList()
        val semesterStart = config.semesterStartDate
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: return emptyList()

        val alignOffset = (semesterStart.dayOfWeek.isoDayNumber - config.firstDayOfWeek + 7) % 7
        val alignedStart = semesterStart.minus(alignOffset, DateTimeUnit.DAY)
        val semesterEnd = alignedStart.plus(config.semesterTotalWeeks * 7 - 1, DateTimeUnit.DAY)

        if (date > semesterEnd) return emptyList()

        val holidayDates = settings.holidays
            .filter { it.isHoliday }
            .flatMap { it.dates }
            .toSet()
        val coursesWithWeeks = courseTableRepository.getCoursesWithWeeksByTableId(tableId).first()

        suspend fun coursesFor(targetDate: LocalDate): List<NotificationCourseModel> {
            if (targetDate !in alignedStart..semesterEnd || targetDate in holidayDates) {
                return emptyList()
            }
            val weekNumber = appSettingsRepository.getWeekIndexAtDate(
                targetDate = targetDate,
                startDateStr = config.semesterStartDate,
                firstDayOfWeekInt = config.firstDayOfWeek,
            ) ?: return emptyList()
            if (weekNumber !in 1..config.semesterTotalWeeks) return emptyList()

            val dayOfWeek = targetDate.dayOfWeek.isoDayNumber
            val dayCourses = coursesWithWeeks.filter { courseWithWeeks ->
                courseWithWeeks.course.day == dayOfWeek &&
                        courseWithWeeks.weeks.any { it.weekNumber == weekNumber }
            }
            if (dayCourses.isEmpty()) return emptyList()

            val slotMap = timeScheduleRepository
                .getEffectiveTimeSlotsOnce(tableId, targetDate)
                .associateBy { it.number }
            return dayCourses.mapNotNull { courseWithWeeks ->
                val course = courseWithWeeks.course
                val startText: String
                val endText: String
                if (course.isCustomTime) {
                    startText = course.customStartTime ?: return@mapNotNull null
                    endText = course.customEndTime ?: return@mapNotNull null
                } else {
                    val startSlot = course.startSection?.let { slotMap[it] } ?: return@mapNotNull null
                    val endSlot = course.endSection?.let { slotMap[it] } ?: return@mapNotNull null
                    startText = startSlot.startTime
                    endText = endSlot.endTime
                }
                val startTime = runCatching { LocalTime.parse(startText) }.getOrNull()
                    ?: return@mapNotNull null
                val endTime = runCatching { LocalTime.parse(endText) }.getOrNull()
                    ?: return@mapNotNull null

                NotificationCourseModel(
                    name = course.name,
                    teacher = course.teacher,
                    position = course.position,
                    start = LocalDateTime(targetDate, startTime),
                    end = LocalDateTime(targetDate, endTime),
                )
            }
        }

        val todayCourses = coursesFor(date)
        var nextDate = if (date < alignedStart) alignedStart else date.plus(1, DateTimeUnit.DAY)
        while (nextDate <= semesterEnd) {
            val nextCourses = coursesFor(nextDate)
            if (nextCourses.isNotEmpty()) {
                return (todayCourses + nextCourses).sortedBy { it.start }
            }
            nextDate = nextDate.plus(1, DateTimeUnit.DAY)
        }
        return todayCourses.sortedBy { it.start }
    }

}
