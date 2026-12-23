package com.ekatama.carlauncher

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** Five bars that dance while music plays. */
class EqualizerView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB3FFFFFF.toInt() }
    var playing = false
        set(v) {
            field = v
            invalidate()
        }

    /** Off in light mode: the bars keep one pose instead of redrawing all the time. */
    var animated = true
        set(v) {
            field = v
            invalidate()
        }

    override fun onDraw(c: Canvas) {
        val t = SystemClock.uptimeMillis() / 1000f
        val step = width / 5f
        for (i in 0 until 5) {
            val rest = REST[i]
            val k = if (playing) 0.30f + 0.65f * abs(sin(t * (2.1f + i * 0.53f) + i * 1.7f)) else rest
            val h = height * k
            c.drawRoundRect(i * step + step * 0.2f, height - h, i * step + step * 0.75f, height.toFloat(), step * 0.2f, step * 0.2f, paint)
        }
        if (playing && animated) postInvalidateDelayed(66)
    }

    private companion object {
        val REST = floatArrayOf(0.4f, 0.7f, 1f, 0.6f, 0.85f)
    }
}

/** Signal bars or Wi-Fi fan; [level] 0..4. */
class LevelView(context: Context, private val wifi: Boolean) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    var level = 0
        set(v) {
            field = v
            invalidate()
        }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (wifi) {
            fun fan(r: Float, color: Int) {
                box.set(w / 2 - r, h - r, w / 2 + r, h + r)
                paint.color = color
                c.drawArc(box, 225f, 90f, true, paint)
            }
            fan(h, DIM)
            if (level > 0) fan(h * (0.35f + 0.1625f * level), LIT)
        } else {
            val step = w / 5f
            for (i in 0 until 5) {
                paint.color = if (i <= level) LIT else DIM
                c.drawRoundRect(i * step + step * 0.14f, h * (0.76f - 0.19f * i), (i + 1) * step - step * 0.14f, h, step * 0.18f, step * 0.18f, paint)
            }
        }
    }

    private companion object {
        const val LIT = 0xFFFFFFFF.toInt()
        const val DIM = 0x55FFFFFF
    }
}

class DotsView(context: Context, private val count: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var position = 0f
        set(v) {
            field = v
            invalidate()
        }

    override fun onDraw(c: Canvas) {
        val gap = width / count.toFloat()
        for (i in 0 until count) {
            val on = (1f - abs(position - i)).coerceIn(0f, 1f)
            paint.color = 0xFFFFFF or ((0x66 + (0xFF - 0x66) * on).roundToInt() shl 24)
            c.drawCircle(gap * (i + 0.5f), height / 2f, height / 2f, paint)
        }
    }
}

/** Pages of dock shortcuts. The glass tiles stay put; only their contents slide. */
class DockPager(context: Context, private val onMove: (Float) -> Unit) : FrameLayout(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var velocity: VelocityTracker? = null
    private var downX = 0f
    private var startPos = 0f
    private var dragging = false
    private var settle: ValueAnimator? = null

    var position = 0f
        private set(v) {
            field = v
            for (i in 0 until childCount) {
                val d = i - v
                val page = getChildAt(i)
                page.translationX = d * width
                page.alpha = (1f - abs(d) * 1.4f).coerceIn(0f, 1f)
                page.visibility = if (abs(d) < 0.99f) VISIBLE else INVISIBLE
            }
            onMove(v)
        }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        if (changed) position = position
    }

    fun goTo(page: Int, animate: Boolean = true) {
        settle?.cancel()
        val to = page.coerceIn(0, childCount - 1).toFloat()
        if (!animate) {
            position = to
            return
        }
        settle = ValueAnimator.ofFloat(position, to).apply {
            duration = 260
            interpolator = DecelerateInterpolator()
            addUpdateListener { position = it.animatedValue as Float }
            start()
        }
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> begin(e)
            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(e)
                if (abs(e.x - downX) > slop) dragging = true
            }
        }
        return dragging
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        velocity?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> begin(e)
            MotionEvent.ACTION_MOVE -> {
                if (abs(e.x - downX) > slop) dragging = true
                if (dragging) position = (startPos - (e.x - downX) / width).coerceIn(-0.15f, childCount - 0.85f)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val vx = velocity?.run { computeCurrentVelocity(1000); xVelocity } ?: 0f
                velocity?.recycle()
                velocity = null
                if (dragging) {
                    // a short swipe is enough: nobody aims carefully while sitting in a car
                    val moved = e.x - downX
                    val turn = abs(moved) > width * 0.18f || abs(vx) > width * 0.4f
                    goTo(startPos.roundToInt() + if (!turn) 0 else if (moved < 0) 1 else -1)
                }
                dragging = false
            }
        }
        return true
    }

    private fun begin(e: MotionEvent) {
        settle?.cancel()
        downX = e.x
        startPos = position
        dragging = false
        velocity?.recycle()
        velocity = VelocityTracker.obtain().apply { addMovement(e) }
    }
}
