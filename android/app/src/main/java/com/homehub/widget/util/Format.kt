package com.homehub.widget.util

import android.content.Context
import android.text.format.DateFormat
import com.homehub.widget.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

object Format {
    private fun locale(context: Context): Locale = context.resources.configuration.locales[0]

    fun toUnit(c: Double, fahrenheit: Boolean): Double = if (fahrenheit) c * 9 / 5 + 32 else c

    fun temp(c: Double, fahrenheit: Boolean): String = "${toUnit(c, fahrenheit).roundToInt()}°"

    fun windValue(kmh: Double, fahrenheit: Boolean): Pair<Int, String> =
        if (fahrenheit) (kmh / 1.609).roundToInt() to "mph" else kmh.roundToInt() to "km/h"

    private fun pattern(context: Context, skeleton24: String, skeleton12: String): DateTimeFormatter {
        val loc = locale(context)
        val skeleton = if (DateFormat.is24HourFormat(context)) skeleton24 else skeleton12
        return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(loc, skeleton), loc)
    }

    fun time(context: Context, millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        pattern(context, "Hm", "hm").format(Instant.ofEpochMilli(millis).atZone(zone))

    fun hour(context: Context, millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        pattern(context, "H", "h a").format(Instant.ofEpochMilli(millis).atZone(zone)).replace(" ", "\u202F")

    private fun cap(s: String) = s.replaceFirstChar { it.titlecase(Locale.getDefault()) }

    fun weekdayShort(context: Context, date: LocalDate): String =
        cap(DateTimeFormatter.ofPattern("EEE", locale(context)).format(date).trimEnd('.'))

    fun weekdayLong(context: Context, date: LocalDate): String =
        cap(DateTimeFormatter.ofPattern("EEEE", locale(context)).format(date))

    fun dayMonth(context: Context, date: LocalDate): String {
        val loc = locale(context)
        return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(loc, "dMMM"), loc).format(date)
    }

    fun dayLabel(context: Context, date: LocalDate, long: Boolean, today: LocalDate = LocalDate.now()): String = when (date) {
        today -> context.getString(R.string.today)
        today.plusDays(1) -> context.getString(R.string.tomorrow)
        else -> if (long) weekdayLong(context, date) else weekdayShort(context, date)
    }

    fun duration(context: Context, ms: Long): String {
        val mins = maxOf(1, (ms / 60_000.0).roundToInt())
        if (mins < 60) return context.getString(R.string.dur_minutes, mins)
        val h = mins / 60
        val m = mins % 60
        if (h < 24) return if (m == 0) context.getString(R.string.dur_hours, h) else context.getString(R.string.dur_hours_minutes, h, m)
        val d = (h / 24.0).roundToInt()
        return context.resources.getQuantityString(R.plurals.dur_days, d, d)
    }

    fun uvLevel(context: Context, uv: Double): String {
        val i = when {
            uv < 3 -> 0
            uv < 6 -> 1
            uv < 8 -> 2
            uv < 11 -> 3
            else -> 4
        }
        return context.resources.getStringArray(R.array.uv_levels)[i]
    }

    fun aqiLevel(context: Context, aqi: Double): String {
        val i = when {
            aqi <= 20 -> 0
            aqi <= 40 -> 1
            aqi <= 60 -> 2
            aqi <= 80 -> 3
            aqi <= 100 -> 4
            else -> 5
        }
        return context.resources.getStringArray(R.array.aqi_levels)[i]
    }

    fun compass(context: Context, deg: Double): String {
        val i = ((((deg % 360) + 360) % 360) / 45).roundToInt() % 8
        return context.resources.getStringArray(R.array.compass)[i]
    }
}
