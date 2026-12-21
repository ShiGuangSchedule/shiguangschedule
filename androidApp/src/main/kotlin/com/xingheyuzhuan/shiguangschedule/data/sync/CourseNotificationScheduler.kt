package com.xingheyuzhuan.shiguangschedule.data.sync

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.xingheyuzhuan.shiguangschedule.data.repository.AndroidAppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.ScheduleQueryRepository
import com.xingheyuzhuan.shiguangschedule.service.CourseNotificationWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import org.koin.core.annotation.Single
import kotlin.time.Duration.Companion.milliseconds

/**
 * 课程通知调度器：监听课程与相关设置变化并重新调度课程提醒。
 */
@OptIn(FlowPreview::class)
@Single(createdAtStart = true)
class CourseNotificationScheduler(
    private val appContext: Context,
    private val scheduleQueryRepository: ScheduleQueryRepository,
    private val androidAppSettingsRepository: AndroidAppSettingsRepository,
) {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    init {
        combine(
            scheduleQueryRepository.observeScheduleDataChanges(),
            androidAppSettingsRepository.getSettings()
                .map { it.compatWearableSync }
                .distinctUntilChanged(),
        ) { _, _ -> }
            .debounce(300L.milliseconds)
            .onEach { enqueueCourseNotificationWorker(appContext) }
            .launchIn(scope)
    }

    /**
     * 重新调度课程提醒。
     *
     * @param minReferenceTimeMillis 参考时间下界（毫秒时间戳），0 表示使用当前时间
     */
    fun reschedule(minReferenceTimeMillis: Long = 0L) {
        enqueueCourseNotificationWorker(appContext, minReferenceTimeMillis)
    }
}

/** 重新入队课程提醒 Worker，供调度器、提醒触发后与开机恢复等使用。 */
internal fun enqueueCourseNotificationWorker(
    context: Context,
    minReferenceTimeMillis: Long = 0L,
) {
    val builder = OneTimeWorkRequestBuilder<CourseNotificationWorker>()
    if (minReferenceTimeMillis > 0L) {
        builder.setInputData(
            Data.Builder()
                .putLong(CourseNotificationWorker.KEY_MIN_REFERENCE_TIME_MILLIS, minReferenceTimeMillis)
                .build()
        )
    }
    WorkManager.getInstance(context).enqueueUniqueWork(
        "CourseNotificationWorker_Sync_Update",
        ExistingWorkPolicy.REPLACE,
        builder.build()
    )
}
