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
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.xingheyuzhuan.shiguangschedule.MainActivity
import com.xingheyuzhuan.shiguangschedule.data.model.AutoControlMode
import com.xingheyuzhuan.shiguangschedule.data.model.AutoModeOffset
import com.xingheyuzhuan.shiguangschedule.data.repository.AndroidAppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.WidgetRepository
import kotlinx.coroutines.flow.first
import org.koin.android.annotation.KoinWorker
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 纯函数日程区间计算器，负责合并重叠/相邻课程、施加时间偏移并推算当前状态与下一次闹钟时间。
 */
internal object DndScheduleCalculator {

    /** 合并重叠/相邻课程区间，施加提前/延后偏移后再二次合并。 */
    fun buildOffsetBlocks(
        rawIntervals: List<Pair<LocalDateTime, LocalDateTime>>,
        offset: AutoModeOffset
    ): List<Pair<LocalDateTime, LocalDateTime>> {
        val sorted = rawIntervals
            .filter { (start, end) -> end.isAfter(start) }
            .sortedBy { it.first }

        val merged = mergeIntervals(sorted)

        val offsetBlocks = merged.map { (start, end) ->
            val alarmStart = start.minusMinutes(offset.start.toLong())
            val alarmEndRaw = end.plusMinutes(offset.end.toLong())
            val alarmEnd = if (alarmEndRaw.isBefore(alarmStart)) alarmStart else alarmEndRaw
            alarmStart to alarmEnd
        }.filter { (start, end) -> end.isAfter(start) }
            .sortedBy { it.first }

        return mergeIntervals(offsetBlocks)
    }

    private fun mergeIntervals(
        sorted: List<Pair<LocalDateTime, LocalDateTime>>
    ): List<Pair<LocalDateTime, LocalDateTime>> {
        val result = mutableListOf<Pair<LocalDateTime, LocalDateTime>>()
        for ((start, end) in sorted) {
            if (result.isEmpty() || start.isAfter(result.last().second)) {
                result.add(start to end)
            } else if (end.isAfter(result.last().second)) {
                result[result.lastIndex] = result.last().first to end
            }
        }
        return result
    }

    fun isInActiveBlock(
        blocks: List<Pair<LocalDateTime, LocalDateTime>>,
        referenceTime: LocalDateTime,
        earlyStartGraceSeconds: Long = 0L
    ): Boolean {
        return blocks.any { (start, end) ->
            val effectiveStart = if (earlyStartGraceSeconds > 0L) {
                start.minusSeconds(earlyStartGraceSeconds)
            } else {
                start
            }
            !referenceTime.isBefore(effectiveStart) && referenceTime.isBefore(end)
        }
    }

    fun findNextAlarmTimes(
        blocks: List<Pair<LocalDateTime, LocalDateTime>>,
        referenceTime: LocalDateTime
    ): Pair<LocalDateTime?, LocalDateTime?> {
        var nextStartAlarm: LocalDateTime? = null
        var nextEndAlarm: LocalDateTime? = null
        for ((start, end) in blocks) {
            if (end.isAfter(referenceTime)) {
                if (start.isAfter(referenceTime) && (nextStartAlarm == null || start.isBefore(nextStartAlarm))) {
                    nextStartAlarm = start
                }
                if (nextEndAlarm == null || end.isBefore(nextEndAlarm)) {
                    nextEndAlarm = end
                }
            }
        }
        return Pair(nextStartAlarm, nextEndAlarm)
    }
}

