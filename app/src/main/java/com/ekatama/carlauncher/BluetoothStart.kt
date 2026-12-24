package com.ekatama.carlauncher

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings

/** One start of the head unit: a boot, or waking up. [slept]: deep sleep since the boot, in ms, as is [elapsed]. */
data class Wake(val boot: Int, val elapsed: Long, val slept: Long) {
    /** The head unit has been off since [last]. A nap is no journey: some units doze off for a moment. */
    fun isNew(last: Wake?) = last == null || boot != last.boot || elapsed < last.elapsed || slept - last.slept > 60_000
}

/**
 * Many head units only let Bluetooth sound through once their Bluetooth music app has been opened. This opens it briefly each
 * time the head unit starts, then calls [back] to return to the launcher.
 */
class BluetoothStart(
    private val context: Context,
    private val prefs: SharedPreferences,
    private val launch: (ComponentName) -> Boolean,
    private val ready: () -> Boolean,
    private val bluetooth: () -> Boolean,
    private val back: () -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var seconds = 0
    private var tries = 0
    /** Older Android versions also resume an activity for an instant to hand it an intent: that is no arrival. */
    private val arrived: Runnable = Runnable { stopReturning() }
    private val goBack = object : Runnable {
        override fun run() {
            back()
            // the other app may still be starting right after a boot, and then come up last
            if (++tries < 5) handler.postDelayed(this, 2_000)
        }
    }
    private val tick = object : Runnable {
        override fun run() {
            // not on top of something the driver is doing; Bluetooth itself starts late on some units
            val free = ready()
            if (free) seconds++
            if (free && (seconds >= 20 || seconds >= 4 && bluetooth())) open() else handler.postDelayed(this, 1_000)
        }
    }

    var app: ComponentName?
        get() = prefs.getString("bt_app", null)?.let(ComponentName::unflattenFromString)
        set(v) = prefs.edit().putString("bt_app", v?.flattenToString()).apply()
    var on: Boolean
        get() = prefs.getBoolean("bt_auto", false) && app != null
        set(v) {
            prefs.edit().putBoolean("bt_auto", v).apply()
            if (v) done()   // from the next start on, not in the middle of this journey
        }

    /** When the app was opened last (ms), 0 = never. */
    val lastOpened get() = prefs.getLong("bt_time", 0L)

    /** The launcher has come to the front. */
    fun resume() {
        handler.postDelayed(arrived, 1_000)
        handler.removeCallbacks(tick)
        seconds = 0
        if (on && now().isNew(saved())) handler.postDelayed(tick, 1_000)
    }

    fun pause() {
        handler.removeCallbacks(tick)
        handler.removeCallbacks(arrived)
    }

    private fun stopReturning() = handler.removeCallbacks(goBack)

    fun open() {
        handler.removeCallbacks(tick)
        done()
        prefs.edit().putLong("bt_time", System.currentTimeMillis()).apply()
        tries = 0
        if (launch(app ?: return)) handler.postDelayed(goBack, 5_000)
    }

    private fun done() {
        val w = now()
        prefs.edit().putInt("bt_boot", w.boot).putLong("bt_elapsed", w.elapsed).putLong("bt_slept", w.slept).apply()
    }

    private fun now() = Wake(
        if (Build.VERSION.SDK_INT >= 24) Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0) else 0,
        SystemClock.elapsedRealtime(),
        SystemClock.elapsedRealtime() - SystemClock.uptimeMillis(),
    )

    private fun saved() = if (!prefs.contains("bt_elapsed")) null else
        Wake(prefs.getInt("bt_boot", 0), prefs.getLong("bt_elapsed", 0L), prefs.getLong("bt_slept", 0L))
}
