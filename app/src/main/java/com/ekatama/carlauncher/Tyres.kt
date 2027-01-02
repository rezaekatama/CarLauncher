package com.ekatama.carlauncher

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

const val KPA_PER_PSI = 6.894757f

/** The tyres, in the order they are kept everywhere. [code] is what the USB receiver calls them. */
enum class Wheel(val code: Int, val label: Int) {
    FRONT_LEFT(0x00, R.string.t_fl),
    FRONT_RIGHT(0x01, R.string.t_fr),
    REAR_LEFT(0x10, R.string.t_rl),
    REAR_RIGHT(0x11, R.string.t_rr);

    companion object {
        fun of(code: Int) = entries.firstOrNull { it.code == code }
    }
}

/** What a sensor said last. Without a signal the numbers mean nothing. */
data class Tyre(
    val kPa: Float,
    val celsius: Int,
    val noSignal: Boolean = false,
    val leaking: Boolean = false,
    val weakBattery: Boolean = false,
) {
    val psi get() = (kPa / KPA_PER_PSI).roundToInt()
}

enum class Alert { NONE, LOW, SEVERE }

/** Compares a tyre with the limit. Once raised, an alert needs a bit more air to go away, or it would flicker on the edge. */
fun alertFor(tyre: Tyre?, limitPsi: Int, before: Alert = Alert.NONE): Alert {
    if (tyre == null || tyre.noSignal) return Alert.NONE
    val limit = limitPsi * KPA_PER_PSI
    val slack = 1.2f * KPA_PER_PSI
    fun below(edge: Float, raised: Boolean) = tyre.kPa < edge + if (raised) slack else 0f
    return when {
        tyre.leaking || below(limit * 0.75f, before == Alert.SEVERE) -> Alert.SEVERE
        below(limit, before != Alert.NONE) -> Alert.LOW
        else -> Alert.NONE
    }
}

/** How bright a warning is [clock] seconds on, 0..1. The severe one is quicker. */
fun blink(clock: Double, alert: Alert): Float {
    val p = 0.5 - 0.5 * cos(clock * 2 * PI * if (alert == Alert.SEVERE) 1.8 else 1.0)
    return (p * p * (3 - 2 * p)).toFloat()
}

/** Invented tyres, one digit per wheel: 0 fine, 1 low, 2 leaking. */
class DemoTyres(saved: String?) {
    val levels = IntArray(4) { i -> saved?.getOrNull(i)?.digitToIntOrNull()?.takeIf { it < 3 } ?: DEFAULT[i] }

    fun next(w: Wheel): String {
        levels[w.ordinal] = (levels[w.ordinal] + 1) % 3
        return levels.joinToString("")
    }

    fun tyre(w: Wheel, limitPsi: Int): Tyre = when (levels[w.ordinal]) {
        0 -> Tyre((limitPsi + 4) * KPA_PER_PSI, 31)
        1 -> Tyre((limitPsi - 4) * KPA_PER_PSI, 33)
        else -> Tyre(limitPsi * 0.5f * KPA_PER_PSI, 38, leaking = true)
    }

    private companion object {
        val DEFAULT = intArrayOf(1, 0, 0, 1)   // one that shows and one that is hidden behind the car
    }
}

/**
 * Where a tyre is in the picture, worked out with the camera of world.vert or another one, [at], so the hidden ones are in
 * their true place.
 * A design pixel p is on the side facing the camera where |inverse * (p - centre)| < 1; the tread goes on along [sweep].
 * The side never gets narrower than [least] design pixels on either side of its middle, as from straight behind the car.
 */
class TyreShape(s: Float, t: Float, width: Float, radius: Float, least: Float = 0f, at: (Float, Float, Float) -> FloatArray = Companion::project) {
    val x: Float
    val y: Float
    val inverse: FloatArray
    val sweep: FloatArray

    /** The area to draw: x, y, w, h. */
    val area: FloatArray

