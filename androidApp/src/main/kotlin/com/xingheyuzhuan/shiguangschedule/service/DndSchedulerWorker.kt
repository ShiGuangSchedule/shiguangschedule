package com.xingheyuzhuan.shiguangschedule.service

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.getSystemService
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.xingheyuzhuan.shiguangschedule.MainActivity
import com.xingheyuzhuan.shiguangschedule.data.model.AutoControlMode
import com.xingheyuzhuan.shiguangschedule.data.model.AutoModeOffset
import com.xingheyuzhuan.shiguangschedule.data.repository.AndroidAppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.WidgetRepository
import kotlinx.coroutines.flow.first
import org.koin.android.annotation.KoinWorker
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * WorkManager 用于调度上课时行为模式（勿扰/静音）开启/关闭闹钟的 Worker。
 */
@KoinWorker
class DndSchedulerWorker(
    appContext: Context,
    workerParams: WorkerParameters,
    private val androidAppSettingsRepository: AndroidAppSettingsRepository,
    private val widgetRepository: WidgetRepository
) : CoroutineWorker(appContext, workerParams) {

    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val notificationManager = appContext.getSystemService<NotificationManager>()
        ?: throw IllegalStateException("NotificationManager not available")

    companion object {
        const val DND_SCHEDULER_WORK_TAG = "dnd_scheduler_worker_tag"
        private const val TAG = "DndSchedulerWorker"
        private const val DND_SCHEDULER_CHECK_DAYS = 7L
        private val DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)

        // 50000 作为基准 ID
        private const val DND_ALARM_ID_BASE = 50000

        fun enqueueWork(context: Context) {
            val workRequest = OneTimeWorkRequestBuilder<DndSchedulerWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.NOT_REQUIRED).build())
                .addTag(DND_SCHEDULER_WORK_TAG)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                DND_SCHEDULER_WORK_TAG,
                ExistingWorkPolicy.REPLACE,
                workRequest
            )
            Log.d(TAG, "上课时自动模式调度器已重新排队。")
        }
    }

    override suspend fun doWork(): Result {
        val androidSettings = androidAppSettingsRepository.getSettings().first()

        if (androidSettings.autoControlMode == AutoControlMode.OFF) {
            Log.d(TAG, "上课时自动模式已关闭，取消所有模式闹钟。")
            cancelDndAlarms()
            return Result.success()
        }

        if (!notificationManager.isNotificationPolicyAccessGranted) {
            Log.w(TAG, "勿扰模式权限未授予")
        }

        val offset = androidSettings.autoModeOffset

        val shouldBeModeOn = isCurrentlyInDndTime(DND_SCHEDULER_CHECK_DAYS, offset)
        Log.d(TAG, "当前模式状态校准：$shouldBeModeOn")

        // 调度前先清理旧闹钟
        cancelDndAlarms()

        val (nextStartAlarm, nextEndAlarm) = findNextDndAlarmTimes(DND_SCHEDULER_CHECK_DAYS, offset)

        if (nextStartAlarm == null && nextEndAlarm == null) {
            return Result.success()
        }

        nextStartAlarm?.let { scheduleDndAlarm(it, isStartAction = true) }
        nextEndAlarm?.let { scheduleDndAlarm(it, isStartAction = false) }

        return Result.success()
    }

    /** 合并重叠/相邻课程为连续区间，再应用自动模式偏移，得到实际的闹钟区间 */
    private suspend fun buildOffsetBlocks(
        checkDays: Long,
        offset: AutoModeOffset
    ): List<Pair<LocalDateTime, LocalDateTime>> {
        val now = LocalDateTime.now(ZoneId.systemDefault())
        val startDate = now.toLocalDate().format(DATE_FORMATTER)
        val endDate = now.toLocalDate().plusDays(checkDays - 1).format(DATE_FORMATTER)

        val sorted = widgetRepository.getWidgetCoursesByDateRange(startDate, endDate).first()
            .filter { !it.isSkipped }
            .map { course ->
                val date = LocalDate.parse(course.date, DATE_FORMATTER)
                date.atTime(LocalTime.parse(course.startTime)) to date.atTime(LocalTime.parse(course.endTime))
            }
            .sortedBy { it.first }

        val merged = mutableListOf<Pair<LocalDateTime, LocalDateTime>>()
        for ((start, end) in sorted) {
            if (merged.isEmpty() || start.isAfter(merged.last().second)) {
                merged.add(start to end)
            } else if (end.isAfter(merged.last().second)) {
                merged[merged.lastIndex] = merged.last().first to end
            }
        }

        // 对合并后的块施加偏移
        val offsetBlocks = merged.map { (start, end) ->
            val alarmStart = start.minusMinutes(offset.start.toLong())
            val alarmEndRaw = end.plusMinutes(offset.end.toLong())
            val alarmEnd = if (alarmEndRaw.isBefore(alarmStart)) alarmStart else alarmEndRaw
            alarmStart to alarmEnd
        }.sortedBy { it.first }

        // 偏移可能让原本分离的块重叠，需再合并一次
        val result = mutableListOf<Pair<LocalDateTime, LocalDateTime>>()
        for ((start, end) in offsetBlocks) {
            if (result.isEmpty() || start.isAfter(result.last().second)) {
                result.add(start to end)
            } else if (end.isAfter(result.last().second)) {
                result[result.lastIndex] = result.last().first to end
            }
        }
        return result
    }

    private suspend fun findNextDndAlarmTimes(
        checkDays: Long,
        offset: AutoModeOffset
    ): Pair<LocalDateTime?, LocalDateTime?> {
        val now = LocalDateTime.now(ZoneId.systemDefault())
        val blocks = buildOffsetBlocks(checkDays, offset)

        var nextStartAlarm: LocalDateTime? = null
        var nextEndAlarm: LocalDateTime? = null
        for ((start, end) in blocks) {
            if (end.isAfter(now)) {
                if (start.isAfter(now) && (nextStartAlarm == null || start.isBefore(nextStartAlarm))) nextStartAlarm = start
                if (nextEndAlarm == null || end.isBefore(nextEndAlarm)) nextEndAlarm = end
            }
        }
        return Pair(nextStartAlarm, nextEndAlarm)
    }

    private suspend fun isCurrentlyInDndTime(checkDays: Long, offset: AutoModeOffset): Boolean {
        val now = LocalDateTime.now(ZoneId.systemDefault())
        return buildOffsetBlocks(checkDays, offset).any { (start, end) ->
            !now.isBefore(start) && now.isBefore(end)
        }
    }

    /**
     * 设置一个精确的模式闹钟。
     */
    private fun scheduleDndAlarm(dateTime: LocalDateTime, isStartAction: Boolean) {
        val triggerTimeMillis = dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        // 50001 为开启，50002 为关闭
        val requestCode = DND_ALARM_ID_BASE + if (isStartAction) 1 else 2

        val intent = Intent(applicationContext, CourseAlarmReceiver::class.java).apply {
            this.action = if (isStartAction) CourseAlarmReceiver.ACTION_DND_START else CourseAlarmReceiver.ACTION_DND_END
        }

        val pendingIntent = PendingIntent.getBroadcast(
            applicationContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!alarmManager.canScheduleExactAlarms()) {
                Log.w(TAG, "无法设置精确闹钟：缺少权限")
                return
            }
        }

        val showIntent = PendingIntent.getActivity(
            applicationContext,
            0,
            Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarmClockInfo = AlarmManager.AlarmClockInfo(triggerTimeMillis, showIntent)
        alarmManager.setAlarmClock(alarmClockInfo, pendingIntent)
        Log.i(TAG, "已调度模式闹钟 [${if(isStartAction) "开启" else "关闭"}]: $dateTime (ID: $requestCode)")
    }

    /**
     * 取消所有由模式 Scheduler 设置的闹钟。
     */
    private fun cancelDndAlarms() {
        // 循环注销 50001 (开启) 和 50002 (关闭)
        listOf(1, 2).forEach { offset ->
            val requestCode = DND_ALARM_ID_BASE + offset
            val intent = Intent(applicationContext, CourseAlarmReceiver::class.java).apply {
                this.action = if (offset == 1) CourseAlarmReceiver.ACTION_DND_START else CourseAlarmReceiver.ACTION_DND_END
            }
            val pendingIntent = PendingIntent.getBroadcast(
                applicationContext,
                requestCode,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            pendingIntent?.let {
                alarmManager.cancel(it)
                it.cancel()
                val label = if (offset == 1) "开启" else "关闭"
                Log.d(TAG, "已从系统注销模式[$label]闹钟，ID: $requestCode")
            }
        }
    }
}