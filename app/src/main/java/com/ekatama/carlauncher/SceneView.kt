package com.ekatama.carlauncher

import android.content.Context
import android.opengl.GLSurfaceView
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay

class SceneView(context: Context) : GLSurfaceView(context) {
    private var level = 0
    private var slow = 0

    val renderer = SceneRenderer(context) { busy ->
        post { renderMode = if (busy) RENDERMODE_CONTINUOUSLY else RENDERMODE_WHEN_DIRTY }
    }

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(MsaaChooser)
        preserveEGLContextOnPause = true
        renderer.onSlow = { avg ->
            // two bad windows in a row, so a hiccup while another app starts does not count
            slow = if (avg > 0.026f) slow + 1 else 0
            if (slow >= 2) {
                slow = 0
                post(::lowerResolution)
            }
        }
        setRenderer(renderer)
    }

    /** Apply a change made on [renderer] even while the picture is standing still. */
    inline fun update(block: SceneRenderer.() -> Unit) {
        renderer.block()
        requestRender()
    }

    /** Weak head-unit GPUs: trade background sharpness for smooth motion. The UI on top stays at full resolution. */
    private fun lowerResolution() {
        if (level >= SCALES.lastIndex || width == 0) return
        level++
        val s = SCALES[level]
        holder.setFixedSize((width * s).toInt(), (height * s).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (level > 0) holder.setFixedSize((w * SCALES[level]).toInt(), (h * SCALES[level]).toInt())
    }

    private object MsaaChooser : EGLConfigChooser {
        override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
            for (samples in intArrayOf(4, 2, 0)) {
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

    private companion object {
        val SCALES = floatArrayOf(1f, 0.8f, 0.65f)
    }
}
