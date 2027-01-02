package com.ekatama.carlauncher

import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread
import kotlin.math.abs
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

    /** On a model that is lit by itself; the orange of the pictures is the one it was sold in. */
    val solid: List<Float> = rgb?.toList() ?: listOf(0.80f, 0.215f, 0.022f)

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

    /** The same as [paint] of one pixel, but looked up: a picture has a million of them and the launcher waits for it when it starts. */
    private inner class Table {
        private val c = rgb!!
        private val litBy = Array(3) { i -> IntArray(STEPS + 1) { (lit[it] * c[i] * FINE + 0.5f).toInt() } }
        private val red = litBy[0]
        private val green = litBy[1]
        private val blue = litBy[2]
        private val mirrored = IntArray((255 * 4708 shr 10) + 1) { (it * shine * FINE / WHOLE + 0.5f).toInt() }
        private val out = IntArray(((RANGE * 2 + 1) * FINE).toInt() * 2) { byte(soft(it / FINE.toFloat())) }

        fun paint(argb: Int): Int {
            val r = argb shr 16 and 255
            val b = argb and 255
            var s = (b * 4708 - r * 612) shr 10    // of WHOLE = 1020: 4 steps for each of the picture
            if (s < 0) s = 0
            val lamp = (r * 4 - s) * 1024 + ((argb shr 8 and 255) * 4 - s) * 1486
            var i = (((if (lamp > 0) lamp else 0) + s * 461) shr 10) * 823 + 2048 shr 12   // STEPS / (RANGE * WHOLE)
            if (i > STEPS) i = STEPS
            val m = mirrored[s]
            return argb and (0xFF shl 24) or (out[red[i] + m] shl 16) or (out[green[i] + m] shl 8) or out[blue[i] + m]
        }
    }

    /** Paints [car] where [mask], a picture of half its size, is white. */
    fun paint(car: Bitmap, mask: Bitmap) {
        if (original) return
        val table = Table()
        val hands = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
        val others = List(hands - 1) { n -> thread { paint(car, mask, table, car.height * n / hands, car.height * (n + 1) / hands) } }
        paint(car, mask, table, car.height * (hands - 1) / hands, car.height)
        others.forEach { it.join() }
    }

    private fun paint(car: Bitmap, mask: Bitmap, table: Table, from: Int, to: Int) {
        val w = car.width
        val mw = mask.width
        val row = IntArray(w)
        val upper = IntArray(mw)
        val lower = IntArray(mw)
        // where each pixel is in the mask, and how far on the way to the next one
        val left = IntArray(w) { max(((it + 0.5f) * mw / w - 0.5f).toInt(), 0) }
        val on = IntArray(w) { (((it + 0.5f) * mw / w - 0.5f - left[it]).coerceIn(0f, 1f) * 256).toInt() }
        for (y in from until to) {
            val my = (y + 0.5f) * mask.height / car.height - 0.5f
            val y0 = max(my.toInt(), 0)
            val fy = ((my - y0).coerceIn(0f, 1f) * 256).toInt()
            mask.getPixels(upper, 0, mw, 0, y0, mw, 1)
            mask.getPixels(lower, 0, mw, 0, min(y0 + 1, mask.height - 1), mw, 1)
            var first = 0
            while (first < mw && (upper[first] or lower[first]) and 255 == 0) first++
            if (first == mw) continue
            var last = mw - 1
            while ((upper[last] or lower[last]) and 255 == 0) last--
            car.getPixels(row, 0, w, 0, y, w, 1)
            for (x in max((first - 1) * w / mw, 0) until min((last + 2) * w / mw, w)) {
                val old = row[x]
                if (old ushr 24 == 0) continue
                val x0 = left[x]
                val x1 = if (x0 + 1 < mw) x0 + 1 else x0
                val a = upper[x0] and 255
                val b = upper[x1] and 255
                val c = lower[x0] and 255
                val d = lower[x1] and 255
                if (a or b or c or d == 0) continue
                if (a and b and c and d == 255) {
                    row[x] = table.paint(old)
                } else {
                    val fx = on[x]
                    val top = a * 256 + (b - a) * fx
                    row[x] = blend(old, table.paint(old), (top * 256 + (c * 256 + (d - c) * fx - top) * fy) / (255f * 65536f))
                }
            }
            car.setPixels(row, 0, w, 0, y, w, 1)
        }
    }

    /** For the test: how far the looked up colour of a pixel is from the exact one, in steps of 255. */
    internal fun error(argb: Int): Int {
        val a = paint(argb)
        val b = Table().paint(argb)
        return (0..16 step 8).maxOf { abs((a shr it and 255) - (b shr it and 255)) }
    }

    private companion object {
        const val STEPS = 512
        const val FINE = 1024
        const val WHOLE = 1020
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

/**
 * How a car stands on the road; without [json] like an Ayla. In metres as in world.vert: [wheelbase], [radius] of the tyres,
 * [outside] of the near tyres, [inside] of the far ones and the width of their [tread]. The Air ev is drawn a tenth smaller than it is, so only [rolls]
 * tells how far a turn of the wheel takes it.
 */
class Stance(json: JSONObject? = null) {
    private fun JSONObject?.metres(name: String, ayla: Float) = if (this == null) ayla else getDouble(name).toFloat()
    private fun JSONObject?.list(name: String, vararg ayla: Float) = this?.getJSONArray(name)?.floats() ?: ayla

    val wheelbase = json.metres("wheelbase", 2.455f)
    val radius = json.metres("radius", 0.29f)
    val rolls = json.metres("rolls", 0.2915f)   // 175/65 R14
    val outside = json.metres("outside", -0.045f)
    val inside = json.metres("inside", 1.375f)
    val tread = json.metres("tread", 0.16f)

    /** The line through the middle of the car, in metres across the road. */
    val middle get() = (outside + inside + tread) / 2

    /** The front and the rear wheel in the picture of 1800x1119: centre, half width and height, tilt. */
    val rims = json?.getJSONArray("rims")?.let { a -> List(a.length()) { a.getJSONArray(it).floats() } }
        ?: listOf(floatArrayOf(1050f, 848f, 77.4f, 144.9f, 0f), floatArrayOf(1671.5f, 696f, 35.5f, 102.5f, 0.03f))

    /** Where the shadow under it begins and ends along the road, and across it. */
    val shadow = json.list("shadow", -0.95f, 3.45f, 1.80f)

    /** For body.vert, in design pixels: face and tread of the front and the rear tyre, each as centre and half size. */
    val tyres = json.list("tyres", 1242f, 550.5f, 59f, 102f, 1202f, 620.5f, 47f, 30f, 1556f, 475.5f, 30f, 71f, 1534.5f, 523f, 37f, 25f)

    /** For body.vert: the edge of the car at the height of the horizon, on the left above and below it, and on the right. */
    val outline = json.list("outline", 905f, 795f, 1584f)
}

/** A car that can stand on the road. Places are in an 1800x1119 picture of it. */
class Car(json: JSONObject) {
    val key: String = json.getString("key")
    val name: String = json.getString("name")
    val picture = "car_$key.webp"
    val mask = "paint_$key.png"
    val tyres = "tread_$key.png"
    val gloss: String = json.getString("gloss")
    val rim: String = json.getString("rim")

    val stance = Stance(json.optJSONObject("stance"))

    /** 360 Viewer has a model of it, which can be seen from every side. */
    val solid = json.optBoolean("solid")

    /** It has the blue strip on its number plate. */
    val electric = json.optBoolean("electric")

    /** The corners of its number plate, from the top left around. */
    val plate = json.getJSONArray("plate").floats()

    /** Where its lamps shine: x, y, how far, how brightly. */
    val headlights = json.getJSONArray("headlights").let { a -> List(a.length()) { a.getJSONArray(it).floats() } }

    /** The small ones that are always on: x, y, how far, and how brightly if not fully. A bar is a row of them. None on many cars. */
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
data class Dress(val car: Car, val colour: Colour, val plate: String, val blueStrip: Boolean = false)
