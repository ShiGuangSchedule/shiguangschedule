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
     * 查询指定课表在指定日期的课程，返回按开始时间排序的课程数据流。
     *
     * @param courseTableIds 课表 ID 列表
     * @param dates 日期列表
     * @param skipHolidays 为 true 时跳过节假日
     * @return 课程数据流，数据变化时自动更新
     */
    fun getCourses(
        courseTableIds: List<String>,
        dates: List<LocalDate>,
        skipHolidays: Boolean,
    ): Flow<List<NotificationCourseModel>> {
        if (courseTableIds.isEmpty() || dates.isEmpty()) return flowOf(emptyList())

        val holidayDatesFlow: Flow<Set<LocalDate>> = if (skipHolidays) {
            appSettingsRepository.getAppSettings().map { settings ->
                settings.holidays
                    .filter { it.isHoliday }
                    .flatMap { it.dates }
                    .toSet()
            }
        } else {
            flowOf(emptySet())
        }

        val coursesFlows = courseTableIds.flatMap { tableId ->
            dates.map { date -> observeCoursesOnDate(tableId, date, holidayDatesFlow) }
        }

        return combine(coursesFlows) { results ->
            results.flatMap { it }.sortedBy { it.start }
        }
    }

    /**
     * 查询当前激活课表未来最近的若干节课程。
     *
     * 以当前时间为基准逐日向后查找；默认跳过节假日。
     * 同一开始时间的多门课程视为同一节并一并返回，学期结束后返回已找到的课程。
     *
     * @param count 要获取的课程节数（按开始时间分组计数），非正数返回空列表
     * @return 按开始时间排序的课程列表
     */
    suspend fun getNextNotificationCourses(count: Int): List<NotificationCourseModel> {
        if (count <= 0) return emptyList()

        val tableId = appSettingsRepository.getAppSettingsOnce().currentCourseTableId
        if (tableId.isBlank()) return emptyList()

        val config = appSettingsRepository.getCourseTableConfigFlow(tableId).first() ?: return emptyList()
        val semesterStart = config.semesterStartDate
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: return emptyList()

        val alignOffset = (semesterStart.dayOfWeek.isoDayNumber - config.firstDayOfWeek + 7) % 7
        val alignedStart = semesterStart.minus(alignOffset, DateTimeUnit.DAY)
        val semesterEnd = alignedStart.plus(config.semesterTotalWeeks * 7 - 1, DateTimeUnit.DAY)

        val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        val searchStart = if (now.date < alignedStart) alignedStart else now.date
        if (searchStart > semesterEnd) return emptyList()

        return collectNextCourses(
            tableId = tableId,
            reference = now,
            date = searchStart,
            endDate = semesterEnd,
            count = count,
            result = mutableListOf(),
        )
    }

    /**
     * 从 [date] 开始逐日收集 [reference] 之后最近的若干节课程。
     *
     * @param tableId 课表 ID
     * @param reference 参考时间，只返回开始时间晚于该时间的课程
     * @param date 起始查找日期
     * @param endDate 查找结束日期（包含）
     * @param count 还需收集的课程节数（按开始时间分组计数）
     * @param result 已收集的课程
     * @return 收集到的课程列表
     */
    private suspend fun collectNextCourses(
        tableId: String,
        reference: LocalDateTime,
        date: LocalDate,
        endDate: LocalDate,
        count: Int,
        result: MutableList<NotificationCourseModel>,
    ): List<NotificationCourseModel> {
        if (date > endDate || count <= 0) return result

        var remaining = count
        val coursesAtDate = getCourses(listOf(tableId), listOf(date), skipHolidays = true)
            .first()
            .filter { it.start > reference }
            .groupBy { it.start }
            .entries
            .sortedBy { it.key }
        for ((_, coursesAtStart) in coursesAtDate) {
            if (remaining <= 0) break
            result.addAll(coursesAtStart)
            remaining--
        }
        if (remaining <= 0) return result
        return collectNextCourses(
            tableId = tableId,
            reference = reference,
            date = date.plus(1, DateTimeUnit.DAY),
            endDate = endDate,
            count = remaining,
            result = result,
        )
    }

    /**
     * 监听指定课表在指定日期的课程，并将课程解析为包含起止时间的数据。
     *
     * @param tableId 课表 ID
     * @param date 日期
     * @param holidayDatesFlow 节假日日期集合
     * @return 该日期课程的数据流
     */
    private fun observeCoursesOnDate(
        tableId: String,
        date: LocalDate,
        holidayDatesFlow: Flow<Set<LocalDate>>,
    ): Flow<List<NotificationCourseModel>> {
        val configFlow = appSettingsRepository.getCourseTableConfigFlow(tableId)
        val coursesFlow = courseTableRepository.getCoursesWithWeeksByTableId(tableId)
        val slotsFlow = timeScheduleRepository.observeEffectiveTimeSlots(tableId, date)

        return combine(configFlow, coursesFlow, slotsFlow, holidayDatesFlow) { config, courses, slots, holidayDates ->
            if (config == null) return@combine emptyList()
            val weekNumber = appSettingsRepository.getWeekIndexAtDate(
                targetDate = date,
                startDateStr = config.semesterStartDate,
                firstDayOfWeekInt = config.firstDayOfWeek,
            ) ?: return@combine emptyList()
            if (weekNumber !in 1..config.semesterTotalWeeks || date in holidayDates) {
                return@combine emptyList()
            }

            val slotMap = slots.associateBy { it.number }
            val dayOfWeek = date.dayOfWeek.isoDayNumber

            courses.mapNotNull { courseWithWeeks ->
                val course = courseWithWeeks.course
                if (course.day != dayOfWeek) return@mapNotNull null
                if (courseWithWeeks.weeks.none { it.weekNumber == weekNumber }) return@mapNotNull null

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
                    start = LocalDateTime(date, startTime),
                    end = LocalDateTime(date, endTime),
                )
            }
        }
    }
}
