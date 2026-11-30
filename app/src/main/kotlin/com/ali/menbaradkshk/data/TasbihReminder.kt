package com.ali.menbaradkshk.data

import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime

/** التكرار اختياري، فالموعد اليومي الذي اختاره المستخدم يظل معتمداً حتى يغيّره. */
internal data class TasbihReminder(
    val repeating: Boolean = false,
    val everyHours: Int = 3,
    val quietStart: Int = 22 * 60,
    val quietEnd: Int = 6 * 60,
) {
    /** من آخر تذكير، أو من لحظة التفعيل. تساوي الطرفين يعطّل ساعات الهدوء. */
    fun nextDue(now: ZonedDateTime, anchorMillis: Long): ZonedDateTime {
        val instant = now.toInstant()
        val anchor = Instant.ofEpochMilli(anchorMillis).coerceAtMost(instant)
        val due = anchor.plusSeconds(everyHours * 3600L).coerceAtLeast(instant).atZone(now.zone)
        val minute = due.hour * 60 + due.minute
        val quiet = if (quietStart <= quietEnd) {
            minute in quietStart until quietEnd
        } else {
            minute >= quietStart || minute < quietEnd
        }
        if (!quiet) return due

        val tomorrow = quietStart > quietEnd && minute >= quietStart
        val endDate = if (tomorrow) due.toLocalDate().plusDays(1) else due.toLocalDate()
        val endTime = endDate.atTime(LocalTime.of(quietEnd / 60, quietEnd % 60))
        return ZonedDateTime.ofLocal(endTime, now.zone, due.offset)
    }
}
