package com.ekatama.carlauncher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityWindowInfo

private val HOME: Intent get() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

/** The home button leads here. */
internal fun Context.isDefaultHome() =
    packageManager.resolveActivity(HOME, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == packageName

/** Keeps the two launchers from taking turns for ever, when the head unit insists on its own. */
internal class ReturnGuard {
    private val times = ArrayDeque<Long>()
    private var pausedAt: Long? = null

    fun paused(now: Long) = pausedAt?.let { now - it < PAUSE } == true

    fun allow(now: Long): Boolean {
        if (paused(now)) return false
        pausedAt = null
        while (times.isNotEmpty() && now - times.first() > SPAN) times.removeFirst()
        if (times.size >= MOST) {
            times.clear()
            pausedAt = now
            return false
        }
        times += now
        return true
    }

    private companion object {
        const val MOST = 3
        const val SPAN = 30_000L
        const val PAUSE = 300_000L
    }
}

/** Who is in front, as far as Android tells. */
internal enum class Front { STOCK, OTHER, UNKNOWN }

/**
 * Decides from repeated looks whether the other launcher is really what the driver sees. Android is a moment behind when apps
 * follow each other, and what comes last may be the camera while reversing: that must never be covered.
 */
internal class Sight {
    private var stock = 0
    private var unknown = 0
    private var other = 0
    private var looks = 0
    val waiting get() = other < 6 && looks < 150

    /** True: go back now. [told]: the other launcher has said itself that it is there. */
    fun look(front: Front, told: Boolean): Boolean {
        looks++
        if (front == Front.OTHER) other++
        stock = if (front == Front.STOCK) stock + 1 else 0
        unknown = if (front == Front.UNKNOWN) unknown + 1 else 0
        return stock >= 2 || told && unknown >= 5
    }
}

/**
 * Head units open their own launcher by its name, past the choice of the driver: after starting, or when an app closes. This
 * brings the launcher back then. It is an accessibility service because only that is told at once, runs from the start of the
 * head unit, and may open something from the background. It hears which app comes up, every one of them so that it never
 * covers the camera, and asks for no more than the name of the app in front.
 */
class AutoReturn : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val guard = ReturnGuard()
    private var homes = emptySet<ComponentName>()
    private var sight = Sight()
    /** The other launcher has said that it is there; otherwise it has to be seen. */
    private var told = false
    private var returning = false
    private var overtaken = false

    override fun onServiceConnected() {
        running = this
        findHomes()
        // it may have come up before this did, as after a start
        look(told = false, delay = 1_000)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        end()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        end()
        super.onDestroy()
    }

    private fun end() {
        handler.removeCallbacksAndMessages(null)
        if (running === this) running = null
    }

    override fun onInterrupt() = Unit

    fun findHomes() {
        homes = otherHomes(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val at = ComponentName(event.packageName?.toString() ?: return, event.className?.toString() ?: return)
        when {
            at in homes -> look(told = true, delay = 300)
            // the radio may well be a part of the stock launcher's app; its dialogs and bars are no activities
            at.packageName == packageName || !isActivity(at) -> Unit
            homes.any { it.packageName == at.packageName } -> done.run()
            // another app came up in the same moment
            returning -> overtaken = true
            else -> sight = Sight()
        }
    }

    private fun isActivity(c: ComponentName) = runCatching { packageManager.getActivityInfo(c, 0) }.isSuccess

    private fun look(told: Boolean, delay: Long) {
        this.told = told
        returning = false
        overtaken = false
        handler.removeCallbacks(done)
        listWindows(!told)
        sight = Sight()
        handler.removeCallbacks(back)
        handler.postDelayed(back, delay)
    }

    /** Android only knows the active window from what it has heard, and that is nothing yet when this has just been started. */
    private fun topApp() = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }?.root

    /** The list of windows costs the head unit a little, so only while it is needed. */
    private fun listWindows(on: Boolean) {
        val info = serviceInfo ?: return
        val flag = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        val flags = if (on) info.flags or flag else info.flags and flag.inv()
        if (flags == info.flags) return
        info.flags = flags
        serviceInfo = info
    }

    private val done: Runnable = Runnable {
        handler.removeCallbacks(back)
        returning = false
        overtaken = false
        listWindows(false)
    }

    private fun front(): Front {
        val app = runCatching { (if (told) rootInActiveWindow else topApp() ?: rootInActiveWindow)?.packageName?.toString() }.getOrNull()
        return when {
            app == null || app == packageName || app == "android" || app == "com.android.systemui" -> Front.UNKNOWN
            homes.any { it.packageName == app } -> Front.STOCK
            else -> Front.OTHER
        }
    }

    private val back: Runnable = object : Runnable {
        override fun run() {
            if (!wait() && !returning) done.run()
        }

        /** False when there is nothing more to wait for. */
        private fun wait(): Boolean {
            if (visiting || !isDefaultHome()) return false
            // still in front: the other one may be on its way
            if (sight.look(if (inFront) Front.OTHER else front(), told)) goBack() else if (sight.waiting) {
                handler.postDelayed(this, 400)
                return true
            }
            return false
        }
    }

    private fun goBack() {
        val now = System.currentTimeMillis()
        if (!guard.allow(now)) return
        returning = true
        lastReturn = now
        returns++
        val home = Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(home) }.onFailure { Log.w("AutoReturn", it) }
        // where that is not enough: as if the home button was pressed
        handler.postDelayed({ if (returning && !overtaken && !visiting && front() == Front.STOCK) performGlobalAction(GLOBAL_ACTION_HOME) }, 2_500)
        handler.postDelayed(done, 6_000)
    }

    /**
     * This launcher has come to the front. True if it must go behind again: Android only tells of an app once it is there, so
     * one that came up while this was on its way, maybe the camera, is covered now.
     */
    private fun arrived(): Boolean {
        if (!returning) return false
        val covering = overtaken
        handler.removeCallbacks(done)
        done.run()
        return covering
    }

    val paused get() = guard.paused(System.currentTimeMillis())

    companion object {
        /** Connected by Android; null also when it is allowed but not started. */
        var running: AutoReturn? = null
            private set
        /** This launcher is on the screen. */
        var inFront = false
            private set

        /** True: go behind the app that was there. */
        fun shown(): Boolean {
            inFront = true
            visiting = false
            return running?.arrived() == true
        }

        fun hidden() {
            inFront = false
        }

        /** The driver opened the other launcher from here: leave it until this one is back. */
        var visiting = false
            private set
        /** (ms), 0 = never since the start of the app. */
        var lastReturn = 0L
            private set
        var returns = 0
            private set

        fun allowed(context: Context): Boolean {
            val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return false
            return runCatching {
                manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                    .any { it.resolveInfo.serviceInfo.packageName == context.packageName }
            }.getOrDefault(false)
        }

        /** False if only the driver can, in the system settings. */
        fun turnOff(): Boolean {
            val service = running ?: return false
            if (Build.VERSION.SDK_INT < 24) return false
            service.disableSelf()
            service.end()
            return true
        }

        fun otherHomes(context: Context): Set<ComponentName> =
            runCatching { context.packageManager.queryIntentActivities(HOME, 0) }.getOrDefault(emptyList())
                .map { it.activityInfo }
                // Android's settings hold a stand-in for the time before the unit is unlocked
                .filter { it.packageName != context.packageName && it.packageName != "com.android.settings" }
                .flatMap { a -> listOfNotNull(a.name, a.targetActivity).map { ComponentName(a.packageName, it) } }
                .toSet()

        /** [app] is about to be opened by the driver. */
        fun opening(context: Context, app: ComponentName) {
            if (running != null && app in otherHomes(context)) visiting = true
        }
    }
}
