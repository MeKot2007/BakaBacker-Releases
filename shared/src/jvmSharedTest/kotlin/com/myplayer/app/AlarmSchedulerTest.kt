package com.myplayer.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

/**
 * Планировщик будильника: когда прозвенит следующий звонок. Логика общая для Android и Desktop,
 * время считается в местной зоне — проверка задаёт «сейчас» той же зоной.
 */
class AlarmSchedulerTest {
    /** Момент в местной зоне с обнулёнными секундами и миллисекундами. */
    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0, second: Int = 0): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day, hour, minute, second)
        }.timeInMillis

    /** Читаемый вид момента: «день месяца, часы:минуты, день недели (ISO, понедельник = 1)». */
    private fun describe(ms: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        val iso = when (c.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            else -> 7
        }
        val second = c.get(Calendar.SECOND)
        val millis = c.get(Calendar.MILLISECOND)
        return "${c.get(Calendar.DAY_OF_MONTH)} ${c.get(Calendar.HOUR_OF_DAY)}:${c.get(Calendar.MINUTE)} " +
            "$iso $second $millis"
    }

    @Test
    fun oneOffAlarmRingsTodayWhileItsTimeIsStillAhead() {
        val now = at(2026, 12, 21, 6, 0) // понедельник, 7:30 ещё впереди
        val trigger = AlarmScheduler.computeNextTriggerTimeMs(AlarmConfig(hour = 7, minute = 30), now)
        assertEquals("21 7:30 1 0 0", describe(trigger))
    }

    @Test
    fun oneOffAlarmMovesToTomorrowOnceItsTimeHasComeOrPassed() {
        val config = AlarmConfig(hour = 7, minute = 30)
        assertEquals("ровно в момент звонка следующим будет завтра",
            "22 7:30 2 0 0", describe(AlarmScheduler.computeNextTriggerTimeMs(config, at(2026, 12, 21, 7, 30))))
        assertEquals("22 7:30 2 0 0", describe(AlarmScheduler.computeNextTriggerTimeMs(config, at(2026, 12, 21, 8, 0))))
    }

    @Test
    fun repeatingAlarmPicksTheNextAllowedWeekday() {
        // пн 21 декабря 2026, 10:00 — сегодняшний 7:30 уже прошёл
        val now = at(2026, 12, 21, 10, 0)
        fun next(days: Set<Int>) = describe(AlarmScheduler.computeNextTriggerTimeMs(AlarmConfig(hour = 7, minute = 30, repeatDays = days), now))
        assertEquals("пн/ср/пт → среда", "23 7:30 3 0 0", next(setOf(1, 3, 5)))
        assertEquals("только понедельник → через неделю", "28 7:30 1 0 0", next(setOf(1)))
        assertEquals("суббота", "26 7:30 6 0 0", next(setOf(6)))
        assertEquals("каждый день → завтра", "22 7:30 2 0 0", next((1..7).toSet()))
    }

    @Test
    fun repeatingAlarmRingsTodayOnAnAllowedWeekday() {
        val now = at(2026, 12, 21, 6, 0) // понедельник, 7:30 ещё впереди
        val config = AlarmConfig(hour = 7, minute = 30, repeatDays = setOf(1, 3, 5))
        assertEquals("21 7:30 1 0 0", describe(AlarmScheduler.computeNextTriggerTimeMs(config, now)))
    }

    @Test
    fun aWeekendOnlyAlarmSkipsFiveDaysFromMonday() {
        val now = at(2026, 12, 21, 12, 0)
        val config = AlarmConfig(hour = 9, minute = 0, repeatDays = setOf(6, 7))
        assertEquals("26 9:0 6 0 0", describe(AlarmScheduler.computeNextTriggerTimeMs(config, now)))
    }

    @Test
    fun sundayIsTheSeventhIsoDay() {
        // суббота 26 декабря 2026, 23:59: у воскресного будильника на 0:05 минута впереди
        val now = at(2026, 12, 26, 23, 59)
        val config = AlarmConfig(hour = 0, minute = 5, repeatDays = setOf(7))
        assertEquals("27 0:5 7 0 0", describe(AlarmScheduler.computeNextTriggerTimeMs(config, now)))
    }
}
