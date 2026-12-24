package com.ekatama.carlauncher

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Finds the up-and-down part of an accelerometer reading, however the head unit is mounted. */
class Vertical {
    private var gx = 0f
    private var gy = 0f
    private var gz = 0f
    private var up = 0f

    /** False if the sensor does not even feel gravity: some head units report one that is not there. */
    var alive = false
        private set

    /** Acceleration upwards without gravity, m/s². [dt] is the time since the previous reading, 0 for the first. */
    fun feed(x: Float, y: Float, z: Float, dt: Float): Float {
        // gravity is whatever stays the same for a second or two
        val k = if (dt <= 0f) 1f else 1f - exp(-dt / 1.5f)
        gx += (x - gx) * k
        gy += (y - gy) * k
        gz += (z - gz) * k
        val g = sqrt(gx * gx + gy * gy + gz * gz)
        alive = g > 5f
        // 30 ms of smoothing takes out the buzz of the engine
        val now = if (alive) (x * gx + y * gy + z * gz) / g - g else 0f
        up += (now - up) * (if (dt <= 0f) 1f else 1f - exp(-dt / 0.03f))
        return up
    }
}

/** The jolts the head unit feels. Reports on the main thread, about 50 times a second. */
class JoltSensor(context: Context, private val onJolt: (Float) -> Unit) : SensorEventListener {
    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var vertical = Vertical()
    private var last = 0L
    private var running = false
    private var peak = 0f

    val exists get() = sensor != null
    val alive get() = vertical.alive

    /** The strongest jolt since the last call, m/s². */
    fun takePeak() = peak.also { peak = 0f }

    fun start() {
        if (running || sensor == null) return
        vertical = Vertical()
        last = 0L
        peak = 0f
        running = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        if (!running) return
        running = false
        manager.unregisterListener(this)
        onJolt(0f)
    }

    override fun onSensorChanged(e: SensorEvent) {
        val dt = if (last == 0L) 0f else ((e.timestamp - last) / 1e9f).coerceIn(0.001f, 0.2f)
        last = e.timestamp
        val v = vertical.feed(e.values[0], e.values[1], e.values[2], dt)
        peak = max(peak, abs(v))
        onJolt(v)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

/**
 * The body of the car on its springs. The jolt moves the front, and the rear once the rear wheels get to the same spot.
 * Runs in small fixed steps, so it behaves the same at any frame rate.
 */
class Suspension {
    /** How far the body is above (+) or below (-) its place over the front and rear wheels, in metres. */
    var front = 0f
        private set
    var rear = 0f
        private set
    private var vFront = 0f
    private var vRear = 0f
    private val past = FloatArray(64)
    private var at = 0
    private var quiet = past.size
    private var rest = 0f

    val moving get() = quiet < past.size || front != 0f || rear != 0f

    fun advance(dt: Float, jolt: Float, speed: Float) {
        val push = if (abs(jolt) <= DEAD) 0f else jolt - DEAD * sign(jolt)
        if (push == 0f && !moving) return
        // a parked car that is rocked moves as a whole
        val delay = if (speed < 1f) 0 else min(past.size - 1, (WHEELBASE / speed / STEP).toInt())
        rest += dt
        while (rest >= STEP) {
            rest -= STEP
            at = (at + 1) % past.size
            past[at] = push
            quiet = if (push != 0f) 0 else min(quiet + 1, past.size)
            vFront += (push - DAMPING * vFront - STIFFNESS * front) * STEP
            front += vFront * STEP
            vRear += (past[(at - delay + past.size) % past.size] - DAMPING * vRear - STIFFNESS * rear) * STEP
            rear += vRear * STEP
        }
        if (quiet == past.size && abs(front) + abs(rear) < 5e-4f && abs(vFront) + abs(vRear) < 5e-3f) {
            front = 0f
            rear = 0f
            vFront = 0f
            vRear = 0f
        }
    }

    companion object {
        /** Weaker than this is the engine or the sensor itself, m/s². */
        const val DEAD = 0.35f
        private const val STEP = 0.01f
        private const val WHEELBASE = 2.455f
        private const val HZ = 1.4f
        private const val STIFFNESS = (2 * PI * HZ * 2 * PI * HZ).toFloat()
        private const val DAMPING = (2 * 0.28 * 2 * PI * HZ).toFloat()
    }
}

/** An ordinary road, for head units without a sensor: small bumps every few dozen metres, and none while standing still. */
class SmoothRoad(private val random: Random = Random.Default) {
    private var ahead = 20f     // metres to the next bump
    private var since = 1f      // seconds since the last one
    private var strength = 0f

    fun jolt(dt: Float, speed: Float): Float {
        if (speed < 1f) {
            since = 1f
            return 0f
        }
        ahead -= speed * dt
        since += dt
        if (ahead <= 0f && since > 2 * HALF) {
            ahead = 12f + 45f * random.nextFloat()
            since = 0f
            strength = (if (random.nextBoolean()) 1f else -1f) * (1.8f + 2.7f * random.nextFloat()) * min(1f, 0.4f + speed / 20f)
        }
        return if (since < HALF) strength else if (since < 2 * HALF) -strength else 0f
    }

    private companion object {
        const val HALF = 0.11f
    }
}

/** A road with a hole or bump every few seconds, to see the movement without driving. */
class BumpyRoad(private val random: Random = Random.Default) {
    private var clock = 0f
    private var next = 0.6f
    private var strength = 1f

    fun jolt(dt: Float, speed: Float): Float {
        clock += dt
        if (clock > next + 2 * HALF) {
            next = clock + 1.4f + 2f * random.nextFloat()
            strength = (if (random.nextBoolean()) 1f else -1f) * (3.5f + 3f * random.nextFloat())
        }
        val t = clock - next
        val hole = if (t < 0f) 0f else if (t < HALF) -strength else strength
        val rough = min(1f, speed / 14f) * (sin(clock * 7.3f) + sin(clock * 12.1f) * 0.8f + sin(clock * 19.7f)) * 0.5f
        return hole + rough
    }

    private companion object {
        const val HALF = 0.11f
    }
}
