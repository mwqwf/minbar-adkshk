package com.ali.menbaradkshk.data

import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class TasbihReminderTest {
    private fun next(settings: TasbihReminder, anchor: String, now: String) =
        settings.nextDue(ZonedDateTime.parse(now), ZonedDateTime.parse(anchor).toInstant().toEpochMilli())

    @Test fun repeatedSchedulingKeepsOriginalDueTime() {
        val settings = TasbihReminder(repeating = true)
        for (now in listOf("2026-11-30T09:10Z", "2026-11-30T11:55Z")) {
            assertEquals(ZonedDateTime.parse("2026-11-30T12:00Z"), next(settings, "2026-11-30T09:00Z", now))
        }
    }

    @Test fun quietHoursDeferNightAndLateDeliveryUntilMorning() {
        val settings = TasbihReminder(repeating = true)
        val expected = ZonedDateTime.parse("2026-12-01T06:00Z")
        assertEquals(expected, next(settings, "2026-11-30T20:00Z", "2026-11-30T20:30Z"))
        assertEquals(expected, next(settings, "2026-11-30T16:00Z", "2026-12-01T02:30Z"))
        assertEquals(expected, next(settings, "2026-11-30T16:00Z", "2026-12-01T06:00Z"))
    }

    @Test fun daytimeQuietAndEqualEndpoints() {
        val settings = TasbihReminder(everyHours = 2, quietStart = 12 * 60, quietEnd = 13 * 60 + 15)
        val anchor = "2026-11-30T10:00Z"
        assertEquals(ZonedDateTime.parse("2026-11-30T13:15Z"), next(settings, anchor, anchor))
        assertEquals(ZonedDateTime.parse("2026-11-30T12:00Z"), next(settings.copy(quietEnd = 720), anchor, anchor))
    }

    @Test fun repeatedAutumnHourDoesNotSelectAnEndInThePast() {
        val settings = TasbihReminder(everyHours = 1, quietEnd = 150)
        val anchor = "2026-10-25T00:10+02:00[Europe/Paris]"
        val late = "2026-10-25T02:10+01:00[Europe/Paris]"
        assertEquals(ZonedDateTime.parse("2026-10-25T02:30+01:00[Europe/Paris]"), next(settings, anchor, late))
    }

    @Test fun springClockChangeKeepsQuietEndInLocalTime() {
        val settings = TasbihReminder(everyHours = 1)
        val date = "2026-03-29T01:30+01:00[Europe/Paris]"
        assertEquals(ZonedDateTime.parse("2026-03-29T06:00+02:00[Europe/Paris]"), next(settings, date, date))
    }
}
