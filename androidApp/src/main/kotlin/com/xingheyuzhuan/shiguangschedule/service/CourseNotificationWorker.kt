package com.xingheyuzhuan.shiguangschedule.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.xingheyuzhuan.shiguangschedule.MainActivity
import com.xingheyuzhuan.shiguangschedule.data.repository.AppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.ScheduleQueryRepository
import kotlinx.coroutines.flow.first
import org.koin.android.annotation.KoinWorker
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 课程提醒同步服务
 */
@KoinWorker
class CourseNotificationWorker(
    appContext: Context,
    workerParams: WorkerParameters,
    private val appSettingsRepository: AppSettingsRepository,
    private val scheduleQueryRepository: ScheduleQueryRepository
) : CoroutineWorker(appContext, workerParams) {

    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    companion object {
        private const val TAG = "CourseNotificationWorker"

        private const val ALARM_SLOT_START_ID = 50010
        private const val ALARM_SLOT_COUNT = 101
        private const val REMINDER_SESSION_COUNT = 10

        const val KEY_MIN_REFERENCE_TIME_MILLIS = "min_reference_time_millis"
    }

    override suspend fun doWork(): Result {
        return try {
            val appSettings = appSettingsRepository.getAppSettings().first()

            cancelAllAlarms()

            if (!appSettings.reminderEnabled) return Result.success()

            val remindBeforeMinutes = appSettings.remindBeforeMinutes
            val now = LocalDateTime.now()
            val minReferenceMillis = inputData.getLong(KEY_MIN_REFERENCE_TIME_MILLIS, 0L)
            val referenceTime = if (minReferenceMillis > 0L) {
                val minReference = Instant.ofEpochMilli(minReferenceMillis)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDateTime()
                if (minReference.isAfter(now)) minReference else now
            } else {
                now
            }

            val zoneId = ZoneId.systemDefault()
            val upcomingCourses = scheduleQueryRepository.getNextNotificationCourses(REMINDER_SESSION_COUNT)

            upcomingCourses.take(ALARM_SLOT_COUNT).forEachIndexed { index, course ->
                val startDT = runCatching {
                    LocalDateTime.parse(course.start.toString())
                }.onFailure { e ->
                    Log.w(TAG, "忽略时间格式异常的提醒课程 ${course.name}: ${course.start}", e)
                }.getOrNull() ?: return@forEachIndexed

                val remindTime = startDT.minusMinutes(remindBeforeMinutes.toLong())
                if (remindTime.isAfter(referenceTime)) {
                    setAlarmInternal(
                        requestCode = ALARM_SLOT_START_ID + index,
                        triggerTime = remindTime.atZone(zoneId).toInstant().toEpochMilli(),
                        name = course.name,
                        position = course.position,
                        teacher = course.teacher
                    )
                }
            }

            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "同步课程提醒失败", e)
            Result.failure()
        }
    }

    private fun setAlarmInternal(
        requestCode: Int,
        triggerTime: Long,
        name: String,
        position: String,
        teacher: String
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            Log.w(TAG, "缺少精确闹钟权限，无法设置提醒")
            return
        }

        val intent = Intent(applicationContext, CourseAlarmReceiver::class.java).apply {
            this.action = CourseAlarmReceiver.ACTION_COURSE_REMIND
            putExtra(CourseAlarmReceiver.EXTRA_ALARM_SLOT_ID, requestCode)
            putExtra(CourseAlarmReceiver.EXTRA_COURSE_NAME, name)
            putExtra(CourseAlarmReceiver.EXTRA_COURSE_POSITION, position)
            putExtra(CourseAlarmReceiver.EXTRA_COURSE_TEACHER, teacher)
            putExtra(CourseAlarmReceiver.EXTRA_ALARM_TRIGGER_TIME, triggerTime)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            applicationContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val showIntent = PendingIntent.getActivity(
            applicationContext,
            0,
            Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarmClockInfo = AlarmManager.AlarmClockInfo(triggerTime, showIntent)
        alarmManager.setAlarmClock(alarmClockInfo, pendingIntent)
    }

    /**
     * 清理 50010 - 50110 范围内的所有槽位，确保无残留
     */
    private fun cancelAllAlarms() {
        for (i in 0 until ALARM_SLOT_COUNT) {
            val requestCode = ALARM_SLOT_START_ID + i
            val intent = Intent(applicationContext, CourseAlarmReceiver::class.java).apply {
                this.action = CourseAlarmReceiver.ACTION_COURSE_REMIND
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
            }
        }
        Log.d(TAG, "已清理课程提醒所有历史槽位 (50010-50110)")
    }
}
