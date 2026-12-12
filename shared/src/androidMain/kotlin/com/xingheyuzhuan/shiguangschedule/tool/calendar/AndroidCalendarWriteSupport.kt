package com.xingheyuzhuan.shiguangschedule.tool.calendar

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import androidx.core.content.ContextCompat
import com.xingheyuzhuan.shiguangschedule.data.repository.CourseTableRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.jetbrains.compose.resources.getString
import org.koin.core.annotation.Single
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.app_name
import kotlin.uuid.Uuid

/** Android 系统日历写入：以软件名为账号，每次写入先删除本账号下所有日历再按课表重建。 */
@Single
class AndroidCalendarWriteSupport(
    private val context: Context,
    private val courseTableRepository: CourseTableRepository,
    private val calendarEventBuilder: CalendarEventBuilder
) : CalendarWriteSupport {

    override suspend fun write(tableIds: List<String>): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
            if (!granted) throw SecurityException("Calendar permission not granted")

            val accountName = getString(Res.string.app_name)
            val ownerName = context.packageName
            val accountType = CalendarContract.ACCOUNT_TYPE_LOCAL

            val selection = "${Calendars.OWNER_ACCOUNT} = ? AND ${Calendars.ACCOUNT_TYPE} = ?"
            val cursor: Cursor? = context.contentResolver.query(
                Calendars.CONTENT_URI, arrayOf(Calendars._ID), selection, arrayOf(ownerName, accountType), null
            )
            cursor?.use {
                while (it.moveToNext()) {
                    val id = it.getLong(0)
                    context.contentResolver.delete(
                        Calendars.CONTENT_URI,
                        "${Calendars._ID} = ?",
                        arrayOf(id.toString())
                    )
                }
            }

            for (tableId in tableIds) {
                val tableName = courseTableRepository.getAllCourseTables().first().first { it.id == tableId }.name
                val events = calendarEventBuilder.buildForTableWithBuiltInAlarm(tableId)

                val calendarId = getOrCreateCalendarId(
                    accountName = accountName,
                    internalName = Uuid.random().toString(),
                    displayName = tableName,
                    ownerName = ownerName
                )
                val resolver = context.contentResolver

                val ops = ArrayList<ContentProviderOperation>()
                events.forEach { event ->
                    val eventOpIndex = ops.size
                    val zone = TimeZone.of(event.timeZoneId)
                    ops.add(ContentProviderOperation.newInsert(CalendarContract.Events.CONTENT_URI)
                        .withValue(CalendarContract.Events.CALENDAR_ID, calendarId)
                        .withValue(CalendarContract.Events.TITLE, event.title)
                        .withValue(CalendarContract.Events.EVENT_LOCATION, event.location)
                        .withValue(CalendarContract.Events.DESCRIPTION, event.description)
                        .withValue(CalendarContract.Events.DTSTART, event.start.toInstant(zone).toEpochMilliseconds())
                        .withValue(CalendarContract.Events.DTEND, event.end.toInstant(zone).toEpochMilliseconds())
                        .withValue(CalendarContract.Events.EVENT_TIMEZONE, event.timeZoneId)
                        .withValue(CalendarContract.Events.HAS_ALARM, if (event.alarmMinutes != null) 1 else 0)
                        .build())
                    event.alarmMinutes?.let { minutes ->
                        ops.add(ContentProviderOperation.newInsert(CalendarContract.Reminders.CONTENT_URI)
                            .withValueBackReference(CalendarContract.Reminders.EVENT_ID, eventOpIndex)
                            .withValue(CalendarContract.Reminders.MINUTES, minutes)
                            .withValue(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                            .build())
                    }
                }
                if (ops.isNotEmpty()) resolver.applyBatch(CalendarContract.AUTHORITY, ops)
            }
        }
    }

    private fun getOrCreateCalendarId(
        accountName: String,
        internalName: String,
        displayName: String,
        ownerName: String
    ): Long {
        val accountType = CalendarContract.ACCOUNT_TYPE_LOCAL
        val timeZoneId = CalendarEvent.DEFAULT_TIME_ZONE_ID
        val resolver = context.contentResolver
        val selection = "${Calendars.ACCOUNT_NAME} = ? AND ${Calendars.ACCOUNT_TYPE} = ? AND ${Calendars.NAME} = ?"
        val cursor: Cursor? = resolver.query(
            Calendars.CONTENT_URI, arrayOf(Calendars._ID), selection,
            arrayOf(accountName, accountType, internalName), null
        )
        cursor?.use { if (it.moveToFirst()) return it.getLong(0) }

        val values = ContentValues().apply {
            put(Calendars.ACCOUNT_NAME, accountName)
            put(Calendars.ACCOUNT_TYPE, accountType)
            put(Calendars.NAME, internalName)
            put(Calendars.CALENDAR_DISPLAY_NAME, displayName)
            put(Calendars.OWNER_ACCOUNT, ownerName)
            put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER)
            put(Calendars.CALENDAR_TIME_ZONE, timeZoneId)
        }
        val uri: Uri = Calendars.CONTENT_URI.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(Calendars.ACCOUNT_NAME, accountName)
            .appendQueryParameter(Calendars.ACCOUNT_TYPE, accountType)
            .build()
        return ContentUris.parseId(resolver.insert(uri, values)!!)
    }
}