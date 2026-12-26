package com.ekatama.carlauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.nio.IntBuffer
import java.nio.ShortBuffer
import kotlin.math.abs
import kotlin.math.ceil

/** A picture as Android keeps it in memory: red in the lowest byte, alpha in the highest and multiplied in already. */
class Pixels(val w: Int, val h: Int) {
    val at = IntArray(w * h)

    fun bitmap(opaque: Boolean = false): Bitmap {
        if (opaque) for (i in at.indices) at[i] = at[i] or (0xFF shl 24)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(IntBuffer.wrap(at)) }
    }

    /** Half the memory, for what has no alpha. */
    fun bitmap565(): Bitmap {
        val s = ShortArray(at.size) { i -> at[i].let { (it and 0xF8 shl 8) or (it ushr 5 and 0x7E0) or (it ushr 19 and 0x1F) }.toShort() }
        return Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565).apply { copyPixelsFromBuffer(ShortBuffer.wrap(s)) }
    }
}

private const val TWO = 0x00FF00FF   // two of the four channels, with room to calculate next to each

/** All channels times [f] / 256. */
private fun scaled(p: Int, f: Int) = ((p and TWO) * f ushr 8 and TWO) or ((p ushr 8 and TWO) * f and TWO.inv())

private fun mixed(p: Int, q: Int, f: Int) =
    ((p and TWO) * (256 - f) + (q and TWO) * f ushr 8 and TWO) or ((p ushr 8 and TWO) * (256 - f) + (q ushr 8 and TWO) * f and TWO.inv())

/** Per channel, and full is full. */
private fun added(p: Int, q: Int): Int {
    val a = (p and TWO) + (q and TWO)
    val b = (p ushr 8 and TWO) + (q ushr 8 and TWO)
    val overA = a and 0x01000100
    val overB = b and 0x01000100
    return ((a or overA - (overA ushr 8)) and TWO) or ((b or overB - (overB ushr 8)) and TWO shl 8)
}

/**
 * Puts one building, at [sx], [sy] in the pictures [day] and [lights], into the rows [a] and [b]. It hides the lights of what
 * is behind it and then adds its own. A Canvas takes twenty times as long for this, and the screen stays empty until it is done.
 */
fun stamp(
    day: Pixels, lights: Pixels, sx: Int, sy: Int, sw: Int, sh: Int,
    a: Pixels, b: Pixels, left: Float, top: Float, size: Float, flip: Boolean, alpha: Int,
) {
    val step = (65536 / size).toInt()
    val x0 = ceil(left - 0.5f).toInt().coerceAtLeast(0)
    val x1 = ceil(left + sw * size - 0.5f).toInt().coerceAtMost(a.w)
    val y0 = ceil(top - 0.5f).toInt().coerceAtLeast(0)
    val y1 = ceil(top + sh * size - 0.5f).toInt().coerceAtMost(a.h)
    val much = alpha + (alpha ushr 7)
    val endU = sw - 1 shl 16
    val endV = sh - 1 shl 16
    for (y in y0 until y1) {
        val v = (((y + 0.5f - top) / size - 0.5f) * 65536).toInt().coerceIn(0, endV)
        val r0 = (sy + (v ushr 16)) * day.w + sx
        val r1 = if (v < endV) r0 + day.w else r0
        val fv = v ushr 8 and 0xFF
        var along = (((x0 + 0.5f - left) / size - 0.5f) * 65536).toInt()
        var i = y * a.w + x0
        for (x in x0 until x1) {
            val u = (if (flip) endU - along else along).coerceIn(0, endU)
            along += step
            val c0 = u ushr 16
            val c1 = if (u < endU) c0 + 1 else c0
            val fu = u ushr 8 and 0xFF
            var p = mixed(mixed(day.at[r0 + c0], day.at[r0 + c1], fu), mixed(day.at[r1 + c0], day.at[r1 + c1], fu), fv)
            var l = mixed(mixed(lights.at[r0 + c0], lights.at[r0 + c1], fu), mixed(lights.at[r1 + c0], lights.at[r1 + c1], fu), fv)
            if (much < 256) {
                p = scaled(p, much)
                l = scaled(l, much)
            }
            val cover = p ushr 24
            if (cover > 0) {
                val rest = 256 - cover - (cover ushr 7)
                a.at[i] = added(p, scaled(a.at[i], rest))
                b.at[i] = scaled(b.at[i], rest)
            }
            if (l and 0xFFFFFF != 0) b.at[i] = added(b.at[i], l)
            i++
        }
    }
}

/** Draws the skyline of a [City] out of the pictures in assets/tex/city.webp. tools/cities makes all of these files. */
class Skyline(private val context: Context, private val sprites: JSONArray) {

    /** One row of buildings by day, and its lights at night on black. */
    class Row(val day: Bitmap, val lights: Bitmap)

    /** The skyline and what stands near the road. [small]: spend less memory on the lights. */
    fun draw(city: City, small: Boolean): List<Row> {
        val plan = context.assets.open("cities/${city.key}.json").bufferedReader().use { JSONObject(it.readText()) }
        val day = picture("city.webp")
        val lights = picture("city_lights.webp")
        val pale = plan.getJSONArray("pale")
        val far = row(FAR_W, listOf(pale to PALE, plan.getJSONArray("far") to 255), day, lights, small)
        val near = row(NEAR_W, listOf(plan.getJSONArray("near") to 255), day, lights, small)
        return listOf(far, near)
    }

    private fun picture(name: String): Pixels = context.assets.open("tex/$name").use {
        val b = BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inScaled = false })!!
        Pixels(b.width, b.height).apply {
            b.copyPixelsToBuffer(IntBuffer.wrap(at))
            b.recycle()
        }
    }

    private fun row(width: Int, plans: List<Pair<JSONArray, Int>>, day: Pixels, lights: Pixels, small: Boolean): Row {
        val a = Pixels(width, HEIGHT)
        val b = Pixels(width, HEIGHT)
        for ((plan, alpha) in plans) {
            for (i in 0 until plan.length()) {
                val item = plan.getJSONArray(i)
                val s = sprites.getJSONArray(item.getInt(0))
                val size = abs(item.getInt(3)) / 100f
                val w = s.getInt(2) * size
                // the row repeats: what sticks out on one side comes in on the other
                for (x in listOf(item.getInt(1) - width, item.getInt(1), item.getInt(1) + width)) {
                    if (x + w / 2 < 0 || x - w / 2 > width) continue
                    stamp(
                        day, lights, s.getInt(0), s.getInt(1), s.getInt(2), s.getInt(3),
                        a, b, x - w / 2, HEIGHT - item.getInt(2) - s.getInt(3) * size, size, item.getInt(3) < 0, alpha,
                    )
                }
            }
        }
        return Row(a.bitmap(), if (small) b.bitmap565() else b.bitmap(opaque = true))
    }

    companion object {
        const val FAR_W = 2048
        const val NEAR_W = 4096
        const val HEIGHT = 256
        private const val PALE = 184   // the furthest towers let some of the sky through
    }
}