/**
 * WorkManager 用于调度上课时行为模式（勿扰/静音）开启/关闭闹钟与状态校准的 Worker。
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
        private const val KEY_MIN_REFERENCE_TIME_MILLIS = "min_reference_time_millis"
        private val DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)

        // 50000 作为基准 ID
        private const val DND_ALARM_ID_BASE = 50000

        fun enqueueWork(
            context: Context,
            expedited: Boolean = false,
            minReferenceTimeMillis: Long = 0L
        ) {
            val builder = OneTimeWorkRequestBuilder<DndSchedulerWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
                        .build()
                )
                .addTag(DND_SCHEDULER_WORK_TAG)

            if (minReferenceTimeMillis > 0L) {
                builder.setInputData(
                    Data.Builder()
                        .putLong(KEY_MIN_REFERENCE_TIME_MILLIS, minReferenceTimeMillis)
                        .build()
                )
            }
            if (expedited && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            }

            WorkManager.getInstance(context).enqueueUniqueWork(
                DND_SCHEDULER_WORK_TAG,
                ExistingWorkPolicy.REPLACE,
                builder.build()
            )
            Log.d(TAG, "上课时自动模式调度器已重新排队 (expedited=$expedited)。")
        }
    }

    override suspend fun doWork(): Result {
        val androidSettings = androidAppSettingsRepository.getSettings().first()
        val configuredMode = androidSettings.autoControlMode

        if (configuredMode == AutoControlMode.OFF) {
            Log.d(TAG, "上课时自动模式已关闭，取消所有模式闹钟并清理残留状态。")
            cancelDndAlarms()
            AutoModeController.cleanupOnDisable(applicationContext)
            return Result.success()
        }

        if (!notificationManager.isNotificationPolicyAccessGranted) {
            Log.w(TAG, "勿扰模式权限未授予")
        }

        val zoneId = ZoneId.systemDefault()
        val now = LocalDateTime.now(zoneId)
        val minRefMillis = inputData.getLong(KEY_MIN_REFERENCE_TIME_MILLIS, 0L)
        val referenceTime = if (minRefMillis > 0L) {
            val minRefDateTime = Instant.ofEpochMilli(minRefMillis).atZone(zoneId).toLocalDateTime()
            if (minRefDateTime.isAfter(now)) minRefDateTime else now
        } else {
            now
        }

        val offset = androidSettings.autoModeOffset
        val blocks = loadOffsetBlocks(referenceTime, DND_SCHEDULER_CHECK_DAYS, offset)
        // 若本应用当前已处于对应激活态，给予 5 秒提前容差，避免 AlarmManager 略早触发时与后台校准竞态
        val graceSeconds = if (AutoModeController.getActiveMode(applicationContext) == configuredMode.value) 5L else 0L
        val shouldBeModeOn = DndScheduleCalculator.isInActiveBlock(blocks, referenceTime, graceSeconds)
        Log.d(TAG, "当前模式状态校准：configured=$configuredMode, shouldBeModeOn=$shouldBeModeOn")

        // 执行实际状态校准，确保非上课时间/开机恢复/课表变更时及时退出勿扰与静音并清理旧版隐式规则
        AutoModeController.reconcileState(
            context = applicationContext,
            configuredMode = configuredMode,
            shouldBeModeOn = shouldBeModeOn
        )

        // 调度前先清理旧闹钟
        cancelDndAlarms()

        val (nextStartAlarm, nextEndAlarm) = DndScheduleCalculator.findNextAlarmTimes(blocks, referenceTime)

        if (nextStartAlarm == null && nextEndAlarm == null) {
            return Result.success()
        }

        nextStartAlarm?.let { scheduleDndAlarm(it, isStartAction = true) }
        nextEndAlarm?.let { scheduleDndAlarm(it, isStartAction = false) }

        return Result.success()
    }

    /** 加载覆盖昨天（处理跨午夜延后偏移）至未来数天的课程并计算偏移块。 */
    private suspend fun loadOffsetBlocks(
        referenceTime: LocalDateTime,
        checkDays: Long,
        offset: AutoModeOffset
    ): List<Pair<LocalDateTime, LocalDateTime>> {
        val startDate = referenceTime.toLocalDate().minusDays(1).format(DATE_FORMATTER)
        val endDate = referenceTime.toLocalDate().plusDays(checkDays - 1).format(DATE_FORMATTER)

        val rawIntervals = widgetRepository.getWidgetCoursesByDateRange(startDate, endDate).first()
            .filter { !it.isSkipped }
            .mapNotNull { course ->
                if (course.startTime.isBlank() || course.endTime.isBlank()) return@mapNotNull null
                runCatching {
                    val date = LocalDate.parse(course.date, DATE_FORMATTER)
                    val start = date.atTime(LocalTime.parse(course.startTime))
                    val end = date.atTime(LocalTime.parse(course.endTime))
                    start to end
                }.onFailure { e ->
                    Log.w(TAG, "忽略时间格式异常的课程 ${course.id}: ${course.startTime}-${course.endTime}", e)
                }.getOrNull()
            }

        return DndScheduleCalculator.buildOffsetBlocks(rawIntervals, offset)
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
            putExtra(CourseAlarmReceiver.EXTRA_ALARM_TRIGGER_TIME, triggerTimeMillis)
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
        Log.i(TAG, "已调度模式闹钟 [${if (isStartAction) "开启" else "关闭"}]: $dateTime (ID: $requestCode)")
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
