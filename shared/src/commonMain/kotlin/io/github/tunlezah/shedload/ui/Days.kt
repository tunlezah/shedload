package io.github.tunlezah.shedload.ui

import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime

/** Such as "28 Dec 2026", on this phone's calendar. */
fun day(millis: Long, zone: TimeZone = TimeZoneContext.System.currentTimeZone()): String {
    val date = at(millis, zone).date
    val month = date.month.name.take(3).lowercase().replaceFirstChar(Char::uppercase)
    return "${date.day} $month ${date.year}"
}

/** Such as "28 Dec 2026, 15:40". */
fun dayAndTime(millis: Long, zone: TimeZone = TimeZoneContext.System.currentTimeZone()): String =
    "${day(millis, zone)}, ${at(millis, zone).run { "${twoDigits(hour)}:${twoDigits(minute)}" }}"

/** Files with these names sort by when they were made, and none replaces the last one. */
fun backupName(millis: Long, zone: TimeZone = TimeZoneContext.System.currentTimeZone()): String =
    at(millis, zone).run { "Shedload backup $date ${twoDigits(hour)}${twoDigits(minute)}.zip" }

private fun at(millis: Long, zone: TimeZone): LocalDateTime = Instant.fromEpochMilliseconds(millis).toLocalDateTime(zone)

private fun twoDigits(number: Int) = number.toString().padStart(2, '0')
