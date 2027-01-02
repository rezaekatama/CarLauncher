package com.ekatama.carlauncher

import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** In km/h: below [on] the cameras show by themselves, above [off] the scenery comes back. In between all stays as it is. */
data class SpeedGate(val on: Int = 40, val off: Int = 45) {
    /** The other limit gives way. */
    fun withOn(v: Int) = v.coerceIn(STEP, MAX - STEP).let { SpeedGate(it, max(off, it + STEP)) }
    fun withOff(v: Int) = v.coerceIn(2 * STEP, MAX).let { SpeedGate(min(on, it - STEP), it) }

    companion object {
        const val STEP = 5
        private const val MAX = 120
    }
}

/** Whether the car is slow enough for the cameras. It starts parked, as head units do. */
class SlowCar {
    var slow = true
        private set
    private var since = NEVER

    /** [kmh]: null while the GPS has no signal, as in a garage, where nothing should change. Returns whether something has. */
    fun next(kmh: Float?, now: Long, gate: SpeedGate): Boolean {
        val before = slow
        when {
            kmh == null || kmh >= gate.on -> since = NEVER
            since == NEVER -> since = now
        }
        // a single odd fix on the highway does not count
        if (since != NEVER && now - since >= HOLD_MS) slow = true
        if (kmh != null && kmh > gate.off) slow = false
        return slow != before
    }

    private companion object {
        const val NEVER = -1L
        const val HOLD_MS = 2_000L
    }
}

/**
 * Where the car is seen from while parking. It looks at the middle of the car, moved by [ahead] and [up] metres, from
 * [DISTANCE] metres away: from [azimuth] degrees, clockwise from straight ahead, and [elevation] degrees up. That place is
 * at [x], [y] in design pixels. [fade]: see docs/LATAR_LAUNCHER.md of 360 Viewer.
 */
