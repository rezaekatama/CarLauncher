package com.ekatama.carlauncher

import android.content.Context
import android.opengl.GLSurfaceView
import android.os.SystemClock
import android.view.Choreographer
import android.view.Surface
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Devices that start in light mode without measuring first: little memory or an old quad core. */
fun isWeak(lowRam: Boolean, totalMem: Long, cores: Int) = lowRam || totalMem < 2_500_000_000L || cores <= 4

/** How much smaller than the screen the background is drawn. [level] grows when the device cannot keep up. */
fun sceneScale(w: Int, h: Int, lite: Boolean, level: Int): Float {
    // 2K screens have four times the pixels of a 1024x600 one, on much the same GPU
    val cap = if (lite) sqrt(LITE_PIXELS / (w.toFloat() * h)) else 1f
    return min(1f, cap) * SCALES[level]
}

private val SCALES = floatArrayOf(1f, 0.8f, 0.65f)
private const val LITE_PIXELS = 1280f * 720f
private const val BOOT_MS = 120_000L
private const val SETTLE_MS = 8_000L

class SceneView(context: Context, dress: Dress, lite: Boolean) : GLSurfaceView(context) {
    private var level = 0
    private var slow = 0
    private var busy = true
    private var shown = false
    private var shownAt = 0L
    private var ticking = false

    /** Called when the full picture is too much for this device. */
    var onTooSlow: () -> Unit = {}

    /** Receives the surface for the camera picture, its size and what it is to show. */
    var onCameraSurface: (Surface, Int, Int, CameraShot) -> Unit = { _, _, _, _ -> }

    /** Camera pictures keep coming. */
    var cameraFlows = false
        private set(v) {
            if (field == v) return
            field = v
            onCameraFlow()
        }
    var onCameraFlow: () -> Unit = {}

    /** Last measured frame rate while moving, 0 until known. */
    var fps = 0
        private set
    var surfaceWidth = 0
        private set
    var surfaceHeight = 0
        private set

    val renderer = SceneRenderer(context, dress) { b ->
        post {
            busy = b
            pace()
        }
    }

    /** See [SceneRenderer.lite]. */
    var lite = lite
        set(v) {
            if (field == v) return
            field = v
            level = 0
            slow = 0
            fps = 0
            update { this.lite = v }
            resize(width, height)
            pace()
        }

    /** No camera picture for a second: draw once more, which brings the scenery back. */
    private val cameraGone = Runnable {
        requestRender()
        cameraFlows = false
    }

    init {
        renderer.lite = lite
        setEGLContextClientVersion(2)
        setEGLConfigChooser(MsaaChooser(if (lite) intArrayOf(2, 0) else intArrayOf(4, 2, 0)))
        preserveEGLContextOnPause = true
        renderer.onFrameTime = { avg -> post { judge(avg) } }
        renderer.onCameraSurface = { surface, w, h, shot -> post { onCameraSurface(surface, w, h, shot) } }
        renderer.onCameraFrame = {
            // the picture rests while the car is parked; in light mode the ticker draws it, or [pace] when that stops
            if (!ticking) requestRender()
            removeCallbacks(cameraGone)
            postDelayed(cameraGone, 1_100)
            cameraFlows = true
        }
        setRenderer(renderer)
        pace()
    }

    override fun onResume() {
        super.onResume()
        shown = true
        shownAt = SystemClock.elapsedRealtime()
        slow = 0
        pace()
    }

    override fun onPause() {
        shown = false
        pace()
        removeCallbacks(cameraGone)
        cameraFlows = false
        renderer.cameraWanted = false   // or a last frame would begin with it again
        queueEvent { renderer.dropCamera() }
        super.onPause()
    }

    /** Full speed, or in light mode every second screen refresh: half the work, and still even motion. */
    private fun pace() {
        renderMode = if (busy && !lite) RENDERMODE_CONTINUOUSLY else RENDERMODE_WHEN_DIRTY
        val tick = busy && lite && shown
        if (tick == ticking) return
        ticking = tick
        if (tick) Choreographer.getInstance().postFrameCallback(ticker) else Choreographer.getInstance().removeFrameCallback(ticker)
        if (!tick && shown) requestRender()
    }

    private val ticker: Choreographer.FrameCallback by lazy {
        Choreographer.FrameCallback {
            requestRender()
            // the first refresh after 20 ms is the second one at 60 Hz
            if (ticking) Choreographer.getInstance().postFrameCallbackDelayed(ticker, 20)
        }
    }

    private fun judge(avg: Float) {
        fps = (1 / avg).roundToInt()
        // everything is slow while the head unit boots or another app has just closed; that says nothing about the GPU
        val now = SystemClock.elapsedRealtime()
        if (now < BOOT_MS || now - shownAt < SETTLE_MS) return
        // three bad windows in a row, so a hiccup does not count either
        slow = if (avg > if (lite) 0.042f else 0.026f) slow + 1 else 0
        if (slow < 3) return
        slow = 0
        val before = lite
        // light mode saves far more than fewer pixels do, so that comes first (unless the user chose the full picture)
        if (!lite) onTooSlow()
        if (before == lite) lowerResolution()
    }

    /** Apply a change made on [renderer] even while the picture is standing still. */
    inline fun update(block: SceneRenderer.() -> Unit) {
        renderer.block()
        requestRender()
    }

    /** The head unit felt this, m/s² upwards. */
    fun jolt(v: Float) {
        renderer.jolt = v
        if (!busy && abs(v) > Suspension.DEAD) requestRender()   // parked: wake the picture up
    }

    /** Weak head-unit GPUs: trade background sharpness for smooth motion. The UI on top stays at full resolution. */
    private fun lowerResolution() {
        if (level >= SCALES.lastIndex) return
        level++
        resize(width, height)
    }

    private fun resize(w: Int, h: Int) {
        if (w == 0 || h == 0) return
        val s = sceneScale(w, h, lite, level)
        surfaceWidth = (w * s).toInt()
        surfaceHeight = (h * s).toInt()
        if (s == 1f) holder.setSizeFromLayout() else holder.setFixedSize(surfaceWidth, surfaceHeight)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        resize(w, h)
    }

    private class MsaaChooser(private val choices: IntArray) : EGLConfigChooser {
        override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
            for (samples in choices) {
                val spec = intArrayOf(
                    EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_RENDERABLE_TYPE, 4,
                    EGL10.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0, EGL10.EGL_SAMPLES, samples,
                    EGL10.EGL_NONE,
                )
                find(egl, display, spec)?.let { return it }
            }
            return find(egl, display, intArrayOf(EGL10.EGL_RENDERABLE_TYPE, 4, EGL10.EGL_NONE)) ?: error("No OpenGL ES 2 config")
        }

        private fun find(egl: EGL10, display: EGLDisplay, spec: IntArray): EGLConfig? {
            val out = arrayOfNulls<EGLConfig>(1)
            val n = IntArray(1)
            return if (egl.eglChooseConfig(display, spec, out, 1, n) && n[0] > 0) out[0] else null
        }
    }
}
