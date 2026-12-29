package com.ekatama.carlauncher

import android.content.SharedPreferences
import android.location.Location
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** What was observed at airport [station], [km] from the car, at [time] in ms. */
data class Weather(val sky: Sky, val rain: Float, val temperature: Float, val time: Long, val station: String, val km: Int) {
    companion object {
        /** The nearest airport's latest report, if there is one close by that is recent enough to say what it is like now. */
        fun fromAirports(json: String, lat: Double, lon: Double, now: Long): Weather? {
            if (json.isBlank()) return null
            val all = JSONArray(json)
            return (0 until all.length()).mapNotNull { i ->
                val r = all.getJSONObject(i)
                val time = r.optLong("obsTime") * 1000
                val temp = r.optDouble("temp")
                val km = distance(lat, lon, r.optDouble("lat"), r.optDouble("lon"))
                val state = metar(r.optString("rawOb"))
                if (state == null || temp.isNaN() || km.isNaN() || km > NEAR_KM || now - time > MAX_AGE_MS) return@mapNotNull null
                Weather(state.first, state.second, temp.toFloat(), time, r.optString("name").substringBefore(','), km.roundToInt())
            }.minWithOrNull(compareBy<Weather> { it.km }.thenByDescending { it.time })
        }

        /** Sky and rain strength from an airport report such as "METAR WIII 240830Z 27012KT 9999 -RA SCT020 32/24 Q1007 NOSIG". */
        fun metar(raw: String): Pair<Sky, Float>? {
            // what follows is a forecast or a remark, not the present
            val words = raw.split(' ').takeWhile { it !in setOf("TEMPO", "BECMG", "NOSIG", "RMK") }
            var rain = 0f
            var thunder = false
            var fog = false
            var known = false
            var sky = Sky.CLEAR
            for (w in words) {
                PRESENT.matchEntire(w)?.let {
                    val (strength, kind, what) = it.destructured
                    if (kind == "TS") thunder = true
                    val amount = when {
                        what.isEmpty() -> 0f
                        what.startsWith("DZ") -> 0.25f
                        strength == "-" -> 0.4f
                        strength == "+" -> 1f
                        else -> 0.7f
                    }
                    rain = max(rain, amount)
                }
                if (w == "FG" || w == "FZFG") fog = true
                if (w == "CAVOK" || w in setOf("SKC", "CLR", "NSC", "NCD")) known = true
                CLOUD.find(w)?.let {
                    known = true
                    val s = when (it.value) {
                        "FEW" -> Sky.CLEAR
                        "OVC", "VV" -> Sky.OVERCAST
                        else -> Sky.CLOUDY
                    }
                    if (s > sky) sky = s
                }
            }
            return when {
                thunder -> Sky.STORM to rain
                rain > 0 -> Sky.RAIN to rain
                fog -> Sky.FOG to 0f
                known -> sky to 0f
                else -> null
            }
        }

        private fun distance(lat: Double, lon: Double, lat2: Double, lon2: Double): Double =
            hypot(lat2 - lat, (lon2 - lon) * cos(Math.toRadians(lat))) * 111.2

        private val PRESENT = Regex("([-+]?)(TS|SH|FZ|)((?:RA|DZ|SN|SG|PL|GR|GS)*)")
        private val CLOUD = Regex("^(FEW|SCT|BKN|OVC|VV)(?=[0-9/])")

        /** Showers are local: further away an airport says little about here. */
        const val NEAR_KM = 60.0

        /** Older than this says nothing about now. */
        const val MAX_AGE_MS = 100 * 60_000L
    }
}

/**
 * The weather as the nearest airport observes it now, from the NOAA Aviation Weather Center (free, no key). No forecasts:
 * models report rain over Indonesia most of the day.
 * [onWeather] gets null once the last answer is too old to go by, such as after hours without internet.
 */
class WeatherRepository(private val prefs: SharedPreferences, private val onWeather: (Weather?) -> Unit) {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var place: Location? = null
    private var fetchedAt: Location? = null
    private var active = false
    private var busy = false
    private var nextTry = 0L
    private var last: Weather? = null
    private val tick = Runnable(::refresh)

    fun start() {
        active = true
        last = restore()
        onWeather(last)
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
        val now = System.currentTimeMillis()
        if (!active || busy) return
        if (last?.let { fresh(it, now) } == false) {
            last = null
            onWeather(null)
        }
        val p = place ?: return schedule(RETRY_MS)
        if (now < nextTry) return schedule(nextTry - now)
        busy = true
        io.execute {
            val result = observed(p)
            main.post {
                busy = false
                nextTry = System.currentTimeMillis() + if (result != null) REFRESH_MS else RETRY_MS
                if (result != null) {
                    fetchedAt = p
                    last = result
                    save(result)
                    onWeather(result)
                }
                if (active) schedule(if (result != null) REFRESH_MS else RETRY_MS)
            }
        }
    }

    private fun observed(p: Location): Weather? = runCatching {
        // a box around the place rounded to 0.1 degrees; which airport is nearest is worked out here
        val lat = (p.latitude * 10).roundToInt() / 10.0
        val lon = (p.longitude * 10).roundToInt() / 10.0
        val url = String.format(
            Locale.US, "https://aviationweather.gov/api/data/metar?bbox=%.1f,%.1f,%.1f,%.1f&format=json",
            lat - 0.6, lon - 0.6, lat + 0.6, lon + 0.6,
        )
        Weather.fromAirports(get(url), p.latitude, p.longitude, System.currentTimeMillis())
    }.onFailure { Log.w("Weather", "No airport report: $it") }.getOrNull()

    private fun fresh(w: Weather, now: Long) = now - w.time in -REFRESH_MS..Weather.MAX_AGE_MS

    private fun save(w: Weather) = prefs.edit()
        .putString("wx_sky", w.sky.name).putFloat("wx_rain", w.rain).putFloat("wx_temp", w.temperature)
        .putLong("wx_time", w.time).putString("wx_station", w.station).putInt("wx_km", w.km).apply()

    private fun restore(): Weather? {
        val sky = Sky.entries.firstOrNull { it.name == prefs.getString("wx_sky", null) } ?: return null
        return Weather(
            sky, prefs.getFloat("wx_rain", 0f), prefs.getFloat("wx_temp", 0f), prefs.getLong("wx_time", 0),
            prefs.getString("wx_station", null) ?: return null, prefs.getInt("wx_km", 0),
        ).takeIf { fresh(it, System.currentTimeMillis()) }
    }

    private fun schedule(delay: Long) {
        main.removeCallbacks(tick)
        main.postDelayed(tick, delay)
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        c.setRequestProperty("User-Agent", "AirCarLauncher")   // not the default, which names the device
        try {
            if (c.responseCode == 204) return ""   // no airport there
            check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private companion object {
        const val REFRESH_MS = 15 * 60_000L
        const val RETRY_MS = 60_000L
    }
}
