package com.ekatama.carlauncher

import android.content.SharedPreferences
import android.location.Location
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

data class Weather(val code: Int, val temperature: Float) {
    val sky get() = Sky.fromWmo(code)
    val rain get() = Sky.rainAmount(code)

    companion object {
        fun parse(json: String): Weather {
            val c = JSONObject(json).getJSONObject("current")
            return Weather(c.getInt("weather_code"), c.getDouble("temperature_2m").toFloat())
        }
    }
}

/** Current weather at the car's position, from Open-Meteo (free, no key). */
class WeatherRepository(private val prefs: SharedPreferences, private val onWeather: (Weather) -> Unit) {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var place: Location? = null
    private var fetchedAt: Location? = null
    private var active = false
    private var busy = false
    private var nextTry = 0L
    private val tick = Runnable(::refresh)

    fun start() {
        active = true
        val age = System.currentTimeMillis() - prefs.getLong("wx_time", 0)
        if (age in 0..CACHE_MS) onWeather(Weather(prefs.getInt("wx_code", 0), prefs.getFloat("wx_temp", 0f)))
        refresh()
    }

    fun stop() {
        active = false
        main.removeCallbacks(tick)
    }

    fun moved(l: Location) {
        val first = place == null
        place = l
        val far = fetchedAt?.let { it.distanceTo(l) > 12_000 } ?: false
        if (first || far) {
            nextTry = 0
            refresh()
        }
    }

    private fun refresh() {
        val p = place ?: return
        val now = System.currentTimeMillis()
        if (!active || busy) return
        if (now < nextTry) return schedule(nextTry - now)
        busy = true
        // About 1 km is plenty for weather, and the exact position stays in the car.
        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m,weather_code",
            p.latitude, p.longitude,
        )
        io.execute {
            val result = runCatching { Weather.parse(get(url)) }.onFailure { Log.w("Weather", "Fetch failed: $it") }
            main.post {
                busy = false
                val w = result.getOrNull()
                nextTry = System.currentTimeMillis() + if (w != null) REFRESH_MS else RETRY_MS
                if (w != null) {
                    fetchedAt = p
                    prefs.edit().putInt("wx_code", w.code).putFloat("wx_temp", w.temperature)
                        .putLong("wx_time", System.currentTimeMillis()).apply()
                    onWeather(w)
                }
                if (active) schedule(if (w != null) REFRESH_MS else RETRY_MS)
            }
        }
    }

    private fun schedule(delay: Long) {
        main.removeCallbacks(tick)
        main.postDelayed(tick, delay)
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        try {
            check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private companion object {
        const val REFRESH_MS = 15 * 60_000L
        const val RETRY_MS = 60_000L
        const val CACHE_MS = 2 * 3600_000L
    }
}
