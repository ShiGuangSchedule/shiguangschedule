package com.xingheyuzhuan.shiguangschedule.tool.calendar

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlin.uuid.Uuid

/** 将 [CalendarEvent] 列表转换为 RFC 5545 ICS 文本。 */
object CalendarIcsWriter {

    private const val MAX_LINE_BYTES = 75
    private const val TZ_ID = "Asia/Shanghai"

    /**
     * 单文件导出：所有分组写进同一个 VCALENDAR。
     * [alarmDescription] 是 VALARM 的显示文本（RFC 5545 要求 ACTION:DISPLAY 必须有 DESCRIPTION）。
     */
    fun writeSingleFile(events: List<CalendarEvent>, alarmDescription: String): String {
        if (events.isEmpty()) return ""
        val dtStamp = CalendarEvent.nowUtcStamp()
        val groups = groupEvents(events)
        val sb = StringBuilder()
        appendCalendarHeader(sb)
        groups.forEach { sb.append(buildVEvent(it, alarmDescription, dtStamp).second) }
        appendLine(sb, "END:VCALENDAR")
        return sb.toString()
    }

    /**
     * CalDAV 上传：按分组输出独立文件，每文件一个 VEVENT / UID。
     *
     * @return 每项为 (ics 文件名, ICS 文本)
     */
    fun writeRecurring(events: List<CalendarEvent>, alarmDescription: String): List<Pair<String, String>> {
        if (events.isEmpty()) return emptyList()
        val dtStamp = CalendarEvent.nowUtcStamp()
        val groups = groupEvents(events)
        return groups.map { sorted ->
            val (uid, eventText) = buildVEvent(sorted, alarmDescription, dtStamp)
            val sb = StringBuilder()
            appendCalendarHeader(sb)
            sb.append(eventText)
            appendLine(sb, "END:VCALENDAR")
            "$uid.ics" to sb.toString()
        }
    }

    /** 按分组键聚合，每组按开始时间排序。 */
    private fun groupEvents(events: List<CalendarEvent>): List<List<CalendarEvent>> {
        val groups = LinkedHashMap<String, MutableList<CalendarEvent>>()
        events.forEach { groups.getOrPut(recurringKey(it)) { mutableListOf() } += it }
        return groups.values.map { it.sortedBy { event -> event.start } }
    }

    /** 生成一个分组的 VEVENT，返回 (UID, VEVENT 文本)。 */
    private fun buildVEvent(
        sorted: List<CalendarEvent>,
        alarmDescription: String,
        dtStamp: String,
    ): Pair<String, String> {
        val first = sorted.first()
        val uid = Uuid.random().toString()
        val sb = StringBuilder()
        appendLine(sb, "BEGIN:VEVENT")
        appendLine(sb, "UID:$uid")
        appendLine(sb, "DTSTAMP:$dtStamp")
        appendLine(sb, "DTSTART;TZID=$TZ_ID:${formatLocal(first.start)}")
        appendLine(sb, "DTEND;TZID=$TZ_ID:${formatLocal(first.end)}")
        appendLine(sb, "SUMMARY:" + escapeText(first.title))
        if (first.location.isNotBlank()) appendLine(sb, "LOCATION:" + escapeText(first.location))
        if (first.description.isNotBlank()) appendLine(sb, "DESCRIPTION:" + escapeText(first.description))
        val firstDate = first.start.date
        val lastDate = sorted.last().start.date
        val weekCount = firstDate.daysUntil(lastDate) / 7 + 1
        appendLine(sb, "RRULE:FREQ=WEEKLY;COUNT=$weekCount")
        val actualDates = sorted.map { it.start.date }.toSet()
        val excludedDates = (0 until weekCount)
            .map { firstDate.plus(it * 7L, DateTimeUnit.DAY) }
            .filter { it !in actualDates }
        if (excludedDates.isNotEmpty()) {
            appendLine(
                sb,
                "EXDATE;TZID=$TZ_ID:" + excludedDates.joinToString(",") {
                    formatLocal(LocalDateTime(it, first.start.time))
                }
            )
        }
        first.alarmMinutes?.let { minutes ->
            appendLine(sb, "BEGIN:VALARM")
            appendLine(sb, "ACTION:DISPLAY")
            appendLine(sb, "DESCRIPTION:" + escapeText(alarmDescription))
            appendLine(sb, "TRIGGER:-PT" + minutes + "M")
            appendLine(sb, "END:VALARM")
        }
        appendLine(sb, "END:VEVENT")
        return uid to sb.toString()
    }

    private fun appendCalendarHeader(sb: StringBuilder) {
        appendLine(sb, "BEGIN:VCALENDAR")
        appendLine(sb, "VERSION:2.0")
        appendLine(sb, "PRODID:-//ShiGuangSchedule//ZH")
        appendLine(sb, "CALSCALE:GREGORIAN")
        appendLine(sb, "BEGIN:VTIMEZONE")
        appendLine(sb, "TZID:$TZ_ID")
        appendLine(sb, "BEGIN:STANDARD")
        appendLine(sb, "DTSTART:19700101T000000")
        appendLine(sb, "TZOFFSETFROM:+0800")
        appendLine(sb, "TZOFFSETTO:+0800")
        appendLine(sb, "TZNAME:CST")
        appendLine(sb, "END:STANDARD")
        appendLine(sb, "END:VTIMEZONE")
    }

    /** 分组键只包含日历可见内容，不含任何内部数据库 ID。 */
    private fun recurringKey(event: CalendarEvent): String = listOf(
        event.title,
        event.location,
        event.description,
        event.start.dayOfWeek.name,
        event.start.time.toString(),
        event.end.time.toString(),
        event.timeZoneId,
        event.alarmMinutes?.toString() ?: "-",
    ).joinToString("\u001f")

    /** 追加一行并折行到 75 字节以内，续行以空格开头。 */
    private fun appendLine(sb: StringBuilder, raw: String) {
        if (raw.encodeToByteArray().size <= MAX_LINE_BYTES) {
            sb.append(raw).append("\r\n")
            return
        }
        // 按字符折行，避免切断 UTF-8 多字节字符；首行 75 字节，续行含前导空格共 75 字节。
        var line = StringBuilder()
        var lineBytes = 0
        val limit = MAX_LINE_BYTES
        raw.forEach { ch ->
            val chBytes = ch.toString().encodeToByteArray().size
            if (lineBytes + chBytes > limit) {
                sb.append(line).append("\r\n")
                line = StringBuilder()
                line.append(' ')
                lineBytes = 1
            }
            line.append(ch)
            lineBytes += chBytes
        }
        if (line.isNotEmpty()) sb.append(line).append("\r\n")
    }

    /** 输出本地 DATE-TIME（无 Z），时区由 TZID 指定。 */
    private fun formatLocal(dt: LocalDateTime): String = buildString {
        append(dt.year.toString().padStart(4, '0'))
        append(dt.month.number.toString().padStart(2, '0'))
        append(dt.day.toString().padStart(2, '0'))
        append('T')
        append(dt.hour.toString().padStart(2, '0'))
        append(dt.minute.toString().padStart(2, '0'))
        append(dt.second.toString().padStart(2, '0'))
    }

    private fun escapeText(text: String): String = text
        .replace("\\", "\\\\")
        .replace(";", "\\;")
        .replace(",", "\\,")
        .replace("\r\n", "\\n")
        .replace("\n", "\\n")
        .replace("\r", "\\n")
}
