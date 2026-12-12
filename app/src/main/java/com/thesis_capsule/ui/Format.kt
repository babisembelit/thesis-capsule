package com.thesis_capsule.ui

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** A token price: two decimals from $1 up, four significant digits below it. */
fun formatPrice(value: Double): String {
    if (value >= 1) {
        return "$" + NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
            roundingMode = RoundingMode.HALF_UP
        }.format(value)
    }
    return "$" + BigDecimal(value).round(MathContext(4, RoundingMode.HALF_UP)).stripTrailingZeros().toPlainString()
}

/** A large dollar amount, such as $672.1M. */
fun formatAmount(value: Double): String {
    val units = listOf(1e12 to "T", 1e9 to "B", 1e6 to "M", 1e3 to "K")
    // 999,950 rounds up to the next unit, so compare with a little room.
    val (size, suffix) = units.firstOrNull { value >= it.first * 0.99995 } ?: return "$" + "%.0f".format(Locale.US, value)
    return "$" + "%.1f".format(Locale.US, value / size) + suffix
}

/** A percentage without needless decimals: 100%, 12.5%. */
fun formatPercent(value: Double): String =
    BigDecimal(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%"

/** The change between two numbers, such as +12.5% or −3%. */
fun formatChange(from: Double, to: Double): String {
    val change = (to - from) / from * 100
    val text = formatPercent(kotlin.math.abs(change))
    return if (text == "0%") text else (if (change < 0) "−" else "+") + text
}

private val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)

fun formatDate(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    dateFormat.format(Instant.ofEpochMilli(millis).atZone(zone))

/** How long until [time]: minutes and hours on the last day, then calendar days. */
fun formatTimeLeft(now: Long, time: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val minutes = (time - now + 59_999) / 60_000
    val days = ChronoUnit.DAYS.between(
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate(),
        Instant.ofEpochMilli(time).atZone(zone).toLocalDate(),
    )
    return when {
        minutes <= 0 -> "now"
        minutes < 60 -> "in $minutes min"
        minutes < 24 * 60 -> "in ${minutes / 60} h"
        days == 1L -> "tomorrow"
        else -> "in $days days"
    }
}

/** The time until [time] as a number and its unit, for a big display: "29" and "days". */
fun timeLeftParts(now: Long, time: Long, zone: ZoneId = ZoneId.systemDefault()): Pair<String, String> {
    val text = formatTimeLeft(now, time, zone)
    if (text == "now") return "Ready" to ""
    if (text == "tomorrow") return "1" to "day"
    val (value, unit) = text.removePrefix("in ").split(' ')
    return value to when (unit) {
        "h" -> if (value == "1") "hour" else "hours"
        else -> unit
    }
}

private val dayFormat = DateTimeFormatter.ofPattern("d MMM", Locale.US)

/** A day without the year, such as "9 Dec". */
fun formatDay(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    dayFormat.format(Instant.ofEpochMilli(millis).atZone(zone))

private val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)

/** A month, such as "December 2026". */
fun formatMonth(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    monthFormat.format(Instant.ofEpochMilli(millis).atZone(zone))

private val timeFormat = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.US)

fun formatTime(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    timeFormat.format(Instant.ofEpochMilli(millis).atZone(zone))

/** A Solana address such as "GYDV…Z39j". */
fun shortAddress(address: String) = "${address.take(4)}…${address.takeLast(4)}"
