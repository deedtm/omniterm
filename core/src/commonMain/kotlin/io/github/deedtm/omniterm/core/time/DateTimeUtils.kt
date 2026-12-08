package io.github.deedtm.omniterm.core.time

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Cross-platform date/time helpers built on kotlin.time and kotlinx.datetime.
 */
@OptIn(ExperimentalTime::class)
object DateTimeUtils {

    fun currentEpochMillis(): Long = Clock.System.now().toEpochMilliseconds()

    fun currentLocalDate(timeZone: TimeZone = TimeZone.currentSystemDefault()): LocalDate =
        Clock.System.todayIn(timeZone)

    fun currentEpochDay(timeZone: TimeZone = TimeZone.currentSystemDefault()): Long =
        currentLocalDate(timeZone).toEpochDays()

    fun localDateFromEpochDay(epochDay: Long): LocalDate = LocalDate.fromEpochDays(epochDay)

    fun isoDayOfWeek(epochDay: Long): Int = LocalDate.fromEpochDays(epochDay).dayOfWeek.isoDayNumber

    fun formatIsoDate(date: LocalDate): String =
        "${date.year.toString().padStart(4, '0')}-${date.month.number.toString().padStart(2, '0')}-${date.day.toString().padStart(2, '0')}"

    fun formatIsoDate(epochDay: Long): String = formatIsoDate(LocalDate.fromEpochDays(epochDay))

    fun formatRuDate(date: LocalDate): String =
        "${date.day.toString().padStart(2, '0')}.${date.month.number.toString().padStart(2, '0')}.${date.year.toString().padStart(4, '0')}"

    fun formatRuDate(epochDay: Long): String = formatRuDate(LocalDate.fromEpochDays(epochDay))

    fun formatRuDateTime(epochMs: Long, timeZone: TimeZone = TimeZone.currentSystemDefault()): String {
        val dt = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(timeZone)
        val dd = dt.day.toString().padStart(2, '0')
        val mm = dt.month.number.toString().padStart(2, '0')
        val yyyy = dt.year.toString().padStart(4, '0')
        val hh = dt.hour.toString().padStart(2, '0')
        val min = dt.minute.toString().padStart(2, '0')
        return "$dd.$mm.$yyyy $hh:$min"
    }

    fun formatDayMonthFromEpochSeconds(
        epochSec: Long,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): String {
        val dt = Instant.fromEpochSeconds(epochSec).toLocalDateTime(timeZone)
        return "${dt.day.toString().padStart(2, '0')}.${dt.month.number.toString().padStart(2, '0')}"
    }
}
