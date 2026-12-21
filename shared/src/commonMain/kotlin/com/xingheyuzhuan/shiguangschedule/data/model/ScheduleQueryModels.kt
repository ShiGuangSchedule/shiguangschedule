package com.xingheyuzhuan.shiguangschedule.data.model

import kotlinx.datetime.LocalDateTime

/**
 * 通知课程数据模型：单次日程中的课程实例。
 */
data class NotificationCourseModel(
    /** 课程名 */
    val name: String,
    /** 老师 */
    val teacher: String = "",
    /** 上课地点 */
    val position: String = "",
    /** 开始时间 */
    val start: LocalDateTime,
    /** 结束时间 */
    val end: LocalDateTime,
)
