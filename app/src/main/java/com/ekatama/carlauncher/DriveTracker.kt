package com.ekatama.carlauncher

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import kotlin.math.cos
import kotlin.math.hypot

/** Turns raw fixes into a usable road speed. Kept free of Android types so it can be unit-tested. */
class SpeedFilter {
    private var value = 0f
    private var reportedAt = Long.MIN_VALUE / 2
    private var anchorTime = 0L
    private var anchorLat = 0.0
    private var anchorLon = 0.0

    /**
     * @param reported speed from the receiver in m/s, or null when this fix does not carry one
     * @param accuracy horizontal accuracy of the fix in metres
     */
    fun next(timeMs: Long, lat: Double, lon: Double, reported: Float?, accuracy: Float): Float {
        val dt = (timeMs - anchorTime) / 1000f
        when {
            reported != null -> {
                value = reported
                reportedAt = timeMs
                anchor(timeMs, lat, lon)
            }
            // Many receivers only put the speed in every other fix: keep the last one meanwhile.
            timeMs - reportedAt < 3_000 -> anchor(timeMs, lat, lon)
            // No speed from this chip at all: measure it, over at least a second to tame the noise.
            anchorTime == 0L || dt > 10f -> {
                value = 0f
                anchor(timeMs, lat, lon)
            }
            dt >= 0.95f -> {
                val moved = distance(lat, lon)
                val v = moved / dt
                value = if (moved < accuracy * 0.5f && v < 3f) 0f else v      // position wander while parked
                anchor(timeMs, lat, lon)
            }
        }
        if (value < 0.7f || value > 90f) value = 0f
        return value
    }

    fun reset() {
        value = 0f
        anchorTime = 0L
        reportedAt = Long.MIN_VALUE / 2
    }

    private fun anchor(t: Long, lat: Double, lon: Double) {
        anchorTime = t
        anchorLat = lat
        anchorLon = lon
    }

    private fun distance(lat: Double, lon: Double): Float {
        val dy = (lat - anchorLat) * 111_195
        val dx = (lon - anchorLon) * 111_195 * cos(Math.toRadians(lat))
        return hypot(dx, dy).toFloat()
    }
}

/** Reads the head unit's own GPS while the launcher is on screen. */
class DriveTracker(private val context: Context, private val onSpeed: (Float) -> Unit, private val onPlace: (Location) -> Unit) :
    LocationListener {

    private val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val handler = Handler(Looper.getMainLooper())
    private val filter = SpeedFilter()
    private var running = false

    /** Whether the speed told last was measured; without a signal it is 0. */
    var known = false
        private set

    // Tunnel or parking garage: coast for a few seconds, then stop instead of driving on for ever.
    private val lost = Runnable {
        known = false
        filter.reset()
        onSpeed(0f)
    }

    val allowed get() = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start() {
        if (running || !allowed) return
        val providers = manager.allProviders
        if (LocationManager.GPS_PROVIDER in providers) {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 200L, 0f, this, Looper.getMainLooper())
            running = true
        }
        val last = providers.mapNotNull { p -> runCatching { manager.getLastKnownLocation(p) }.getOrNull() }
        last.maxByOrNull { it.time }?.let(onPlace)
    }

    fun stop() {
        if (!running) return
        running = false
        manager.removeUpdates(this)
        handler.removeCallbacks(lost)
        known = false
        filter.reset()
        onSpeed(0f)
    }

    override fun onLocationChanged(l: Location) {
        known = true
        val speed = if (l.hasSpeed()) l.speed else null
        onSpeed(filter.next(l.elapsedRealtimeNanos / 1_000_000, l.latitude, l.longitude, speed, l.accuracy))
        onPlace(l)
        handler.removeCallbacks(lost)
        handler.postDelayed(lost, 6_000)
    }

    override fun onProviderDisabled(provider: String) {
        known = false
        onSpeed(0f)
    }

    override fun onProviderEnabled(provider: String) = Unit

    @Deprecated("Still called on Android 9 and older; the default implementation does not exist there")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
}
