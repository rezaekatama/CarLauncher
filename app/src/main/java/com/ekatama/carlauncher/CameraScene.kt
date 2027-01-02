package com.ekatama.carlauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES
import android.opengl.GLES20.*
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min
import kotlin.math.sqrt

/** What 360 Viewer says about its picture, and the line about it in the settings. */
enum class CameraState(val code: Int, val text: Int) {
    LIVE(1, R.string.camera_live),
    STARTING(2, R.string.camera_starting),
    PAUSED(3, R.string.camera_paused),
    NO_CAMERA(4, R.string.camera_none),
    NOT_ALLOWED(5, R.string.camera_not_allowed),
    INVALID(6, R.string.camera_invalid);

    companion object {
        fun of(code: Int) = entries.firstOrNull { it.code == code }
    }
}

/**
 * The camera of world.vert as a matrix, column by column: from metres on the road (along the car towards its tail, across
 * it, up) to clip coordinates. Change it together with the numbers in world.vert.
 */
fun cameraMatrix(vp: Viewport): FloatArray {
    val x = floatArrayOf(0.650f, -0.760f, 0f, 0.627f)
    val z = floatArrayOf(0.760f, 0.650f, 0f, 4.140f)
    val down = floatArrayOf(0f, 0f, -1f, 1.006f)
    val sx = 2f / vp.dw
    val sy = -2f / vp.dh
    val ox = -1f + 2f * vp.offX / vp.dw
    val oy = 1f - 2f * vp.offY / vp.dh
    return FloatArray(16) { i ->
        val c = i / 4
        when (i % 4) {
            0 -> (1004f * z[c] + 1473f * x[c]) * sx + ox * z[c]
            1 -> (297f * z[c] + 1473f * down[c]) * sy + oy * z[c]
            2 -> z[c] - if (c == 3) 1f else 0f
            else -> z[c]
        }
    }
}

/** How large the camera picture is made for a screen of [w] x [h]: the same shape, and no more than about 1280x720. */
fun cameraSize(w: Int, h: Int): Pair<Int, Int> {
    val s = min(1f, sqrt(1280f * 720f / (w.toFloat() * h)))
    return (w * s).toInt().coerceIn(16, 4096) to (h * s).toInt().coerceIn(16, 4096)
}

/**
 * The surroundings of the car from its 360 degree cameras. The app 360 Viewer holds the cameras and draws the road around
 * the car, without the car, onto a surface of the launcher; docs/LATAR_LAUNCHER.md in its repository describes the
 * messages. Main thread only.
 */
class CameraScene(private val context: Context, private val onState: (CameraState?) -> Unit, private val onCar: () -> Unit) {
    private class Canvas(val surface: Surface, val w: Int, val h: Int, val shot: CameraShot)

    private var canvas: Canvas? = null
    private var service: Messenger? = null
    private var bound = false
    private var running = false

    /** Null while nothing is asked for, or no answer has come yet. */
    var state: CameraState? = null
        private set

    /** What 360 Viewer last said about the car: whether it is in reverse gear, and whether its pictures are only a demo. */
    var reversing = false
        private set
    var demo = false
        private set

    /** Knows about reverse gear and can draw a [Parking]. */
    var knowsParking = false
        private set

    /** 0 = not interested in the car, 1 = in what it does, 2 = and shows itself what is behind it in reverse gear. */
    private var watching = 0
    private var called = false

    /** Of the car in front of the picture: the road has to fit its wheels. */
    var stance = Stance()
        set(v) {
            if (field === v) return
            field = v
            send()
        }

    private val main = Handler(Looper.getMainLooper())
    private val again = Runnable { if (running || watching > 0) bind() }
    private val answers = Messenger(Handler(Looper.getMainLooper()) { m ->
        // one that was on its way when the picture was stopped means nothing any more
        val s = CameraState.of(m.arg1)
        if (m.what == STATE && (running || watching > 0 && s == CameraState.NOT_ALLOWED)) tell(s)
        if (m.what == CAR && watching > 0) car(m.arg1, m.arg2 >= PARKING_VERSION)
        true
    })

