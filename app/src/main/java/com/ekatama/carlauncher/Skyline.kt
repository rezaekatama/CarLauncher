package com.ekatama.carlauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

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
        day.recycle()
        lights.recycle()
        return listOf(far, near)
    }

    private fun picture(name: String): Bitmap = context.assets.open("tex/$name").use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inScaled = false })!!
    }

    private fun row(width: Int, plans: List<Pair<JSONArray, Int>>, day: Bitmap, lights: Bitmap, small: Boolean): Row {
        val a = Bitmap.createBitmap(width, HEIGHT, Bitmap.Config.ARGB_8888)
        val b = Bitmap.createBitmap(width, HEIGHT, if (small) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
        b.eraseColor(Color.BLACK)
        val onDay = Canvas(a)
        val onLights = Canvas(b)
        val plain = Paint(Paint.FILTER_BITMAP_FLAG)
        // a building hides the lights of what is behind it, then adds its own
        val shadow = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN) }
        val add = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
        val from = Rect()
        val to = RectF()
        for ((plan, alpha) in plans) {
            for (p in listOf(plain, shadow, add)) p.alpha = alpha
            for (i in 0 until plan.length()) {
                val item = plan.getJSONArray(i)
                val s = sprites.getJSONArray(item.getInt(0))
                from.set(s.getInt(0), s.getInt(1), s.getInt(0) + s.getInt(2), s.getInt(1) + s.getInt(3))
                val size = abs(item.getInt(3)) / 100f
                val w = s.getInt(2) * size
                val foot = HEIGHT - item.getInt(2).toFloat()
                to.set(-w / 2, foot - s.getInt(3) * size, w / 2, foot)
                // the row repeats: what sticks out on one side comes in on the other
                for (x in listOf(item.getInt(1) - width, item.getInt(1), item.getInt(1) + width)) {
                    if (x + w / 2 < 0 || x - w / 2 > width) continue
                    for (c in listOf(onDay, onLights)) {
                        c.save()
                        c.translate(x.toFloat(), 0f)
                        if (item.getInt(3) < 0) c.scale(-1f, 1f)
                    }
                    onDay.drawBitmap(day, from, to, plain)
                    onLights.drawBitmap(day, from, to, shadow)
                    onLights.drawBitmap(lights, from, to, add)
                    onDay.restore()
                    onLights.restore()
                }
            }
        }
        return Row(a, b)
    }

    companion object {
        const val FAR_W = 2048
        const val NEAR_W = 4096
        const val HEIGHT = 256
        private const val PALE = 184   // the furthest towers let some of the sky through
    }
}
