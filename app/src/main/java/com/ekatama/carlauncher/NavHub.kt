package com.ekatama.carlauncher

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView

/**
 * The next turn. [distance], [road] and [eta] are ready-made texts such as "350 m" and "17:42 · 12 km · 25 min".
 * [heldSince]: when this was last confirmed (ms), if CarLink has stopped confirming it; 0 while it is current.
 */
data class NavInfo(val arrow: Drawable.ConstantState?, val distance: String, val road: String, val eta: String, val heldSince: Long = 0L)

/**
 * CarLink drops the turn as soon as the iPhone falls silent for a while, which it also does at a standstill. The turn is
 * still right then, so it stays until the car moves on ([speed] in m/s), but not for ever: the route may have been ended.
 */
internal fun holdsTurn(state: NavState, speed: Float, ageMs: Long) = state == NavState.NO_TURNS && speed < 2f && ageMs in 0 until 180_000

/** Without a route the widget puts a name where the distance goes ("CarPlay"), so digits are what tells them apart. */
internal fun isRoute(distance: String?) = distance.orEmpty().any(Char::isDigit)

/** What CarLink's widget says. [SILENT]: nothing yet. */
enum class NavState { SILENT, NO_CARPLAY, NO_TURNS, ROUTE }

internal fun navState(distance: String?) = when {
    distance.isNullOrEmpty() -> NavState.SILENT
    isRoute(distance) -> NavState.ROUTE
    distance == "CarPlay" -> NavState.NO_TURNS
    else -> NavState.NO_CARPLAY   // the app's own name
}

/**
 * CarPlay's turn-by-turn directions, read from the navigation widget that CarLink (and DiPlay, its CarPlay engine)
 * offers to launchers. The widget itself stays off screen: the launcher shows its texts and arrow in its own style.
 */
class NavHub(private val activity: Activity, private val prefs: SharedPreferences, private val speed: () -> Float, private val onChange: (NavInfo?) -> Unit) {
    enum class Link { LINKED, ASKING, NO_CONSENT_SCREEN }

    // null on firmware without widget support
    private val manager: AppWidgetManager? = runCatching { AppWidgetManager.getInstance(activity) }.getOrNull()
    private val host = Host(activity.applicationContext)
    private val handler = Handler(Looper.getMainLooper())
    private var widget: Widget? = null
    private var catchingUp = false
    private var started = false
    private var asking = false
    private val expire = Runnable { drop() }

    /** The last turn that was confirmed while the launcher was watching. */
    private var last: NavInfo? = null
    private val hold = object : Runnable {
        override fun run() {
            val turn = last
            if (turn != null && holdsTurn(state, speed(), System.currentTimeMillis() - lastTurn)) {
                onChange(turn.copy(heldSince = lastTurn))
                handler.postDelayed(this, 1_000)
            } else {
                drop()
            }
        }
    }

    private fun drop() {
        handler.removeCallbacks(expire)
        handler.removeCallbacks(hold)
        last = null
        onChange(null)
    }

    /** An app with the widget is installed. */
    val available get() = provider() != null
    val linked get() = widget != null

    /** For the settings: why there is a card or not, and when the last turn came in (ms, 0 = none since the start). */
    var state = NavState.SILENT
        private set
    var lastTurn = 0L
        private set

    private fun provider(): AppWidgetProviderInfo? =
        runCatching { manager?.installedProviders }.getOrNull()?.firstOrNull { it.provider.className == PROVIDER }

    fun start() {
        started = true
        catchUp { runCatching { host.startListening() } }
        refresh()
    }

    fun stop() {
        started = false
        handler.removeCallbacks(expire)
        // on the way back the route may have been ended in CarPlay meanwhile
        handler.removeCallbacks(hold)
        last = null
        runCatching { host.stopListening() }
    }

    /** The driver has answered [link]. */
    fun answered() {
        asking = false
        // a refusal is an answer too: not a lost link
        if (!bound()) unlink()
        refresh()
    }

    private fun info(id: Int) = if (id == 0) null else runCatching { manager?.getAppWidgetInfo(id) }.getOrNull()
    private fun bound() = info(prefs.getInt(KEY, 0)) != null

