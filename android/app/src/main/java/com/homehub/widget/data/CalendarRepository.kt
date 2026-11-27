package com.homehub.widget.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.util.Log
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

data class CalendarEvent(
    val id: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val color: Int,
    val location: String,
    /** Local day under which the event is listed (events already started are listed under today). */
    val day: LocalDate,
    /** Original provider values, used when opening the event in the calendar app. */
    val rawBegin: Long,
    val rawEnd: Long,
)

data class CalendarInfo(val id: Long, val name: String, val account: String, val color: Int)

object CalendarRepository {
    private const val TAG = "HomeHubCalendar"

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun calendars(context: Context): List<CalendarInfo> {
        if (!hasPermission(context)) return emptyList()
        val out = mutableListOf<CalendarInfo>()
        try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(
                    CalendarContract.Calendars._ID,
                    CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                    CalendarContract.Calendars.ACCOUNT_NAME,
                    CalendarContract.Calendars.CALENDAR_COLOR,
                ),
                "${CalendarContract.Calendars.VISIBLE} = 1",
                null,
                "${CalendarContract.Calendars.ACCOUNT_NAME}, ${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME}",
            )?.use { c ->
                while (c.moveToNext()) {
                    out += CalendarInfo(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty(), c.getInt(3))
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Calendars query failed", e)
        }
        return out
    }

    /** Events from now until the end of the 7th day, grouped by day in chronological order. */
    fun upcoming(context: Context, now: Long = System.currentTimeMillis()): List<CalendarEvent>? {
        if (!hasPermission(context)) return null
        val settings = Prefs.read(context)
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val limitDay = today.plusDays(7)
        val limit = limitDay.atStartOfDay(zone).toInstant().toEpochMilli()
        val queryStart = today.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val queryEnd = limitDay.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, queryStart)
            ContentUris.appendId(it, queryEnd)
        }.build()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.DISPLAY_COLOR,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.SELF_ATTENDEE_STATUS,
        )
        val events = mutableListOf<CalendarEvent>()
        try {
            context.contentResolver.query(uri, projection, "${CalendarContract.Instances.VISIBLE} = 1", null, null)?.use { c ->
                while (c.moveToNext()) {
                    if (c.getInt(8) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                    if (c.getLong(7).toString() in settings.hiddenCalendars) continue
                    val allDay = c.getInt(4) == 1
                    if (allDay && !settings.showAllDay) continue
                    val rawBegin = c.getLong(2)
                    val rawEnd = c.getLong(3)
                    var begin = rawBegin
                    var end = rawEnd
                    val startDay: LocalDate
                    if (allDay) {
                        // All-day instances are stored as UTC midnights: convert them to local midnights.
                        startDay = Instant.ofEpochMilli(begin).atOffset(ZoneOffset.UTC).toLocalDate()
                        val endDay = Instant.ofEpochMilli(end).atOffset(ZoneOffset.UTC).toLocalDate()
                        begin = startDay.atStartOfDay(zone).toInstant().toEpochMilli()
                        end = endDay.atStartOfDay(zone).toInstant().toEpochMilli()
                    } else {
                        startDay = Instant.ofEpochMilli(begin).atZone(zone).toLocalDate()
                    }
                    if (end <= now || begin >= limit) continue
                    events += CalendarEvent(
                        id = c.getLong(0),
                        title = c.getString(1).orEmpty(),
                        begin = begin,
                        end = end,
                        allDay = allDay,
                        color = c.getInt(5),
                        location = c.getString(6).orEmpty().trim(),
                        day = if (startDay.isBefore(today)) today else startDay,
                        rawBegin = rawBegin,
                        rawEnd = rawEnd,
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Instances query failed", e)
        }
        return events.sortedWith(compareBy<CalendarEvent> { it.day }.thenBy { !it.allDay }.thenBy { it.begin }.thenBy { it.title })
    }
}
