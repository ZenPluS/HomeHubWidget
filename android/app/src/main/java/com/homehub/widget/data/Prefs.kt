package com.homehub.widget.data

import android.content.Context
import android.content.SharedPreferences

data class City(val name: String, val detail: String, val lat: Double, val lon: Double)

data class Settings(
    val fahrenheit: Boolean,
    val useGps: Boolean,
    val city: City?,
    val gps: City?,
    val showAllDay: Boolean,
    val hiddenCalendars: Set<String>,
    val order: List<String>,
)

object Sections {
    const val WEATHER = "weather"
    const val ALARM = "alarm"
    const val CALENDAR = "calendar"
    const val HOURLY = "hourly"
    const val DAILY = "daily"
    const val DETAILS = "details"
    val DEFAULT = listOf(WEATHER, ALARM, CALENDAR, HOURLY, DAILY, DETAILS)
}

object Prefs {
    private const val FILE = "settings"
    private const val UNIT = "unit"
    private const val LOC_MODE = "loc_mode"
    private const val CITY = "city"
    private const val GPS = "gps"
    private const val ALL_DAY = "all_day"
    private const val HIDDEN_CALS = "hidden_calendars"
    private const val ORDER = "order"
    private const val REFRESHING = "refreshing"

    fun sp(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun read(context: Context): Settings {
        val p = sp(context)
        val stored = p.getString(ORDER, null)?.split(',')?.filter { it in Sections.DEFAULT }.orEmpty()
        val order = stored + Sections.DEFAULT.filter { it !in stored }
        return Settings(
            fahrenheit = p.getString(UNIT, "C") == "F",
            useGps = p.getString(LOC_MODE, "gps") == "gps",
            city = decodeCity(p.getString(CITY, null)),
            gps = decodeCity(p.getString(GPS, null)),
            showAllDay = p.getBoolean(ALL_DAY, true),
            hiddenCalendars = p.getStringSet(HIDDEN_CALS, emptySet()).orEmpty().toSet(),
            order = order,
        )
    }

    fun setFahrenheit(context: Context, value: Boolean) = sp(context).edit().putString(UNIT, if (value) "F" else "C").apply()
    fun setUseGps(context: Context, value: Boolean) = sp(context).edit().putString(LOC_MODE, if (value) "gps" else "city").apply()
    fun setCity(context: Context, city: City) = sp(context).edit().putString(CITY, encodeCity(city)).apply()
    fun setGps(context: Context, place: City) = sp(context).edit().putString(GPS, encodeCity(place)).apply()
    fun setShowAllDay(context: Context, value: Boolean) = sp(context).edit().putBoolean(ALL_DAY, value).apply()
    fun setOrder(context: Context, order: List<String>) = sp(context).edit().putString(ORDER, order.joinToString(",")).apply()

    fun setCalendarVisible(context: Context, id: Long, visible: Boolean) {
        val current = read(context).hiddenCalendars.toMutableSet()
        if (visible) current.remove(id.toString()) else current.add(id.toString())
        sp(context).edit().putStringSet(HIDDEN_CALS, current).apply()
    }

    fun isRefreshing(context: Context): Boolean {
        val since = sp(context).getLong(REFRESHING, 0L)
        return since > 0 && System.currentTimeMillis() - since < 60_000
    }

    fun setRefreshing(context: Context, value: Boolean) {
        sp(context).edit().putLong(REFRESHING, if (value) System.currentTimeMillis() else 0L).commit()
    }

    private fun encodeCity(c: City) = listOf(c.name, c.detail, c.lat.toString(), c.lon.toString()).joinToString("\u001F")

    private fun decodeCity(s: String?): City? {
        val parts = s?.split('\u001F') ?: return null
        if (parts.size != 4) return null
        val lat = parts[2].toDoubleOrNull() ?: return null
        val lon = parts[3].toDoubleOrNull() ?: return null
        return City(parts[0], parts[1], lat, lon)
    }
}
