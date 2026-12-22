package com.xingheyuzhuan.shiguangschedule.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import com.xingheyuzhuan.shiguangschedule.MainActivity
import com.xingheyuzhuan.shiguangschedule.R
import com.xingheyuzhuan.shiguangschedule.data.model.AutoControlMode
import com.xingheyuzhuan.shiguangschedule.data.repository.AndroidAppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.sync.NotificationAndModeScheduler
import com.xingheyuzhuan.shiguangschedule.widget.updateAllWidgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * 课程闹钟与模式切换广播接收器。
 */
class CourseAlarmReceiver : BroadcastReceiver(), KoinComponent {

    private val androidAppSettingsRepository: AndroidAppSettingsRepository by inject()
    private val notificationAndModeScheduler: NotificationAndModeScheduler by inject()

    companion object {
        const val NOTIFICATION_CHANNEL_ID = "course_notification_channel"
        const val EXTRA_COURSE_NAME = "course_name"
        const val EXTRA_COURSE_POSITION = "course_position"
        const val EXTRA_COURSE_TEACHER = "extra_course_teacher"

        const val EXTRA_ALARM_SLOT_ID = "EXTRA_ALARM_SLOT_ID"
        const val EXTRA_ALARM_TRIGGER_TIME = "EXTRA_ALARM_TRIGGER_TIME"

        const val ACTION_DISMISS_NOTIFICATION = "com.xingheyuzhuan.shiguangschedule.ACTION_DISMISS_NOTIFICATION"
        const val ACTION_COURSE_REMIND = "com.xingheyuzhuan.shiguangschedule.ACTION_COURSE_REMIND"
        const val ACTION_DND_START = "com.xingheyuzhuan.shiguangschedule.ACTION_DND_START"
        const val ACTION_DND_END = "com.xingheyuzhuan.shiguangschedule.ACTION_DND_END"

        private const val TAG = "CourseAlarmReceiver"

        suspend fun toggleMode(context: Context, enableMode: Boolean, modeType: AutoControlMode) {
            if (enableMode) {
                AutoModeController.enterMode(
                    context = context,
                    modeType = modeType,
                    preferForegroundService = true
                )
            } else {
                AutoModeController.exitOnClassEnd(
                    context = context,
                    configuredMode = modeType,
                    preferForegroundService = true
                )
            }
        }
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        context?.let { ctx ->
            if (intent?.action == ACTION_DISMISS_NOTIFICATION) {
                val notifyId = intent.getIntExtra("target_notification_id", -1)
                if (notifyId != -1) {
                    val nm = ctx.getSystemService<NotificationManager>()
                    nm?.cancel(notifyId)
                }
                return
            }

            val safeIntent = intent ?: return
            val action = safeIntent.action
            if (action != ACTION_COURSE_REMIND && action != ACTION_DND_START && action != ACTION_DND_END) {
                Log.d(TAG, "已拦截非法或旧版闹钟：$action")
                return
            }

            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val androidSettings = androidAppSettingsRepository.getSettings().first()
                    val modeToUse = androidSettings.autoControlMode

                    val isCompatMode =
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA ||
                                androidSettings.compatWearableSync

                    if (action == ACTION_DND_START || action == ACTION_DND_END) {
                        if (action == ACTION_DND_START) {
                            toggleMode(ctx, true, modeToUse)
                        } else {
                            toggleMode(ctx, false, modeToUse)
                            val triggerTime = safeIntent.getLongExtra(EXTRA_ALARM_TRIGGER_TIME, 0L)
                            val minRefMillis = if (triggerTime > 0L) triggerTime + 1_000L else 0L
                            DndSchedulerWorker.enqueueWork(
                                context = ctx,
                                expedited = true,
                                minReferenceTimeMillis = minRefMillis
                            )
                        }
                    } else {
                        val slotId = safeIntent.getIntExtra(EXTRA_ALARM_SLOT_ID, -1)
                        val courseName = safeIntent.getStringExtra(EXTRA_COURSE_NAME).takeUnless { it.isNullOrEmpty() }
                            ?: ctx.getString(R.string.notification_unknown_course)

                        val position = safeIntent.getStringExtra(EXTRA_COURSE_POSITION).takeUnless { it.isNullOrEmpty() }
                            ?: ctx.getString(R.string.notification_unknown_position)
                        val teacher = safeIntent.getStringExtra(EXTRA_COURSE_TEACHER) ?: ""
                        showNotification(ctx, slotId, courseName, position, teacher, isCompatMode)
                        updateAllWidgets(ctx)

                        val triggerTime = safeIntent.getLongExtra(EXTRA_ALARM_TRIGGER_TIME, 0L)
                        val minRefMillis = if (triggerTime > 0L) triggerTime + 1_000L else 0L
                        notificationAndModeScheduler.reschedule(
                            minReferenceTimeMillis = minRefMillis,
                            initialDelaySeconds = 5L
                        )
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "onReceive 异常", e)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    private fun showNotification(
        context: Context,
        notificationId: Int,
        name: String,
        position: String,
        teacher: String,
        isCompatMode: Boolean
    ) {
        val nm = context.getSystemService<NotificationManager>() ?: return

        val alertTitle = context.getString(R.string.notification_title_course_alert)
        val closeActionText = context.getString(R.string.action_close)
        val liveStatusText = context.getString(R.string.notification_live_status_preparing)

        val formattedPosition = context.getString(R.string.course_position_prefix, position)
        val formattedTeacher = if (teacher.isNotBlank()) {
            context.getString(R.string.course_teacher_prefix, teacher)
        } else null

        val bigTextContent = if (formattedTeacher != null) {
            "$formattedPosition\n$formattedTeacher"
        } else {
            formattedPosition
        }

        if (nm.getNotificationChannel(NOTIFICATION_CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                context.getString(R.string.item_course_reminder),
                NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(channel)
        }

        val dismissIntent = Intent(context, CourseAlarmReceiver::class.java).apply {
            action = ACTION_DISMISS_NOTIFICATION
            putExtra("target_notification_id", notificationId)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                identifier = notificationId.toString()
            }
        }
        val dismissPI = PendingIntent.getBroadcast(
            context, notificationId, dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val bigTextStyle = NotificationCompat.BigTextStyle()
            .setBigContentTitle(name)
            .bigText(bigTextContent)

        val builder = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.shiguang_logo_24px)
            .setLargeIcon(BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher))
            .setContentTitle(name)
            .setContentText(formattedPosition)
            .setSubText(alertTitle)
            .setStyle(bigTextStyle)

            // 非兼容模式应用
            .setOngoing(!isCompatMode)
            .setAutoCancel(isCompatMode)

            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setShowWhen(true)
            .addAction(0, closeActionText, dismissPI)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, 0, Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

        // Android 16 实时更新特性
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            builder.setRequestPromotedOngoing(true)
            builder.setShortCriticalText(liveStatusText)
        }

        nm.notify(notificationId, builder.build())
    }
}
