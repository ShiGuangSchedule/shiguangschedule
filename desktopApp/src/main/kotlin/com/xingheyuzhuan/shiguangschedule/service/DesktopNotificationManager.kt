package com.xingheyuzhuan.shiguangschedule.service

import com.xingheyuzhuan.shiguangschedule.data.repository.AppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.ScheduleQueryRepository
import dev.nucleusframework.notification.common.NotificationManager
import dev.nucleusframework.notification.common.NotificationResult
import dev.nucleusframework.notification.common.notification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.getString
import org.koin.core.annotation.Single
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.course_position_prefix
import shiguangschedule.shared.generated.resources.course_teacher_prefix
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Logger
import kotlin.time.Duration.Companion.milliseconds

@OptIn(FlowPreview::class)
@Single(createdAtStart = true)
class DesktopNotificationManager(
    private val scheduleQueryRepository: ScheduleQueryRepository,
    private val appSettingsRepository: AppSettingsRepository,
    private val appController: DesktopAppController
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val scheduledJobs = ConcurrentHashMap<String, Job>()
    private val rescheduleTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val scheduleMutex = Mutex()
    private val logger = Logger.getLogger("DesktopNotificationManager")

    companion object {
        private const val REMINDER_SESSION_COUNT = 10
    }

    init {
        NotificationManager.initialize()

        if (!NotificationManager.isAvailable()) {
            logger.warning("通知子系统不可用 (isAvailable=false)")
        }

        merge(
            scheduleQueryRepository.observeScheduleDataChanges(),
            rescheduleTrigger,
        )
            .debounce(100L.milliseconds)
            .onEach { scheduleNotifications() }
            .launchIn(scope)
    }

    private fun scheduleNotifications() {
        scope.launch {
            scheduleMutex.withLock {
                try {
                    val appSettings = appSettingsRepository.getAppSettings().first()
                    if (!appSettings.reminderEnabled) {
                        cancelAllJobs()
                        return@withLock
                    }

                    val remindBeforeMinutes = appSettings.remindBeforeMinutes.toLong()
                    val now = LocalDateTime.now()
                    val courses = scheduleQueryRepository.getNextNotificationCourses(REMINDER_SESSION_COUNT)

                    cancelAllJobs()

                    courses.forEachIndexed { index, course ->
                        val startDateTime = runCatching {
                            LocalDateTime.parse(course.start.toString())
                        }.onFailure { e ->
                            logger.warning("忽略时间格式异常的提醒课程 ${course.name}: ${course.start} (${e.message})")
                        }.getOrNull() ?: return@forEachIndexed

                        val remindDateTime = startDateTime.minusMinutes(remindBeforeMinutes)
                        val delayMillis = ChronoUnit.MILLIS.between(now, remindDateTime)
                        if (delayMillis > 0) {
                            val job = scope.launch {
                                delay(delayMillis.milliseconds)
                                sendCourseNotification(course.name, course.position, course.teacher)
                                rescheduleTrigger.tryEmit(Unit)
                            }
                            scheduledJobs["$index-${course.start}-${course.name}"] = job
                        }
                    }
                } catch (e: Exception) {
                    logger.severe("调度桌面通知时发生异常: ${e.message}")
                    e.printStackTrace()
                }
            }
        }
    }

    private suspend fun sendCourseNotification(name: String, position: String, teacher: String) {
        try {
            if (!NotificationManager.isAvailable()) {
                logger.warning("通知子系统不可用，跳过发送课程通知：$name")
                return
            }

            val positionText = getString(Res.string.course_position_prefix, position)
            val teacherText = if (teacher.isNotBlank()) getString(Res.string.course_teacher_prefix, teacher) else null

            val messageText = if (teacherText != null) "$positionText\n$teacherText" else positionText

            val n = notification(
                title = name,
                message = messageText,
                onActivated = {
                    appController.requestShowWindow()
                },
                onFailed = {
                    logger.severe("课程通知显示失败: $name")
                }
            )

            when (val result = n.send()) {
                is NotificationResult.Success -> Unit
                is NotificationResult.Failure -> {
                    logger.severe("桌面通知发送失败: $name, 原因=${result.reason}")
                }
            }
        } catch (e: Exception) {
            logger.severe("发送课程通知时发生异常: ${e.message}")
            e.printStackTrace()
        }
    }

    private fun cancelAllJobs() {
        scheduledJobs.values.forEach { it.cancel() }
        scheduledJobs.clear()
    }
}
