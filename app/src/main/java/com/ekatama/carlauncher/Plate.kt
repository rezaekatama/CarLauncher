package com.ekatama.carlauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.min

const val PLATE = "B 2708 FMN"
private const val PLATE_MAX = 11

/** What the user typed as it stands on a plate: "b2708fmn" becomes "B 2708 FMN". Empty gives the car its own plate back. */
fun plateText(typed: String?): String {
    val s = typed.orEmpty().uppercase().map { if (it in 'A'..'Z' || it in '0'..'9') it else ' ' }.joinToString("")
        .trim().replace(Regex(" +"), " ")
    if (s.isEmpty()) return PLATE
    val parts = Regex("([A-Z]{1,2}) ?([0-9]{1,4}) ?([A-Z]{0,3})").matchEntire(s)
    return parts?.groupValues?.drop(1)?.filter { it.isNotEmpty() }?.joinToString(" ") ?: s.take(PLATE_MAX).trim()
}

/** Draws the number plate, white with black letters, over the one in the photo of the car. */
internal object Plate {
    // the plate lying flat, and where its corners are in the 1800x1119 photo
    private const val W = 1380f
    private const val H = 640f
    private val CORNERS = floatArrayOf(212f, 643f, 446f, 665f, 447f, 775f, 216f, 751f)

    fun draw(context: Context, car: Bitmap, text: String) {
        val to = FloatArray(8) { CORNERS[it] * if (it % 2 == 0) car.width / 1800f else car.height / 1119f }
        val place = Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, W, 0f, W, H, 0f, H), 0, to, 0, 4) }
        val canvas = Canvas(car)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        // paths are moved into place before they are drawn, which keeps their edges smooth
        fun fill(path: Path, color: Int) {
            path.transform(place)
            paint.color = color
            canvas.drawPath(path, paint)
        }
        fun board(inset: Float, radius: Float) = Path().apply {
            addRoundRect(RectF(inset, inset, W - inset, H - inset), radius, radius, Path.Direction.CW)
        }
        paint.shader = LinearGradient(0f, to[1], 0f, to[7], Color.rgb(246, 246, 243), Color.rgb(206, 207, 208), Shader.TileMode.CLAMP)
        fill(board(6f, 44f), Color.WHITE)
        paint.shader = null
        fill(board(32f, 34f).apply { fillType = Path.FillType.EVEN_ODD; addPath(board(43f, 26f)) }, INK)

        val type = Paint().apply {
            typeface = Typeface.createFromAsset(context.assets, "font/BarlowCondensed-SemiBold.ttf")
            textSize = 400f
        }
        val letters = Path()
        type.getTextPath(text, 0, text.length, 0f, 0f, letters)
        // letters are as high as a real plate's, and narrower when there are many
        val b = RectF().also { letters.computeBounds(it, true) }
        if (b.isEmpty) return
        val cap = Path().also { type.getTextPath("H", 0, 1, 0f, 0f, it) }.let { p -> RectF().also { p.computeBounds(it, true) }.height() }
        val sy = 370f / cap
        val sx = min(sy * 1.15f, 1190f / b.width())
        letters.transform(Matrix().apply {
            setTranslate(-b.centerX(), 0f)
            postScale(sx, sy)
            postTranslate(W / 2, 505f)
        })
        fill(letters, INK)
        for (x in floatArrayOf(300f, 1080f)) fill(Path().apply { addCircle(x, 562f, 13f, Path.Direction.CW) }, Color.rgb(120, 120, 122))
    }

    private val INK = Color.rgb(20, 20, 22)
}
