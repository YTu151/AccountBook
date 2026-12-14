package com.ytq.accountBook.ui.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 时间文案。集中在一个文件里，避免「今天 / 12月9日 / 12-09」三种写法混着出现。
 */
object Dates {

    private val zone: ZoneId get() = ZoneId.systemDefault()

    private val WEEK = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    fun toLocalDate(millis: Long): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    fun toLocalDateTime(millis: Long): LocalDateTime =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime()

    fun fromLocalDate(date: LocalDate): Long =
        date.atStartOfDay(zone).toInstant().toEpochMilli()

    /** "12:31" */
    fun time(millis: Long): String {
        val t = toLocalDateTime(millis)
        return "%02d:%02d".format(t.hour, t.minute)
    }

    /** "12月9日" */
    fun monthDay(date: LocalDate): String = "${date.monthValue}月${date.dayOfMonth}日"

    /** "12月9日 周二" */
    fun monthDayWeek(date: LocalDate): String =
        "${monthDay(date)} ${WEEK[date.dayOfWeek.value - 1]}"

    /**
     * 日期卡头。今天/昨天优先，因为它们比「12月9日 周三」更快认；
     * 其余日期带上星期，方便你回忆「那天是周末还是上班」。
     */
    fun dayHead(date: LocalDate, today: LocalDate = LocalDate.now()): String = when (date) {
        today -> "今天 ${monthDay(date)}"
        today.minusDays(1) -> "昨天 ${monthDay(date)}"
        else -> monthDayWeek(date)
    }

    /** "12月9日 14:20"，回收站里用 */
    fun monthDayTime(millis: Long): String {
        val t = toLocalDateTime(millis)
        return "${t.monthValue}月${t.dayOfMonth}日 %02d:%02d".format(t.hour, t.minute)
    }

    /** 编辑页顶部的日期按钮："今天 · 12月9日" */
    fun dateButton(millis: Long): String {
        val d = toLocalDate(millis)
        return "${dayHead(d)}"
    }

    /** "2026年12月" */
    fun yearMonth(year: Int, month: Int): String = "${year}年${month}月"
}
