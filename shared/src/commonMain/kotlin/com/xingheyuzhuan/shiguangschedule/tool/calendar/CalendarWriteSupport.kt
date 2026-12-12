package com.xingheyuzhuan.shiguangschedule.tool.calendar

/** 平台日历账户写入能力，由各平台以 @Single 实现，未注册即表示不支持。 */
interface CalendarWriteSupport {
    /** 全量写入指定课表，tableIds 为课表 ID 列表。 */
    suspend fun write(tableIds: List<String>): Result<Unit>
}
