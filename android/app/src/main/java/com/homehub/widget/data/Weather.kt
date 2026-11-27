package com.homehub.widget.data

import com.homehub.widget.R
import org.json.JSONArray
import org.json.JSONObject

data class CurrentWeather(
    val tempC: Double,
    val feelsC: Double,
    val humidity: Double,
    val windKmh: Double,
    val windDir: Double,
    val uv: Double,
    val isDay: Boolean,
    val code: Int,
)

data class HourWeather(val time: Long, val tempC: Double, val code: Int, val pop: Int, val isDay: Boolean)

data class DayWeather(
    val date: Long,
    val code: Int,
    val maxC: Double,
    val minC: Double,
    val pop: Int,
    val sunrise: Long,
    val sunset: Long,
)

data class WeatherData(
    val place: String,
    val fromGps: Boolean,
    val tz: String,
    val fetchedAt: Long,
    val current: CurrentWeather,
    val hourly: List<HourWeather>,
    val daily: List<DayWeather>,
    val aqi: Double?,
) {
    /** Hours starting from the current one, so a slightly stale cache still starts at "now". */
    fun upcomingHours(now: Long = System.currentTimeMillis()): List<HourWeather> =
        hourly.filter { it.time + 3_600_000 > now }

    fun currentPop(now: Long = System.currentTimeMillis()): Int = upcomingHours(now).firstOrNull()?.pop ?: 0

    fun toJson(): JSONObject = JSONObject().apply {
        put("place", place)
        put("fromGps", fromGps)
        put("tz", tz)
        put("fetchedAt", fetchedAt)
        put("aqi", aqi ?: JSONObject.NULL)
        put("current", JSONObject().apply {
            put("tempC", current.tempC); put("feelsC", current.feelsC); put("humidity", current.humidity)
            put("windKmh", current.windKmh); put("windDir", current.windDir); put("uv", current.uv)
            put("isDay", current.isDay); put("code", current.code)
        })
        put("hourly", JSONArray().apply {
            hourly.forEach { h ->
                put(JSONObject().apply {
                    put("time", h.time); put("tempC", h.tempC); put("code", h.code); put("pop", h.pop); put("isDay", h.isDay)
                })
            }
        })
        put("daily", JSONArray().apply {
            daily.forEach { d ->
                put(JSONObject().apply {
                    put("date", d.date); put("code", d.code); put("maxC", d.maxC); put("minC", d.minC)
                    put("pop", d.pop); put("sunrise", d.sunrise); put("sunset", d.sunset)
                })
            }
        })
    }

    companion object {
        fun fromJson(o: JSONObject): WeatherData {
            val c = o.getJSONObject("current")
            val h = o.getJSONArray("hourly")
            val d = o.getJSONArray("daily")
            return WeatherData(
                place = o.getString("place"),
                fromGps = o.optBoolean("fromGps"),
                tz = o.getString("tz"),
                fetchedAt = o.getLong("fetchedAt"),
                aqi = if (o.isNull("aqi")) null else o.getDouble("aqi"),
                current = CurrentWeather(
                    c.getDouble("tempC"), c.getDouble("feelsC"), c.getDouble("humidity"), c.getDouble("windKmh"),
                    c.getDouble("windDir"), c.getDouble("uv"), c.getBoolean("isDay"), c.getInt("code"),
                ),
                hourly = (0 until h.length()).map { i ->
                    val x = h.getJSONObject(i)
                    HourWeather(x.getLong("time"), x.getDouble("tempC"), x.getInt("code"), x.getInt("pop"), x.getBoolean("isDay"))
                },
                daily = (0 until d.length()).map { i ->
                    val x = d.getJSONObject(i)
                    DayWeather(
                        x.getLong("date"), x.getInt("code"), x.getDouble("maxC"), x.getDouble("minC"),
                        x.getInt("pop"), x.getLong("sunrise"), x.getLong("sunset"),
                    )
                },
            )
        }
    }
}

/** Mapping from WMO weather codes (Open-Meteo) to Google weather icons and condition labels. */
object Wmo {
    private val icons: Map<Int, Pair<String, String>> = mapOf(
        0 to ("sunny" to "clear"),
        1 to ("mostly_sunny" to "mostly_clear"),
        2 to ("partly_cloudy" to "partly_clear"),
        3 to same("cloudy"),
        45 to same("mist"), 48 to same("mist"),
        51 to same("drizzle"), 53 to same("drizzle"), 55 to same("showers"),
        56 to same("wintry_mix"), 57 to same("wintry_mix"),
        61 to same("drizzle"), 63 to same("showers"), 65 to same("heavy"),
        66 to same("wintry_mix"), 67 to same("wintry_mix"),
        71 to same("flurries"), 73 to same("snow_showers"), 75 to same("heavy_snow"), 77 to same("flurries"),
        80 to same("scattered_showers"), 81 to same("showers"), 82 to same("heavy"),
        85 to same("scattered_snow"), 86 to same("heavy_snow"),
        95 to same("isolated_tstorms"), 96 to same("strong_tstorms"), 99 to same("strong_tstorms"),
    )

    private fun same(n: String) = n to n

    fun iconName(code: Int, isDay: Boolean): String {
        val pair = icons[code] ?: same("cloudy")
        return if (isDay) pair.first else pair.second
    }

    val allIconNames: Set<String> get() = icons.values.flatMap { listOf(it.first, it.second) }.toSet()

    /** Offline fallback: Material Symbols glyph. */
    fun fallbackIcon(code: Int, isDay: Boolean): Int = when (code) {
        0, 1 -> if (isDay) R.drawable.ic_sunny else R.drawable.ic_clear_night
        2 -> if (isDay) R.drawable.ic_partly_cloudy_day else R.drawable.ic_partly_cloudy_night
        45, 48 -> R.drawable.ic_foggy
        in 51..67, in 80..82 -> R.drawable.ic_rainy
        in 71..77, 85, 86 -> R.drawable.ic_weather_snowy
        in 95..99 -> R.drawable.ic_thunderstorm
        else -> R.drawable.ic_cloud
    }

    fun condition(code: Int, isDay: Boolean): Int = when (code) {
        0 -> if (isDay) R.string.cond_0_day else R.string.cond_0_night
        1 -> if (isDay) R.string.cond_1_day else R.string.cond_1_night
        2 -> R.string.cond_2
        45 -> R.string.cond_45
        48 -> R.string.cond_48
        51 -> R.string.cond_51
        53 -> R.string.cond_53
        55 -> R.string.cond_55
        56 -> R.string.cond_56
        57 -> R.string.cond_57
        61 -> R.string.cond_61
        63 -> R.string.cond_63
        65 -> R.string.cond_65
        66 -> R.string.cond_66
        67 -> R.string.cond_67
        71 -> R.string.cond_71
        73 -> R.string.cond_73
        75 -> R.string.cond_75
        77 -> R.string.cond_77
        80 -> R.string.cond_80
        81 -> R.string.cond_81
        82 -> R.string.cond_82
        85 -> R.string.cond_85
        86 -> R.string.cond_86
        95 -> R.string.cond_95
        96 -> R.string.cond_96
        99 -> R.string.cond_99
        else -> R.string.cond_3
    }
}
