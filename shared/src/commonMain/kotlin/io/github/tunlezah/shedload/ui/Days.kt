package io.github.tunlezah.shedload.ui

import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime

/** Such as "28 Dec 2026", on this phone's calendar. */
fun day(millis: Long, zone: TimeZone = TimeZoneContext.System.currentTimeZone()): String {
    val date = Instant.fromEpochMilliseconds(millis).toLocalDateTime(zone).date
    val month = date.month.name.take(3).lowercase().replaceFirstChar(Char::uppercase)
    return "${date.day} $month ${date.year}"
}
