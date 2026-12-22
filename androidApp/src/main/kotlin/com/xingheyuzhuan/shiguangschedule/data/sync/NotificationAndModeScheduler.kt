package com.xingheyuzhuan.shiguangschedule.data.sync

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.xingheyuzhuan.shiguangschedule.data.repository.AndroidAppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.ScheduleQueryRepository
import com.xingheyuzhuan.shiguangschedule.service.CourseNotificationWorker
import com.xingheyuzhuan.shiguangschedule.service.DndSchedulerWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import org.koin.core.annotation.Single
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds

/**
 * 课程通知与自动模式调度器：监听课程与相关设置变化，重新调度课程提醒与自动模式。
 */
@OptIn(FlowPreview::class)
@Single(createdAtStart = true)
class NotificationAndModeScheduler(
    private val appContext: Context,
    private val scheduleQueryRepository: ScheduleQueryRepository,
    private val androidAppSettingsRepository: AndroidAppSettingsRepository,
) {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    init {
        combine(
            scheduleQueryRepository.observeScheduleDataChanges(),
            androidAppSettingsRepository.getSettings()
                .map { settings ->
                    Triple(
                        settings.autoControlMode,
                        settings.compatWearableSync,
                        settings.autoModeOffset,
                    )
                }
                .distinctUntilChanged(),
        ) { _, _ -> }
            .drop(1)
            .debounce(300L.milliseconds)
            .onEach {
                enqueueCourseNotificationWorker(appContext)
                DndSchedulerWorker.enqueueWork(appContext)
            }
            .launchIn(scope)
    }

    /**
     * 重新调度课程提醒。
     *
     * @param minReferenceTimeMillis 参考时间下界（毫秒时间戳），0 表示使用当前时间
     */
    fun reschedule(minReferenceTimeMillis: Long = 0L, initialDelaySeconds: Long = 0L) {
        enqueueCourseNotificationWorker(appContext, minReferenceTimeMillis, initialDelaySeconds)
    }
}

/** 重新入队课程提醒 Worker，供调度器、提醒触发后与开机恢复等使用。 */
internal fun enqueueCourseNotificationWorker(
    context: Context,
    minReferenceTimeMillis: Long = 0L,
    initialDelaySeconds: Long = 0L,
) {
    val builder = OneTimeWorkRequestBuilder<CourseNotificationWorker>()
    if (minReferenceTimeMillis > 0L) {
        builder.setInputData(
            Data.Builder()
                .putLong(CourseNotificationWorker.KEY_MIN_REFERENCE_TIME_MILLIS, minReferenceTimeMillis)
                .build()
        )
    }
    if (initialDelaySeconds > 0L) {
        builder.setInitialDelay(initialDelaySeconds, TimeUnit.SECONDS)
    }
    WorkManager.getInstance(context).enqueueUniqueWork(
        "CourseNotificationWorker_Sync_Update",
        ExistingWorkPolicy.REPLACE,
        builder.build()
    )
}

/** 设备重启、应用更新、时间/时区变更或精确闹钟授权后重新调度全部闹钟并校准自动模式状态 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val isExactAlarmPermissionChanged =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        val isSupported = action == Intent.ACTION_BOOT_COMPLETED ||
                action == Intent.ACTION_MY_PACKAGE_REPLACED ||
                action == Intent.ACTION_TIME_CHANGED ||
                action == Intent.ACTION_TIMEZONE_CHANGED ||
                isExactAlarmPermissionChanged
        if (!isSupported) return

        Log.i("BootReceiver", "收到系统事件 $action，正在恢复闹钟调度与自动模式状态校准")
        enqueueCourseNotificationWorker(context)
        DndSchedulerWorker.enqueueWork(context, expedited = true)
    }
}