    /** Matches [widget] to what is really bound: consent may just have been given, or CarLink removed. */
    fun refresh() {
        val id = prefs.getInt(KEY, 0)
        val info = info(id)
        if (info == null) {
            // an id that is waiting for consent looks just like one whose app is gone
            if (id != 0 && !asking) {
                unlink()
                // lost without the driver's doing, such as CarLink being installed anew: offer it again
                prefs.edit().remove(ASKED).apply()
            }
        } else if (widget == null) {
            catchUp { widget = runCatching { host.createView(activity.applicationContext, id, info) as Widget }.getOrNull() }
        }
    }

    /** Android asks the driver once; [answered] picks up the answer. */
    fun link(): Link? {
        val m = manager ?: return null
        val provider = provider()?.provider ?: return null
        unlink()
        val id = host.allocateAppWidgetId()
        prefs.edit().putInt(KEY, id).apply()
        if (m.bindAppWidgetIdIfAllowed(id, provider)) {
            refresh()
            return Link.LINKED
        }
        val ask = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
        return try {
            @Suppress("DEPRECATION")
            activity.startActivityForResult(ask, REQUEST)
            asking = true
            Link.ASKING
        } catch (_: ActivityNotFoundException) {
            unlink()
            Link.NO_CONSENT_SCREEN
        }
    }

    fun unlink() {
        val id = prefs.getInt(KEY, 0)
        if (id != 0) runCatching { host.deleteAppWidgetId(id) }
        prefs.edit().remove(KEY).apply()
        widget = null
        state = NavState.SILENT
        drop()
    }

    /** Opens CarPlay, exactly as a tap on the widget would. */
    fun open(): Boolean = widget?.clickTarget()?.performClick() == true

    /** The system first repeats the last picture it kept, which may be from a session that has ended. */
    private inline fun catchUp(block: () -> Unit) {
        catchingUp = true
        block()
        catchingUp = false
    }

    private fun show(info: NavInfo?) {
        handler.removeCallbacks(expire)
        handler.removeCallbacks(hold)
        if (!started && !catchingUp) return
        if (info == null) return hold.run()
        if (!catchingUp) {
            last = info
            lastTurn = System.currentTimeMillis()
        }
        onChange(info)
        // during a route the widget is redrawn every second, so silence means that CarLink is gone
        handler.postDelayed(expire, if (catchingUp) 3_000 else 10_000)
    }

    private inner class Host(context: Context) : AppWidgetHost(context, HOST_ID) {
        override fun onCreateView(context: Context, id: Int, info: AppWidgetProviderInfo?): AppWidgetHostView = Widget(context)
    }

    private inner class Widget(context: Context) : AppWidgetHostView(context) {
        override fun updateAppWidget(views: RemoteViews?) {
            super.updateAppWidget(views)
            show(read())
        }

        private fun read(): NavInfo? {
            val parts = parts()
            fun text(name: String) = (parts[name] as? TextView)?.takeIf { it.visibility == View.VISIBLE }?.text?.toString().orEmpty().trim()
            val distance = text("widget_distance")
            state = navState(distance)
            if (state != NavState.ROUTE) return null
            return NavInfo((parts["widget_arrow"] as? ImageView)?.drawable?.constantState, distance, text("widget_road"), text("widget_eta"))
        }

        fun clickTarget() = parts()["widget_root"]?.takeIf { it.hasOnClickListeners() }

        /** The widget's views by their name in CarLink's layout. */
        private fun parts(): Map<String, View> = HashMap<String, View>().also { found ->
            fun visit(v: View) {
                if (v.id != View.NO_ID) runCatching { v.resources.getResourceEntryName(v.id) }.getOrNull()?.let { found[it] = v }
                if (v is ViewGroup) for (i in 0 until v.childCount) visit(v.getChildAt(i))
            }
            for (i in 0 until childCount) visit(getChildAt(i))
        }
    }

    companion object {
        const val ASKED = "asked_nav"
        private const val PROVIDER = "com.shilapi.xcertplay.NavigationWidget"
        private const val HOST_ID = 2708
        private const val REQUEST = 2
        private const val KEY = "nav_widget"
    }
}