class ParkView(
    azimuth: Double, elevation: Double, ahead: Double, up: Double,
    private val focal: Double, private val x: Double, private val y: Double, val fade: FloatArray,
) {
    private val a = Math.toRadians(azimuth)
    private val e = Math.toRadians(elevation)

    // to the right, upwards and into the picture, each as: to the car's right, ahead, up
    private val right = doubleArrayOf(-cos(a), sin(a), 0.0)
    private val above = doubleArrayOf(-sin(a) * sin(e), -cos(a) * sin(e), cos(e))
    private val into = doubleArrayOf(-sin(a) * cos(e), -cos(a) * cos(e), -sin(e))
    private val eye = doubleArrayOf(-into[0] * DISTANCE, ahead - into[1] * DISTANCE, up - into[2] * DISTANCE)

    private fun dot(p: DoubleArray, q: DoubleArray) = p[0] * q[0] + p[1] * q[1] + p[2] * q[2]

    /** As [cameraMatrix]: from metres towards the tail, to the right and up, from the front axle on, to clip coordinates. */
    fun matrix(vp: Viewport): FloatArray {
        val axes = listOf(
            doubleArrayOf(0.0, -1.0, 0.0), doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0),
            doubleArrayOf(-eye[0], FRONT_AXLE - eye[1], -eye[2]),
        )
        val ox = 2 * (x + vp.offX) / vp.dw - 1
        val oy = 1 - 2 * (y + vp.offY) / vp.dh
        return FloatArray(16) { i ->
            val p = axes[i / 4]
            val z = dot(p, into)
            when (i % 4) {
                0 -> z * ox + 2 * focal / vp.dw * dot(p, right)
                1 -> z * oy + 2 * focal / vp.dh * dot(p, above)
                // a narrow range: 360 Viewer sorts the parts of the car by it
                2 -> (z * (FAR + NEAR) - if (i / 4 == 3) 2 * FAR * NEAR else 0.0) / (FAR - NEAR)
                else -> z
            }.toFloat()
        }
    }

    /** Where a place on the car is, in design pixels. */
    fun pixel(tail: Double, side: Double, up: Double): Pair<Float, Float> {
        val p = doubleArrayOf(side - eye[0], FRONT_AXLE - tail - eye[1], up - eye[2])
        val k = focal / dot(p, into)
        return (x + k * dot(p, right)).toFloat() to (y - k * dot(p, above)).toFloat()
    }

    /** The light on the floor of the studio: centre and half size in design pixels. */
    val pool = pixel(FRONT_AXLE, 0.0, 0.0).let { (px, py) ->
        val wide = (focal / DISTANCE * POOL).toFloat()
        floatArrayOf(px, py, wide, (wide * sin(e) / 0.75).toFloat())
    }

    /** By [Wheel]. The side towards the viewer, who is always to the left of the car, and from there to the other one. */
    val tyres = Wheel.entries.map { w ->
        val front = w == Wheel.FRONT_LEFT || w == Wheel.FRONT_RIGHT
        val left = w == Wheel.FRONT_LEFT || w == Wheel.REAR_LEFT
        TyreShape(if (front) 0f else WHEELBASE, if (left) -0.79f else 0.62f, 0.17f, 0.29f, least = 9f) { s, t, up ->
            pixel(s.toDouble(), t.toDouble(), up.toDouble()).let { floatArrayOf(it.first, it.second) }
        }
    }

    /** Around the roof of an Ayla: left, top, right, bottom in design pixels. */
    val roof = listOf(0.95, 2.85).flatMap { tail -> listOf(-0.56, 0.56).map { pixel(tail, it, 1.48) } }.let { p ->
        floatArrayOf(p.minOf { it.first }, p.minOf { it.second }, p.maxOf { it.first }, p.maxOf { it.second })
    }

    /** Whether this tyre is behind the roof. */
    fun underRoof(w: Wheel) = tyres[w.ordinal].run { x > roof[0] && x < roof[2] && y > roof[1] && y < roof[3] }

    companion object {
        private const val DISTANCE = 10.5
        private const val NEAR = 3.0
        private const val FAR = 40.0
        private const val POOL = 5.2

        /** Of an Ayla, in metres from its middle. */
        private const val FRONT_AXLE = 1.08
        private const val WHEELBASE = 2.45f

        /** From behind, while going ahead. */
        val AHEAD = ParkView(198.0, 33.0, 0.1, 0.5, 2078.0, 1176.0, 359.0, floatArrayOf(1.5f, 3.5f, 1.5f, 3.5f))

        // in reverse more of what is behind the car
        val FROM_FRONT = ParkView(-14.0, 50.0, -0.95, 0.3, 1786.0, 1195.0, 457.0, floatArrayOf(2.3f, 5.4f, 1.5f, 3.5f))
        val FROM_BEHIND = ParkView(189.0, 54.0, -1.05, 0.3, 1786.0, 1182.0, 457.0, floatArrayOf(1.5f, 3.5f, 2.3f, 5.4f))
    }
}

/**
 * The car among what its cameras see, in a dark studio; 360 Viewer draws both. [reverse]: where from in reverse gear.
 * [inset]: place of the rear camera then, in design pixels from the corner of the screen: left, top, width, height.
 */
data class Parking(val reverse: ParkView, val paint: List<Float>, val plate: String, val inset: List<Float>) {
    fun shot(vp: Viewport, w: Int, h: Int): CameraShot {
        val (l, t, wide, high) = inset
        fun x(v: Float) = v / vp.dw * w
        fun y(v: Float) = v / vp.dh * h
        // whole pixels, none of them outside
        val left = ceil(x(l)).toInt()
        val top = ceil(y(t)).toInt()
        return CameraShot(
            ParkView.AHEAD.matrix(vp), ParkView.AHEAD.fade, CameraShot(reverse.matrix(vp), reverse.fade), this,
            intArrayOf(left, top, x(l + wide).toInt() - left, y(t + high).toInt() - top),
        )
    }
}

/** What 360 Viewer is asked for: how the road is seen, and for a [Parking] also how in reverse. */
class CameraShot(
    val camera: FloatArray, val fade: FloatArray? = null, val reverse: CameraShot? = null, val parking: Parking? = null, val inset: IntArray? = null,
)
