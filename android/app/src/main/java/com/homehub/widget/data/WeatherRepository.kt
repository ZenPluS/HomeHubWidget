package com.homehub.widget.data

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

object Http {
    fun get(url: String, timeoutMs: Int = 15_000): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.setRequestProperty("User-Agent", "HomeHubWidget/1.0 (Android)")
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw java.io.IOException("HTTP $code for $url")
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    fun json(url: String): JSONObject = JSONObject(String(get(url), Charsets.UTF_8))

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}

sealed interface WeatherState {
    data object NoLocation : WeatherState
    data object Loading : WeatherState
    data class Error(val cached: WeatherData?) : WeatherState
    data class Ready(val data: WeatherData) : WeatherState
}

object WeatherRepository {
    private const val TAG = "HomeHubWeather"
    private const val CACHE = "weather.json"
    private const val ERROR_FLAG = "weather_error"

    fun cached(context: Context): WeatherData? = try {
        val f = File(context.filesDir, CACHE)
        if (f.exists()) WeatherData.fromJson(JSONObject(f.readText())) else null
    } catch (e: Exception) {
        Log.w(TAG, "Bad cache", e)
        null
    }

    fun state(context: Context): WeatherState {
        val s = Prefs.read(context)
        val data = cached(context)
        val failed = Prefs.sp(context).getBoolean(ERROR_FLAG, false)
        return when {
            data != null -> WeatherState.Ready(data)
            s.useGps && s.gps == null && !LocationHelper.hasPermission(context) -> WeatherState.NoLocation
            !s.useGps && s.city == null -> WeatherState.NoLocation
            failed -> WeatherState.Error(null)
            else -> WeatherState.Loading
        }
    }

    /** Resolves the location, downloads the forecast and caches it. Returns true on success. */
    suspend fun refresh(context: Context, allowLocationRequest: Boolean = true): Boolean {
        val s = Prefs.read(context)
        val place: City? = if (s.useGps) {
            val loc = if (allowLocationRequest) LocationHelper.current(context) else null
            if (loc != null) {
                val prev = s.gps
                val name = if (prev != null && prev.name.isNotBlank() && distanceKm(prev.lat, prev.lon, loc.first, loc.second) < 2.0) {
                    prev.name
                } else {
                    LocationHelper.placeName(context, loc.first, loc.second) ?: prev?.name.orEmpty()
                }
                City(name, "", loc.first, loc.second).also { Prefs.setGps(context, it) }
            } else s.gps
        } else s.city

        if (place == null) {
            Log.i(TAG, "No location available")
            return false
        }
        return try {
            val data = fetch(place.lat, place.lon, place.name, s.useGps)
            File(context.filesDir, CACHE).writeText(data.toJson().toString())
            Prefs.sp(context).edit().putBoolean(ERROR_FLAG, false).apply()
            true
        } catch (e: Exception) {
            Log.w(TAG, "Weather refresh failed", e)
            Prefs.sp(context).edit().putBoolean(ERROR_FLAG, true).apply()
            false
        }
    }

    private fun fetch(lat: Double, lon: Double, place: String, fromGps: Boolean): WeatherData {
        val la = String.format(Locale.US, "%.4f", lat)
        val lo = String.format(Locale.US, "%.4f", lon)
        val w = Http.json(
            "https://api.open-meteo.com/v1/forecast?latitude=$la&longitude=$lo" +
                "&current=temperature_2m,apparent_temperature,relative_humidity_2m,is_day,weather_code,wind_speed_10m,wind_direction_10m,uv_index" +
                "&hourly=temperature_2m,weather_code,precipitation_probability,is_day" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset" +
                "&timezone=auto&forecast_days=7&timeformat=unixtime&wind_speed_unit=kmh"
        )
        val aqi = try {
            val a = Http.json("https://air-quality-api.open-meteo.com/v1/air-quality?latitude=$la&longitude=$lo&current=european_aqi&timezone=auto")
            a.optJSONObject("current")?.let { if (it.isNull("european_aqi")) null else it.getDouble("european_aqi") }
        } catch (e: Exception) {
            null
        }

        val c = w.getJSONObject("current")
        val h = w.getJSONObject("hourly")
        val d = w.getJSONObject("daily")
        val hTime = h.getJSONArray("time")
        val hourly = (0 until hTime.length()).map { i ->
            HourWeather(
                time = hTime.getLong(i) * 1000,
                tempC = h.getJSONArray("temperature_2m").optDouble(i, 0.0),
                code = h.getJSONArray("weather_code").optInt(i, 3),
                pop = h.getJSONArray("precipitation_probability").optInt(i, 0),
                isDay = h.getJSONArray("is_day").optInt(i, 1) == 1,
            )
        }
        val dTime = d.getJSONArray("time")
        val daily = (0 until dTime.length()).map { i ->
            DayWeather(
                date = dTime.getLong(i) * 1000,
                code = d.getJSONArray("weather_code").optInt(i, 3),
                maxC = d.getJSONArray("temperature_2m_max").optDouble(i, 0.0),
                minC = d.getJSONArray("temperature_2m_min").optDouble(i, 0.0),
                pop = d.getJSONArray("precipitation_probability_max").optInt(i, 0),
                sunrise = d.getJSONArray("sunrise").optLong(i, 0) * 1000,
                sunset = d.getJSONArray("sunset").optLong(i, 0) * 1000,
            )
        }
        return WeatherData(
            place = place,
            fromGps = fromGps,
            tz = w.optString("timezone", java.util.TimeZone.getDefault().id),
            fetchedAt = System.currentTimeMillis(),
            current = CurrentWeather(
                tempC = c.optDouble("temperature_2m", 0.0),
                feelsC = c.optDouble("apparent_temperature", 0.0),
                humidity = c.optDouble("relative_humidity_2m", 0.0),
                windKmh = c.optDouble("wind_speed_10m", 0.0),
                windDir = c.optDouble("wind_direction_10m", 0.0),
                uv = c.optDouble("uv_index", 0.0).let { if (it.isNaN()) 0.0 else it },
                isDay = c.optInt("is_day", 1) == 1,
                code = c.optInt("weather_code", 3),
            ),
            hourly = hourly,
            daily = daily,
            aqi = aqi,
        )
    }

    fun searchCity(query: String, lang: String): List<City> {
        val j = Http.json(
            "https://geocoding-api.open-meteo.com/v1/search?name=${Http.enc(query)}&count=6&language=${Http.enc(lang)}&format=json"
        )
        val arr: JSONArray = j.optJSONArray("results") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val r = arr.getJSONObject(i)
            City(
                name = r.optString("name"),
                detail = listOf(r.optString("admin1"), r.optString("country")).filter { it.isNotBlank() }.joinToString(", "),
                lat = r.getDouble("latitude"),
                lon = r.getDouble("longitude"),
            )
        }
    }

    private fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = FloatArray(1)
        android.location.Location.distanceBetween(lat1, lon1, lat2, lon2, r)
        return r[0] / 1000.0
    }
}
