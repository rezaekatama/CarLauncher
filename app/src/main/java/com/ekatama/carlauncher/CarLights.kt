package com.ekatama.carlauncher

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

/** Something in the system that has another value while the lights of the car are on. */
data class LightSign(val key: String, val off: String, val on: String) {
    /** null: this value says nothing. */
    fun lit(now: String?): Boolean? {
        if (now == on) return true
        if (now == off) return false
        // a brightness may have been changed by hand since: the nearer one counts
        val v = now?.toFloatOrNull() ?: return null
        val toOn = abs(v - (on.toFloatOrNull() ?: return null))
        val toOff = abs(v - (off.toFloatOrNull() ?: return null))
        return if (toOn == toOff) null else toOn < toOff
    }

    fun save(): String = JSONObject().put("key", key).put("off", off).put("on", on).toString()

    companion object {
        fun load(s: String?): LightSign? = s?.let { runCatching { JSONObject(it).run { LightSign(getString("key"), getString("off"), getString("on")) } }.getOrNull() }

        /**
         * What was different while the lights were on and went back afterwards, the best sign first.
         * Everything that only happened to change in between fails the way back.
         */
        fun find(before: Map<String, String>, on: Map<String, String>, after: Map<String, String>): List<LightSign> =
            on.mapNotNull { (key, lit) ->
                val dark = after[key]
                // some only exist from the first time on
                if (dark == null || dark == lit || before[key].let { it != null && it != dark }) null else LightSign(key, dark, lit)
            }.sortedWith(compareBy({ rank(it) }, { it.key }))

        /** Named after the lamps, then night mode, then switches, and only then the brightness, which the driver can change too. */
        private fun rank(s: LightSign): Int {
            val name = s.key.substringAfter(':').lowercase()
            return when {
                LAMP.containsMatchIn(name) -> 0
                s.key == CarLights.NIGHT || "night" in name -> 1
                "bright" in name || "backlight" in name -> 3
                s.off in SWITCH && s.on in SWITCH -> 2
                else -> 4
            }
        }

        private val LAMP = Regex("illum|head_?li|lamp|(^|[._])ill([._]|$)")
        private val SWITCH = setOf("0", "1", "true", "false", "on", "off")
    }
}

/** The hours in which the lights are on, in minutes after midnight. May run past midnight; equal times mean never. */
data class LightHours(val from: Int = 17 * 60 + 30, val to: Int = 6 * 60) {
    fun lit(minute: Int) = if (from <= to) minute in from until to else minute >= from || minute < to
}

/**
 * Whether the lights of the real car are on. The head unit gets that over its illumination wire and dims the screen, but
 * every maker tells it to apps in another way, or not at all. So it is learnt once, by comparing [snapshot]s with the
 * lights off, on and off again, and from then on only that one value is watched.
 */
class CarLights(private val context: Context, private val prefs: SharedPreferences, private val changed: () -> Unit) {
    private val handler = Handler(Looper.getMainLooper())

    var sign: LightSign? = LightSign.load(prefs.getString(SIGN, null))
        set(v) {
            field = v
            prefs.edit().putString(SIGN, v?.save()).apply()
            lit = null
            look()
        }

    /** null until known. */
    var lit: Boolean? = null
        private set
    var value: String? = null
        private set

    private val watch = object : Runnable {
        override fun run() {
            look()
            handler.postDelayed(this, CHECK_MS)
        }
    }

    /** Watching costs one small read a second, and only while the launcher is in view. */
    fun watch(on: Boolean) {
        handler.removeCallbacks(watch)
        if (on) watch.run()
    }

    private fun look() {
        val s = sign
        value = s?.let { read(it.key) }
        val now = s?.lit(value) ?: lit
        if (now == lit) return
        lit = now
        changed()
    }

    private fun read(key: String): String? = runCatching {
        val name = key.substringAfter(':')
        val r = context.contentResolver
        when (key.substringBefore(':')) {
            "system" -> Settings.System.getString(r, name)
            "global" -> Settings.Global.getString(r, name)
            "secure" -> Settings.Secure.getString(r, name)
            "prop" -> property(name)
            "file" -> File(name).readText().trim()
            else -> night()
        }
    }.getOrNull()

    private fun night() = (context.applicationContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK).toString()

    // there is no public way, and starting "getprop" every second would be a waste
    @SuppressLint("PrivateApi")
    private fun property(name: String): String? = Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, name) as? String

    /** All that an app may read and that a head unit could change with the lights. Takes a moment: not for the main thread. */
    fun snapshot(): Map<String, String> {
        val all = HashMap<String, String>()
        fun table(kind: String, uri: Uri) = runCatching {
            context.contentResolver.query(uri, arrayOf("name", "value"), null, null, null)?.use { c ->
                while (c.moveToNext()) all["$kind:${c.getString(0)}"] = c.getString(1) ?: ""
            }
        }
        table("system", Settings.System.CONTENT_URI)
        table("global", Settings.Global.CONTENT_URI)
        table("secure", Settings.Secure.CONTENT_URI)
        runCatching {
            val p = Runtime.getRuntime().exec("getprop")
            p.inputStream.bufferedReader().useLines { lines ->
                for (l in lines) PROPERTY.matchEntire(l)?.let { all["prop:" + it.groupValues[1]] = it.groupValues[2] }
            }
            p.destroy()
        }
        for (dir in listOf("/sys/class/backlight", "/sys/class/leds")) {
            for (light in runCatching { File(dir).listFiles() }.getOrNull().orEmpty()) {
                val f = File(light, "brightness")
                runCatching { f.readText().trim() }.onSuccess { all["file:${f.path}"] = it }
            }
        }
        all[NIGHT] = night()
        // only what can be read again on its own is of use
        return all.filterKeys { read(it) != null }
    }

    companion object {
        const val NIGHT = "night:mode"
        private const val SIGN = "light_sign"
        private const val CHECK_MS = 1_000L
        private val PROPERTY = Regex("""\[(.+?)]: \[(.*)]""")
    }
}
