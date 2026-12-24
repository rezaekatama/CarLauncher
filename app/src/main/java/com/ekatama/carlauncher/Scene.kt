package com.ekatama.carlauncher

import java.util.Calendar

/** Time-of-day backdrops. [startHour] is when each one takes over. */
enum class DayPart(val key: String, val startHour: Float, val label: Int) {
    PAGI("pagi", 5f, R.string.pagi),
    SIANG("siang", 10f, R.string.siang),
    SORE("sore", 15.5f, R.string.sore),
    MALAM("malam", 18.25f, R.string.malam);

    companion object {
        fun at(hour: Float): DayPart = entries.lastOrNull { hour >= it.startHour } ?: MALAM

        fun now(c: Calendar = Calendar.getInstance()): DayPart =
            at(c.get(Calendar.HOUR_OF_DAY) + c.get(Calendar.MINUTE) / 60f)
    }
}

/** What the sky is doing. [sky] picks the sky photo, the rest drives the effects. */
enum class Sky(val sky: String, val rain: Float, val fog: Float, val thunder: Boolean, val label: Int, val icon: Int) {
    CLEAR("clear", 0f, 0f, false, R.string.w_clear, R.drawable.wx_sun),
    CLOUDY("cloud", 0f, 0f, false, R.string.w_cloud, R.drawable.wx_cloud),
    OVERCAST("rain", 0f, 0.12f, false, R.string.w_overcast, R.drawable.wx_cloud),
    FOG("rain", 0f, 0.75f, false, R.string.w_fog, R.drawable.wx_fog),
    RAIN("rain", 0.7f, 0.15f, false, R.string.w_rain, R.drawable.wx_rain),
    STORM("rain", 1f, 0.22f, true, R.string.w_storm, R.drawable.wx_storm);

    companion object {
        /** WMO weather interpretation codes, as returned by Open-Meteo. */
        fun fromWmo(code: Int): Sky = when (code) {
            0, 1 -> CLEAR
            2 -> CLOUDY
            3 -> OVERCAST
            45, 48 -> FOG
            in 51..86 -> RAIN
            in 95..99 -> STORM
            else -> CLOUDY
        }

        /** Rain strength 0..1 so a drizzle does not look like a downpour. */
        fun rainAmount(code: Int): Float = when (code) {
            51, 56 -> 0.25f
            53, 61, 71, 77 -> 0.4f
            55, 57, 80, 85 -> 0.55f
            63, 66, 73 -> 0.7f
            81 -> 0.8f
            65, 67, 75, 82, 86, 95, 96, 99 -> 1f
            else -> 0f
        }
    }
}

/** What lies beyond the road. The pictures and their sizes are in assets/scenery.json. */
enum class Scenery(val key: String, val label: Int) {
    CITY("kota", R.string.l_city),
    MOUNTAINS("gunung", R.string.l_mountains),
    FOREST("hutan", R.string.l_forest),
    LAKE("danau", R.string.l_lake),
    SEA("laut", R.string.l_sea);

    companion object {
        fun of(key: String?): Scenery = entries.firstOrNull { it.key == key } ?: CITY
    }
}

data class SceneState(val part: DayPart, val sky: Sky, val rain: Float = sky.rain) {
    val key get() = "${part.key}_${sky.sky}"
}
