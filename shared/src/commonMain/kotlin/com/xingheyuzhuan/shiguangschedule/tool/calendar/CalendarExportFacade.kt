package com.xingheyuzhuan.shiguangschedule.tool.calendar

import com.xingheyuzhuan.shiguangschedule.data.api.caldav.CalDavConfig
import com.xingheyuzhuan.shiguangschedule.data.repository.ApiConfigRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.AppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.CourseTableRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.jetbrains.compose.resources.getString
import org.koin.core.annotation.Single
import org.koin.mp.KoinPlatform
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.error_caldav_upload_failed
import shiguangschedule.shared.generated.resources.error_caldav_url_empty
import shiguangschedule.shared.generated.resources.error_caldav_url_empty_config
import shiguangschedule.shared.generated.resources.notification_title_course_alert

@Single
class CalendarExportFacade(
    private val calendarEventBuilder: CalendarEventBuilder,
    private val apiConfigRepository: ApiConfigRepository,
    private val courseTableRepository: CourseTableRepository,
    private val appSettingsRepository: AppSettingsRepository,
) {
    suspend fun exportIcs(tableId: String, alarmMinutes: Int?): String? {
        val events = calendarEventBuilder.buildForTable(tableId, alarmMinutes)
        return events.takeIf { it.isNotEmpty() }
            ?.let { CalendarIcsWriter.writeSingleFile(it, getString(Res.string.notification_title_course_alert)) }
    }

    suspend fun uploadToCalDav(tableIds: List<String>): Result<Unit> = runCatching {
        val config = apiConfigRepository.getCalDavConfig().first()
        if (config.url.isBlank()) throw IllegalStateException(getString(Res.string.error_caldav_url_empty_config))
        val writer = CalDavCalendarWriter(config)

        val oldCollections = writer.listOwnedCollections(forceRefresh = true)

        val tables = courseTableRepository.getAllCourseTables().first()
        val newCollections = mutableListOf<String>()
        val uploadConcurrency = 4
        val uploadSemaphore = Semaphore(uploadConcurrency)

        tableIds.forEach { tableId ->
            val events = calendarEventBuilder.buildForTableWithBuiltInAlarm(tableId)
            if (events.isEmpty()) return@forEach
            val files = CalendarIcsWriter.writeRecurring(events, getString(Res.string.notification_title_course_alert))
            val displayName = tables.firstOrNull { it.id == tableId }?.name ?: tableId

            val collectionUrl = writer.createCollection(displayName).getOrThrow()
            coroutineScope {
                files.map { (fileName, ics) ->
                    async(Dispatchers.Default) {
                        uploadSemaphore.withPermit {
                            val url = collectionUrl.trimEnd('/') + "/" + fileName
                            val (ok, reason) = writer.putEventWithReason(url, ics)
                            if (!ok) error(getString(Res.string.error_caldav_upload_failed, displayName, reason ?: ""))
                        }
                    }
                }.awaitAll()
            }
            newCollections += collectionUrl
        }

        val newSet = newCollections.map { it.trimEnd('/') }.toSet()
        val toRemove = oldCollections.filter { it.trimEnd('/') !in newSet }
        toRemove.forEach { old ->
            writer.deleteCollection(old)
        }
    }

    /** 用传入配置创建并删除一个验证合集，验证 CalDAV 服务可创建日历合集。 */
    suspend fun testCalDavConnection(config: CalDavConfig): Result<Unit> = runCatching {
        if (config.url.isBlank()) throw IllegalStateException(getString(Res.string.error_caldav_url_empty))
        val writer = CalDavCalendarWriter(config)
        val url = writer.createCollection("shiguangschedule_connection_test").getOrThrow()
        if (!writer.deleteCollection(url)) error("清理测试合集失败")
    }

    /** 导出指定课表为 ICS 文本。 */
    suspend fun exportIcsString(tableId: String, alarmMinutes: Int?): String? = exportIcs(tableId, alarmMinutes)

    /** 将当前生效课表写入系统日历账号。 */
    suspend fun syncCurrentToSystemCalendar(): Boolean {
        val currentTableId = appSettingsRepository.getAppSettingsOnce().currentCourseTableId
        return currentTableId.isEmpty() || writeToCalendar(listOf(currentTableId)).isSuccess
    }

    /** 将当前生效课表上传到 CalDAV。 */
    suspend fun uploadCurrentToCalDav(): Result<Unit> {
        val currentTableId = appSettingsRepository.getAppSettingsOnce().currentCourseTableId
        if (currentTableId.isEmpty()) return Result.failure(IllegalStateException("no current course table"))
        return uploadToCalDav(listOf(currentTableId))
    }

    companion object {
        val isCalendarWriteSupported: Boolean
            get() = KoinPlatform.getKoinOrNull()?.getOrNull<CalendarWriteSupport>() != null

        suspend fun writeToCalendar(tableIds: List<String>): Result<Unit> {
            val support = KoinPlatform.getKoinOrNull()?.getOrNull<CalendarWriteSupport>()
                ?: return Result.failure(IllegalStateException("Calendar write not supported"))
            return support.write(tableIds)
        }
    }
}