    init {
        val c = at(s, t, radius)
        x = c[0]
        y = c[1]
        val a = at(s + radius / 2, t, radius)
        val b = at(s - radius / 2, t, radius)
        val up = at(s, t, 2 * radius)
        val down = at(s, t, 0f)
        val ax = a[0] - b[0]
        val ay = a[1] - b[1]
        val bx = (down[0] - up[0]) / 2
        val by = (down[1] - up[1]) / 2
        val xx = ax * ax + bx * bx + least * least
        val yy = ay * ay + by * by + least * least
        inverse = if (least == 0f) inverted(ax, bx, ay, by) else {
            // the same ellipse, a little wider, without a turn of the disc
            val xy = ax * ay + bx * by
            val det = sqrt(xx * yy - xy * xy)
            val n = sqrt(xx + yy + 2 * det)
            inverted((xx + det) / n, xy / n, xy / n, (yy + det) / n)
        }
        val inner = at(s, t + width, radius)
        val dx = inner[0] - x
        val dy = inner[1] - y
        sweep = floatArrayOf(inverse[0] * dx + inverse[1] * dy, inverse[2] * dx + inverse[3] * dy)
        val w = sqrt(xx).let { max(1.8f * it, it + GLOW) }
        val h = sqrt(yy).let { max(1.8f * it, it + GLOW) }
        area = floatArrayOf(x + min(dx, 0f) - w, y + min(dy, 0f) - h, 2 * w + abs(dx), 2 * h + abs(dy))
    }

    private fun inverted(a: Float, b: Float, c: Float, d: Float) = (a * d - b * c).let { floatArrayOf(d / it, -b / it, -c / it, a / it) }

    companion object {
        private const val GLOW = 45f         // design pixels
        private const val SEEN = 0.06f       // of the tread of a left tyre; the bumper covers the rest

        /** Same constants as world.vert: metres along the car, across it and up -> design pixels. */
        fun project(s: Float, t: Float, h: Float): FloatArray {
            val x = 0.627f + s * 0.650f - t * 0.760f
            val z = 4.140f + s * 0.760f + t * 0.650f
            return floatArrayOf(1004f + 1473f * x / z, 297f + 1473f * (1.006f - h) / z)
        }

        fun of(w: Wheel, car: Stance = Stance()) = when (w) {
            Wheel.FRONT_LEFT -> TyreShape(0f, car.outside, SEEN, car.radius)
            Wheel.FRONT_RIGHT -> TyreShape(0f, car.inside, car.tread, car.radius)
            Wheel.REAR_LEFT -> TyreShape(car.wheelbase, car.outside, SEEN, car.radius)
            Wheel.REAR_RIGHT -> TyreShape(car.wheelbase, car.inside, car.tread, car.radius)
        }
    }
}

/**
 * The language of the common USB tyre pressure receivers: 55 AA, the length of the whole frame, its contents, and the XOR
 * of everything before. A frame of 8 bytes is a tyre: which one, pressure in steps of 3.44 kPa, °C + 50, and flags.
 */
class TyreFrames(private val onTyre: (Wheel, Tyre) -> Unit) {
    private val buffer = ByteArray(256)
    private var size = 0

    /** Takes in what came from the receiver, in pieces of any length. True if a whole frame was in it. */
    fun feed(data: ByteArray, count: Int = data.size): Boolean {
        var found = false
        for (i in 0 until count) {
            if (size == buffer.size) drop(1)
            buffer[size++] = data[i]
            while (true) {
                val frame = take() ?: break
                found = true
                read(frame)
            }
        }
        return found
    }

    private fun drop(n: Int) {
        size -= n
        System.arraycopy(buffer, n, buffer, 0, size)
    }

    private fun at(i: Int) = buffer[i].toInt() and 0xFF

    /** The next whole frame. Skips one byte at a time over anything else, so a lost byte costs one frame only. */
    private fun take(): IntArray? {
        while (size >= 3) {
            val length = at(2)
            if (at(0) != 0x55 || at(1) != 0xAA || length !in 5..16) {
                drop(1)
                continue
            }
            if (size < length) return null
            var sum = 0
            for (i in 0 until length - 1) sum = sum xor at(i)
            if (sum != at(length - 1)) {
                drop(1)
                continue
            }
            return IntArray(length, ::at).also { drop(length) }
        }
        return null
    }

    private fun read(f: IntArray) {
        if (f.size != 8) return
        val wheel = Wheel.of(f[3]) ?: return   // the spare
        onTyre(wheel, Tyre(f[4] * 3.44f, f[5] - 50, noSignal = f[6] and 0xA0 != 0, leaking = f[6] and 0x08 != 0, weakBattery = f[6] and 0x10 != 0))
    }

    companion object {
        val HELLO = command(0x19)
        val RECEIVED = command(0x00)

        fun command(id: Int, value: Int = 0): ByteArray {
            val f = intArrayOf(0x55, 0xAA, 6, id, value)
            return (f + f.reduce { a, b -> a xor b }).map(Int::toByte).toByteArray()
        }
    }
}
