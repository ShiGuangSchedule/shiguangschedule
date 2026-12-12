package com.xingheyuzhuan.shiguangschedule.data.sync

import com.xingheyuzhuan.shiguangschedule.data.model.CalendarSyncTarget
import com.xingheyuzhuan.shiguangschedule.data.repository.AppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.CourseTableRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.TimeScheduleRepository
import com.xingheyuzhuan.shiguangschedule.tool.calendar.CalendarExportFacade
import com.xingheyuzhuan.shiguangschedule.ui.components.ToastManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import org.jetbrains.compose.resources.getString
import org.koin.core.annotation.Single
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.error_sync_calendar_failed
import shiguangschedule.shared.generated.resources.toast_caldav_sync_failed
import shiguangschedule.shared.generated.resources.toast_unknown_error
import kotlin.time.Duration.Companion.milliseconds

/** 常驻监听课表数据变化，按启用的目标服务执行日历全量同步。 */
@Single(createdAtStart = true)
class CalendarAutoSynchronizer(
    private val appSettingsRepository: AppSettingsRepository,
    private val courseTableRepository: CourseTableRepository,
    private val timeScheduleRepository: TimeScheduleRepository,
    private val calendarExportFacade: CalendarExportFacade,
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val dataChangedFlow: Flow<Unit> = appSettingsRepository.getAppSettings()
        .flatMapLatest { settings ->
            val tableId = settings.currentCourseTableId
            if (tableId.isNotEmpty()) {
                combine(
                    courseTableRepository.getCoursesWithWeeksByTableId(tableId),
                    appSettingsRepository.getCourseTableConfigFlow(tableId),
                    timeScheduleRepository.getTimeScheduleFlowByTableId(tableId)
                ) { _, _, _ -> Unit }
            } else {
                flowOf(Unit)
            }
        }

    init {
        start()
    }

    @OptIn(FlowPreview::class)
    private fun start() {
        combine(
            appSettingsRepository.getAppSettings().map { it.autoSyncCalendarTargets }.distinctUntilChanged(),
            dataChangedFlow
        ) { targets, _ -> targets }
            .debounce(1000.milliseconds)
            .onEach { targets -> performSync(targets) }
            .launchIn(scope)
    }

    private suspend fun performSync(targets: Set<CalendarSyncTarget>) {
        if (targets.isEmpty()) return
        if (targets.contains(CalendarSyncTarget.LOCAL_CALENDAR) && CalendarExportFacade.isCalendarWriteSupported) {
            val success = runCatching { calendarExportFacade.syncCurrentToSystemCalendar() }.getOrDefault(false)
            if (!success) ToastManager.show(getString(Res.string.error_sync_calendar_failed))
        }
        if (targets.contains(CalendarSyncTarget.CALDAV)) {
            val result = runCatching { calendarExportFacade.uploadCurrentToCalDav() }.getOrNull()
            if (result?.isFailure == true) {
                val reason = result.exceptionOrNull()?.message ?: getString(Res.string.toast_unknown_error)
                ToastManager.show(getString(Res.string.toast_caldav_sync_failed, reason))
            }
        }
    }
}
