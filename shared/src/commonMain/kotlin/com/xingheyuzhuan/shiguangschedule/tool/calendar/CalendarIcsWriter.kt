package com.xingheyuzhuan.shiguangschedule.tool.calendar

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** 将 [CalendarEvent] 列表转换为 RFC 5545 ICS 文本。 */
object CalendarIcsWriter {

    private const val MAX_LINE_BYTES = 75

    /**
     * 每个事件对应一个 VEVENT。
     * [alarmDescription] 是 VALARM 的显示文本（RFC 5545 要求 ACTION:DISPLAY 必须有 DESCRIPTION）。
     */
    fun write(events: List<CalendarEvent>, alarmDescription: String): String {
        val sb = StringBuilder()
        val dtStamp = CalendarEvent.nowUtcStamp()

        appendLine(sb, "BEGIN:VCALENDAR")
        appendLine(sb, "VERSION:2.0")
        appendLine(sb, "PRODID:-//ShiGuangSchedule//ZH")
        appendLine(sb, "CALSCALE:GREGORIAN")

        events.forEach { event ->
            appendLine(sb, "BEGIN:VEVENT")
            appendLine(sb, "UID:" + escapeText(event.uid) + "@shiguangschedule.com")
            appendLine(sb, "DTSTAMP:" + dtStamp)
            appendLine(sb, "DTSTART:" + formatUtc(event.start, event.timeZoneId))
            appendLine(sb, "DTEND:" + formatUtc(event.end, event.timeZoneId))
            appendLine(sb, "SUMMARY:" + escapeText(event.title))
            if (event.location.isNotBlank()) {
                appendLine(sb, "LOCATION:" + escapeText(event.location))
            }
            if (event.description.isNotBlank()) {
                appendLine(sb, "DESCRIPTION:" + escapeText(event.description))
            }
            event.alarmMinutes?.let { minutes ->
                appendLine(sb, "BEGIN:VALARM")
                appendLine(sb, "ACTION:DISPLAY")
                appendLine(sb, "DESCRIPTION:" + escapeText(alarmDescription))
                appendLine(sb, "TRIGGER:-PT" + minutes + "M")
                appendLine(sb, "END:VALARM")
            }
            appendLine(sb, "END:VEVENT")
        }

        appendLine(sb, "END:VCALENDAR")
        return sb.toString()
    }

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

    /** 用 timeZoneId 将本地时间解析为 Instant，再以 UTC 格式输出。 */
    private fun formatUtc(dt: LocalDateTime, timeZoneId: String): String {
        val zone = runCatching { TimeZone.of(timeZoneId) }.getOrDefault(TimeZone.UTC)
        val instant = dt.toInstant(zone)
        val stamp = instant.toString().substringBefore('.')
            .replace("-", "").replace(":", "")
        return if (stamp.endsWith('Z')) stamp else stamp + "Z"
    }

    private fun escapeText(text: String): String = text
        .replace("\\", "\\\\")
        .replace(";", "\\;")
        .replace(",", "\\,")
        .replace("\r\n", "\\n")
        .replace("\n", "\\n")
        .replace("\r", "\\n")
}
