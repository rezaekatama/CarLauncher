package com.ekatama.carlauncher

import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

private fun JSONArray.floats() = FloatArray(length()) { getDouble(it).toFloat() }

/**
 * A colour the car was sold in. [rgb] is the paint in the middle of the door, null for the colour the picture has already.
 * [curve]: below 1 for paint that looks the same from every side, above 1 for metallic. [shine]: how much of the sky it mirrors.
 * [mirror]: how strongly the moving surroundings show on it; hardly on white.
 */
class Colour(
    val key: String, val name: String, private val rgb: FloatArray?, private val curve: Float, private val shine: Float, val mirror: Float,
) {
    val original get() = rgb == null

    /** For the dot next to its name. */
    val sample: Int = (rgb ?: ORANGE).let { c -> 0xFF shl 24 or (byte(c[0]) shl 16) or (byte(c[1]) shl 8) or byte(c[2]) }

    private val lit = FloatArray(STEPS + 1) { i ->
        val d = i * RANGE / STEPS
        d + (d.pow(curve) - d) * min(d / 0.45f, 1f)
    }

    /** One pixel of orange paint in this colour: the white mirrored in it stays, what is left tells how brightly it is lit. */
    fun paint(argb: Int): Int {
        val c = rgb ?: return argb
        val r = (argb shr 16 and 255) / 255f
        val g = (argb shr 8 and 255) / 255f
        val b = (argb and 255) / 255f
        val s = max((b - 0.13f * r) / 0.87f, 0f)
        val d = max(((r - s) * 0.62f + (g - s) * 0.9f) / 0.62f, 0f) + 0.45f * s
        val l = lit[min((d * STEPS / RANGE + 0.5f).toInt(), STEPS)]
        return argb and (0xFF shl 24) or (byte(soft(l * c[0] + s * shine)) shl 16) or
            (byte(soft(l * c[1] + s * shine)) shl 8) or byte(soft(l * c[2] + s * shine))
    }

    /** Paints [car] where [mask], a picture of half its size, is white. */
    fun paint(car: Bitmap, mask: Bitmap) {
        if (original) return
        val w = car.width
        val mw = mask.width
        val row = IntArray(w)
        val upper = IntArray(mw)
        val lower = IntArray(mw)
        for (y in 0 until car.height) {
            val my = (y + 0.5f) * mask.height / car.height - 0.5f
            val y0 = max(my.toInt(), 0)
            val fy = (my - y0).coerceIn(0f, 1f)
            mask.getPixels(upper, 0, mw, 0, y0, mw, 1)
            mask.getPixels(lower, 0, mw, 0, min(y0 + 1, mask.height - 1), mw, 1)
            car.getPixels(row, 0, w, 0, y, w, 1)
            var changed = false
            for (x in 0 until w) {
                val old = row[x]
                if (old ushr 24 == 0) continue
                val mx = (x + 0.5f) * mw / w - 0.5f
                val x0 = max(mx.toInt(), 0)
                val x1 = min(x0 + 1, mw - 1)
                val a = upper[x0] and 255
                val b = upper[x1] and 255
                val c = lower[x0] and 255
                val d = lower[x1] and 255
                if (a or b or c or d == 0) continue
                val fx = (mx - x0).coerceIn(0f, 1f)
                val top = a + (b - a) * fx
                val m = (top + (c + (d - c) * fx - top) * fy) / 255f
                row[x] = blend(old, paint(old), m)
                changed = true
            }
            if (changed) car.setPixels(row, 0, w, 0, y, w, 1)
        }
    }

    private companion object {
        const val STEPS = 512
        const val RANGE = 2.5f
        val ORANGE = floatArrayOf(0.86f, 0.34f, 0.08f)

        fun byte(v: Float) = (v * 255f + 0.5f).toInt().coerceIn(0, 255)

        /** Bright parts run into white slowly instead of all at once. */
        fun soft(v: Float) = if (v <= 0.75f) v else 0.75f + 0.25f * (1f - exp((0.75f - v) * 4f))

        fun blend(a: Int, b: Int, m: Float): Int {
            fun mix(shift: Int): Int {
                val p = a shr shift and 255
                return (p + ((b shr shift and 255) - p) * m + 0.5f).toInt() shl shift
            }
            return a and (0xFF shl 24) or mix(16) or mix(8) or mix(0)
        }
    }
}

/** A car that can stand on the road. Places are in an 1800x1119 picture of it. */
class Car(json: JSONObject) {
    val key: String = json.getString("key")
    val name: String = json.getString("name")
    val picture = "car_$key.webp"
    val mask = "paint_$key.png"
    val gloss: String = json.getString("gloss")
    val rim: String = json.getString("rim")

    /** The corners of its number plate, from the top left around. */
    val plate = json.getJSONArray("plate").floats()

    /** Where its lamps shine: x, y, how far, how brightly. */
    val headlights = json.getJSONArray("headlights").let { a -> List(a.length()) { a.getJSONArray(it).floats() } }

    /** The small ones that are always on: x, y, how far. None on many cars. */
    val daylights = json.getJSONArray("daylights").let { a -> List(a.length()) { a.getJSONArray(it).floats() } }

    /** The colours it was sold in; the first is the one it starts with. */
    val colours: List<Colour> = json.getJSONArray("colours").let { a ->
        List(a.length()) { i ->
            val c = a.getJSONObject(i)
            Colour(
                c.getString("key"), c.getString("name"), c.optJSONArray("rgb")?.floats(),
                c.optDouble("curve", 1.0).toFloat(), c.optDouble("shine", 1.0).toFloat(),
                c.optDouble("mirror", 1.0).toFloat(),
            )
        }
    }

    fun colour(key: String?) = colours.firstOrNull { it.key == key } ?: colours[0]
}

/** assets/cars.json; the pictures are made by tools/cars. */
class Cars(json: JSONArray) {
    val all: List<Car> = List(json.length()) { Car(json.getJSONObject(it)) }

    operator fun get(key: String?): Car = all.firstOrNull { it.key == key } ?: all[0]
}

/** The car as the user wants to see it. */
data class Dress(val car: Car, val colour: Colour, val plate: String)