    /** The package that offers the picture, null if 360 Viewer is not there or too old. */
    private val provider get() = PACKAGES.firstOrNull { context.packageManager.resolveService(Intent(ACTION).setPackage(it), 0) != null }
    val found get() = provider != null

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            service = Messenger(binder)
            if (watching > 0) watch()
            send()
        }

        // it has crashed; Android starts it again and connects anew
        override fun onServiceDisconnected(name: ComponentName) {
            service = null
            tell(null)
            car(0, false)
        }

        // it has been updated; this connection will not come back
        override fun onBindingDied(name: ComponentName) {
            unbind()
            tell(null)
            car(0, false)
            main.postDelayed(again, 2_000)
        }
    }

    /** Where to draw, as soon as the renderer has made it. */
    fun draw(surface: Surface, w: Int, h: Int, shot: CameraShot) {
        canvas = Canvas(surface, w, h, shot)
        send()
    }

    /** On screen. With [again] also when it was asked for already, after a camera that could not be had. */
    fun start(again: Boolean = false) {
        if (running && !again) return
        running = true
        if (bound) send() else bind()
    }

    /** Gives the cameras back. The surface has to last until after this. */
    fun stop() {
        main.removeCallbacks(again)
        if (running) post(Message.obtain(null, STOP))
        running = false
        canvas = null
        tell(null)
    }

    /**
     * Asks to be told about reverse gear. With [showsReverse], 360 Viewer does not come up in reverse gear unless its picture
     * fails to appear here, so this is only for while the launcher is in full view. With [callMe] it brings the launcher to the front in reverse gear,
     * also later, when the launcher has long gone.
     */
    fun watch(on: Boolean, showsReverse: Boolean, callMe: Boolean) {
        val next = if (!on) 0 else if (showsReverse) 2 else 1
        if (next == watching && callMe == called) return
        watching = next
        called = callMe
        if (!on) car(0, knowsParking)
        if (bound) watch() else if (on) bind()
    }

    private fun watch() = post(Message.obtain(null, WATCH, min(watching, 1), (if (watching == 2) 1 else 0) or (if (called) 2 else 0)).apply { replyTo = answers })

    private fun car(what: Int, parking: Boolean) {
        val reverse = what and 1 != 0
        demo = what and 2 != 0
        if (reverse == reversing && parking == knowsParking) return
        reversing = reverse
        knowsParking = parking
        onCar()
    }

    fun close() {
        watch(false, false, called)
        stop()
        unbind()
    }

    private fun bind() {
        if (bound) return
        val intent = Intent(ACTION).setPackage(provider ?: return)
        // without the flag, Android 10 and later may keep the camera from an app that is not on screen itself
        val flags = Context.BIND_AUTO_CREATE or if (Build.VERSION.SDK_INT >= 29) Context.BIND_INCLUDE_CAPABILITIES else 0
        val ok = try {
            context.bindService(intent, connection, flags)
        } catch (e: SecurityException) {
            Log.w(TAG, "360 Viewer cannot be reached", e)
            false
        }
        bound = true
        if (!ok) unbind()   // Android wants that even after a failure
    }

    private fun unbind() {
        if (!bound) return
        bound = false
        service = null
        runCatching { context.unbindService(connection) }
    }

    private fun send() {
        val c = canvas ?: return
        if (!running || !c.surface.isValid) return
        post(Message.obtain(null, START).apply {
            replyTo = answers
            data = Bundle().apply {
                putParcelable("surface", c.surface)
                putInt("width", c.w)
                putInt("height", c.h)
                putFloatArray("camera", c.shot.camera)
                c.shot.fade?.let { putFloatArray("fade", it) }
                val parking = c.shot.parking
                if (parking == null) {
                    putFloat("middle", stance.middle)
                    putFloat("wheelbase", stance.wheelbase)
                } else {
                    putBundle("reverse", Bundle().apply {
                        putFloatArray("camera", c.shot.reverse?.camera)
                        putFloatArray("fade", c.shot.reverse?.fade)
                    })
                    putFloatArray("paint", parking.paint.toFloatArray())
                    putString("plate", parking.plate)
                    putIntArray("inset", c.shot.inset)
                }
            }
        })
    }

    private fun post(m: Message) {
        try {
            service?.send(m)
        } catch (e: RemoteException) {
            Log.w(TAG, "360 Viewer has gone", e)   // onServiceDisconnected follows
        }
    }

    private fun tell(s: CameraState?) {
        if (s == state) return
        state = s
        if (s == CameraState.INVALID) Log.w(TAG, "360 Viewer does not understand the request")
        onState(s)
    }

    private companion object {
        const val TAG = "Camera"
        const val ACTION = "com.viewer360.app.BACKDROP"
        val PACKAGES = listOf("com.viewer360.app.system", "com.viewer360.app")
        const val START = 1
        const val STOP = 2
        const val STATE = 3
        const val WATCH = 4
        const val CAR = 5
        const val PARKING_VERSION = 2
    }
}

/** The texture 360 Viewer draws into. Belongs to the GL thread; [onFrame] runs on the main thread. */
class CameraPicture(private val onFrame: () -> Unit) {
    var texture = 0
        private set
    var surface: Surface? = null
        private set
    val crop = FloatArray(16)
    @Volatile private var source: SurfaceTexture? = null
    private val waiting = AtomicInteger()
    private var shown = false
    @Volatile private var arrived = 0L

    /** An older one is not what is around the car now. */
    val current get() = shown && SystemClock.elapsedRealtime() - arrived < 1_000

    fun open(w: Int, h: Int): Surface {
        surface?.let {
            source?.setDefaultBufferSize(w, h)
            return it
        }
        val id = IntArray(1)
        glGenTextures(1, id, 0)
        texture = id[0]
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_EXTERNAL_OES, texture)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        waiting.set(0)
        val s = SurfaceTexture(texture)
        s.setDefaultBufferSize(w, h)
        source = s
        s.setOnFrameAvailableListener({
            if (it === source) {
                arrived = SystemClock.elapsedRealtime()
                waiting.incrementAndGet()
                onFrame()
            }
        }, Handler(Looper.getMainLooper()))
        return Surface(s).also { surface = it }
    }

    /** Takes the newest picture, and those before it: they would fill the queue. */
    fun update() {
        val s = source ?: return
        val n = waiting.getAndSet(0)
        if (n == 0) return
        repeat(n) { s.updateTexImage() }
        s.getTransformMatrix(crop)
        shown = true
    }

    fun close() {
        if (texture != 0) glDeleteTextures(1, intArrayOf(texture), 0)
        abandon()
    }

    /** Without deleting the texture: it has gone with its GL context. */
    fun abandon() {
        surface?.release()
        source?.release()
        surface = null
        source = null
        texture = 0
        shown = false
    }
}
