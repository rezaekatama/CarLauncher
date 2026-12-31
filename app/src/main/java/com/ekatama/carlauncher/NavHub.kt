package com.ekatama.carlauncher

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityOptions
import android.app.PendingIntent
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * The next turn. [distance], [road] and [eta] are ready-made texts such as "350 m" and "17:42 · 12 km · 25 min".
 * [heldSince]: when this was last confirmed (ms), if CarLink has stopped confirming it; 0 while it is current.
 */
data class NavInfo(val arrow: Drawable.ConstantState?, val distance: String, val road: String, val eta: String, val heldSince: Long = 0L)

/** "350 m" or "1.2 km" in metres; null if it cannot be told. */
internal fun metres(text: String): Float? {
    val (number, unit) = Regex("""(\d+(?:[.,]\d+)?)\s*(km|m)\b""").find(text)?.destructured ?: return null
    return number.replace(',', '.').toFloat() * if (unit == "km") 1000 else 1
}

/**
 * Remembers the next turn while CarLink is silent about it. CarLink drops it when the iPhone has said nothing for 30 seconds,
 * which is what happens at a standstill, and for a moment while a new route is worked out or the connection is renewed.
 * A turn stays right for as long as the car has not reached it, but the route may also have been ended: that shows at once
 * and not after a silence. Times are in milliseconds.
 */
internal class TurnMemory {
    private var turn: NavInfo? = null
    private var seenAt = 0L
    private var changedAt = 0L
    private var moved = 0f
    private var lost: NavState? = null
    private var quiet = false

    /** CarLink shows [info] now, and repeats that every second. */
    fun seen(info: NavInfo, now: Long) {
        val old = turn
        if (old == null || lost != null || old.distance != info.distance || old.road != info.road || old.eta != info.eta) changedAt = now
        turn = info
        seenAt = now
        lost = null
        moved = 0f
    }

    /** CarLink shows no turn any more, for the reason [state]. */
    fun lost(state: NavState, now: Long) {
        if (lost == state) return
        // from quiet to "no CarPlay": the drive is over
        quiet = state < NavState.NO_CARPLAY || state == NavState.NO_TURNS && (quiet && lost != null || now - changedAt >= SILENCE)
        lost = state
    }

    /** The car went on by [by] metres since the last call. */
    fun moved(by: Float) {
        if (lost != null) moved += by
    }

    fun forget() {
        turn = null
        lost = null
        quiet = false
    }

    /** What to show: the turn as it is, one that is held, or null. */
    fun current(now: Long): NavInfo? {
        val t = turn ?: return null
        if (lost == null) return t
        val age = now - seenAt
        val limit = if (!quiet) GLITCH else if (moved < STANDING) PARKED else MOVING
        val left = (metres(t.distance) ?: 100f) - moved
        if (age !in 0 until limit || moved > 0f && left <= 0f) {
            forget()
            return null
        }
        return t.copy(heldSince = seenAt, distance = if (moved < 10f) t.distance else about(left))
    }

    private fun about(m: Float) = if (m >= 1000) "±%.1f km".format(m / 1000) else "±${(m / 10).roundToInt() * 10} m"

    private companion object {
        /** CarLink waits 30 seconds, counted from an update that may have changed nothing. */
        const val SILENCE = 28_000L
        const val GLITCH = 20_000L
        const val MOVING = 60_000L
        const val PARKED = 600_000L
        const val STANDING = 30f
    }
}

/** Without a route the widget puts a name where the distance goes ("CarPlay"), so digits are what tells them apart. */
internal fun isRoute(distance: String?) = distance.orEmpty().any(Char::isDigit)

/** What the iPhone plays, as far as CarLink's widget [pkg] tells. */
data class CarPlaySong(val title: String, val artist: String, val playing: Boolean, val pkg: String)

/** The widget writes "♪ Title — Artist", and "❚❚ " in front when paused. */
internal fun carPlaySong(text: String?, pkg: String): CarPlaySong? {
    val playing = text.orEmpty().startsWith("♪")
    val song = text.orEmpty().trimStart('♪', '❚', ' ').trim()
    if (song.isEmpty()) return null
    // a title may hold a dash as well, but the artist comes last
    return CarPlaySong(song.substringBeforeLast(" — "), song.substringAfterLast(" — ", ""), playing, pkg)
}

/** What CarLink's widget says. [SILENT]: nothing yet. */
/** Up to NO_CARPLAY nothing is known about the drive. Never drawn: CarLink has not filled the widget yet. Unreadable: it did, but not with the texts that are expected. */
enum class NavState { SILENT, NEVER_DRAWN, UNREADABLE, NO_CARPLAY, NO_TURNS, ROUTE }

/** Null: the default. */
internal fun navCheckMs(chosen: String?) = (chosen?.toLongOrNull() ?: 5L).coerceIn(2L, 10L) * 1_000

internal fun navState(distance: String?) = when {
    distance.isNullOrEmpty() -> NavState.SILENT
    isRoute(distance) -> NavState.ROUTE
    distance == "CarPlay" -> NavState.NO_TURNS
    else -> NavState.NO_CARPLAY   // the app's own name
}

/** Why there is nothing to read the directions of CarPlay from. */
internal enum class NavMissing(val text: Int) {
    NO_CARLINK(R.string.nav_no_carlink), NO_WIDGETS(R.string.nav_no_widgets), ON_SD_CARD(R.string.nav_on_sd),
    NOT_OFFERED(R.string.nav_not_offered)
}

/** [sdCard]: Android leaves out the widgets of all apps that are kept there. */
internal fun navMissing(installed: Boolean, widgets: Boolean, sdCard: Boolean) = when {
    !installed -> NavMissing.NO_CARLINK
    !widgets -> NavMissing.NO_WIDGETS
    sdCard -> NavMissing.ON_SD_CARD
    else -> NavMissing.NOT_OFFERED
}

/**
 * CarPlay's turn-by-turn directions, read from the navigation widget that CarLink (and DiPlay, its CarPlay engine)
 * offers to launchers. The widget itself stays off screen: the launcher shows its texts and arrow in its own style.
 */
class NavHub(
    private val activity: Activity,
    private val prefs: SharedPreferences,
    private val speed: () -> Float,
    private val onSong: (CarPlaySong?) -> Unit,
    private val onChange: (NavInfo?) -> Unit,
) {
    enum class Link { LINKED, ASKING, NO_CONSENT_SCREEN }

    // null on firmware without widget support
    private val manager: AppWidgetManager? = runCatching { AppWidgetManager.getInstance(activity) }.getOrNull()
    private val host = Host(activity.applicationContext)
    private val handler = Handler(Looper.getMainLooper())
    private var widget: Widget? = null
    private var catchingUp = false
    private var started = false
    private var updatedAt = 0L
    /** What the widget said last, and when that was last looked at. */
    private var said: Said? = null
    private var lookedAt = 0L
    private var asking = false
    private var renewed = false
    private var startedAt = 0L
    private val checkMs get() = navCheckMs(prefs.getString(CHECK, null))
    private val memory = TurnMemory()
    /** Something came in while listening, not from the system's memory. */
    private var confirmed = false
    private val expire = Runnable {
        note(NavState.SILENT)
        // a picture that was never confirmed may be days old
        if (confirmed) memory.lost(NavState.SILENT, System.currentTimeMillis()) else memory.forget()
        tick.run()
    }

    private var tickedAt = 0L
    /** Shows what is remembered; again every second while it is held, as the car goes on. */
    private val tick: Runnable = object : Runnable {
        override fun run() {
            handler.removeCallbacks(this)
            if (!started) return
            val now = System.currentTimeMillis()
            if (tickedAt != 0L) memory.moved(speed() * ((now - tickedAt) / 1000f).coerceIn(0f, 3f))
            val turn = memory.current(now)
            onChange(turn)
            val held = turn != null && turn.heldSince != 0L
            tickedAt = if (held) now else 0L
            if (held) handler.postDelayed(this, 1_000)
        }
    }

    private fun drop() {
        handler.removeCallbacks(expire)
        memory.forget()
        tick.run()
    }

    /** When and what CarLink's widget changed to, newest last. For finding out why there is no card. */
    val history = ArrayDeque<Pair<Long, NavState>>()

    private fun note(s: NavState) {
        if (s == state && history.isNotEmpty()) return
        state = s
        history += System.currentTimeMillis() to s
        if (history.size > 40) history.removeFirst()
    }

    /** An app with the widget is installed. */
    val available get() = provider() != null

    /** Why the widget cannot be used, or null when it can. */
    internal fun missing(): NavMissing? {
        if (canLink || linked) return null
        val supported = activity.packageManager.hasSystemFeature(PackageManager.FEATURE_APP_WIDGETS) || widgets() > 0
        val app = carLink()
        return navMissing(app != null, supported, app.onSdCard)
    }

    /** The facts behind [missing], for a photo. */
    fun facts(): String {
        val app = carLink()
        fun yes(b: Boolean) = activity.getString(if (b) R.string.yes else R.string.no)
        return activity.getString(
            R.string.nav_facts, app?.let { "${it.packageName} ${it.versionName}" } ?: activity.getString(R.string.no),
            yes(app.offersWidget), yes(app.onSdCard),
            yes(activity.packageManager.hasSystemFeature(PackageManager.FEATURE_APP_WIDGETS)), widgets(),
            runCatching { manager?.installedProviders }.getOrNull().orEmpty().map { it.provider.packageName }.distinct().take(6).joinToString().ifEmpty { "-" },
            activity.getString(if (failed) R.string.nav_direct_failed else R.string.nav_direct_untried), Build.VERSION.RELEASE,
        )
    }

    /** Connecting without the widget being on Android's list came to nothing. */
    var failed = false
        private set

    private val PackageInfo?.offersWidget get() = this?.receivers.orEmpty().any { it.name == PROVIDER }
    private val PackageInfo?.onSdCard get() = (this?.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_EXTERNAL_STORAGE != 0

    private fun widgets() = runCatching { manager?.installedProviders?.size }.getOrNull() ?: 0

    private fun carLink(): PackageInfo? = APPS.firstNotNullOfOrNull {
        runCatching { @Suppress("DEPRECATION") activity.packageManager.getPackageInfo(it, PackageManager.GET_RECEIVERS) }.getOrNull()
    }

    val linked get() = widget != null || shared

    // ---------------------------------------------------------------- without the widget

    /**
     * Newer versions of CarLink also tell the directions to a launcher that the driver allows it, for devices whose Android
     * does not register the widget. Used only where there is no widget.
     */
    private val shareable get() = runCatching { activity.packageManager.getPermissionInfo(SHARE_PERMISSION, 0) }.isSuccess
    val canLink get() = available || shareable
    private var shared = false
    private var hearing = false
    private var opener: PendingIntent? = null

    private val shareReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = heard(intent)
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")   // there is no such flag before Android 13
    private fun share(on: Boolean) {
        shared = on
        if (on == hearing) return
        hearing = on
        if (on) {
            val filter = IntentFilter(SHARE_ACTION)
            if (Build.VERSION.SDK_INT >= 33) activity.registerReceiver(shareReceiver, filter, Context.RECEIVER_EXPORTED) else activity.registerReceiver(shareReceiver, filter)
            ask()
        } else {
            runCatching { activity.unregisterReceiver(shareReceiver) }
            opener = null
        }
    }

    private fun ask() = APPS.forEach { activity.sendBroadcast(Intent(SHARE_ASK).setPackage(it)) }

    private fun heard(intent: Intent) {
        @Suppress("DEPRECATION")
        val open = intent.getParcelableExtra<PendingIntent>("open")
        // any app could send this, but not with a way into CarLink
        val pkg = open?.creatorPackage?.takeIf { it in APPS } ?: return
        if (!shared) return
        opener = open
        updatedAt = System.currentTimeMillis()
        connected = intent.getBooleanExtra("connected", false)
        val route = connected && intent.getBooleanExtra("route", false)
        note(if (route) NavState.ROUTE else if (connected) NavState.NO_TURNS else NavState.NO_CARPLAY)
        onSong(carPlaySong(intent.getStringExtra("song")?.let { (if (intent.getBooleanExtra("playing", false)) "♪ " else "❚❚ ") + it }, pkg))
        fun text(name: String) = intent.getStringExtra(name).orEmpty().trim()
        @Suppress("DEPRECATION")
        val arrow = runCatching { intent.getParcelableExtra<Icon>("arrow")?.loadDrawable(activity)?.constantState }.getOrNull()
        show(if (route) NavInfo(arrow, text("distance"), text("road"), text("eta")) else null, true)
    }

    private fun send(open: PendingIntent) = runCatching {
        // from Android 14 on, an app has to say that the screen may come up on its account
        val options = if (Build.VERSION.SDK_INT >= 34) {
            ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()
        } else null
        open.send(activity, 0, null, null, null, null, options)
    }.isSuccess

    // ---------------------------------------------------------------- the widget

    /** For the settings: why there is a card or not, and when the last turn came in (ms, 0 = none since the start). */
    var state = NavState.SILENT
        private set
    var lastTurn = 0L
        private set
    private var connected = false

    private fun provider(): AppWidgetProviderInfo? =
        runCatching { manager?.installedProviders }.getOrNull()?.firstOrNull { it.provider.className == PROVIDER }

    fun start() {
        started = true
        renewed = false
        listen()
        refresh()
        handler.removeCallbacks(check)
        startedAt = System.currentTimeMillis()
        handler.postDelayed(check, checkMs)
        tickedAt = 0L
        tick.run()
    }

    /** Each time anew: Android drops a listener without a word, for one after the head unit has slept. */
    private fun listen() = catchUp { runCatching { host.startListening() }.onFailure { Log.w(TAG, "listen", it) } }

    /**
     * Nothing came in for a while: that is normal without a route, but also what a lost listener looks like. Making the view
     * anew fetches the picture that the system holds, listener or not.
     */
    private val check: Runnable = object : Runnable {
        override fun run() {
            if (!started) return
            val now = System.currentTimeMillis()
            if (shared && now - updatedAt >= checkMs) {
                // no answer at all: CarLink is not running
                if (state == NavState.SILENT && now - startedAt >= checkMs) note(NavState.NO_CARPLAY)
                ask()
            }
            if (widget != null && now - updatedAt >= checkMs) {
                listen()
                pull()
                // not at once: CarLink may only be slow
                if (!renewed && now - startedAt >= 4_500 && (state == NavState.SILENT || state == NavState.NEVER_DRAWN)) renew()
            }
            handler.postDelayed(this, checkMs)
        }
    }

    /**
     * Goes on listening behind other apps: CarLink forgets the turn after half a minute at a standstill, so asking only on
     * the way back from CarPlay is often too late.
     */
    fun stop() {
        started = false
        handler.removeCallbacks(tick)
        handler.removeCallbacks(check)
    }

    fun close() {
        stop()
        handler.removeCallbacks(expire)
        share(false)
        runCatching { host.stopListening() }
    }

    /** The driver has answered [link]. */
    fun answered() {
        asking = false
        // a refusal is an answer too: not a lost link
        failed = !bound()
        if (failed) unlink()
        refresh()
    }

    private fun info(id: Int) = if (id == 0) null else runCatching { manager?.getAppWidgetInfo(id) }.getOrNull()
    private fun bound() = info(prefs.getInt(KEY, 0)) != null

    /** Matches [widget] to what is really bound: consent may just have been given, or CarLink removed. */
    fun refresh() {
        val id = prefs.getInt(KEY, 0)
        if (id == 0) {
            share(!available && shareable && !prefs.getBoolean(SHARE_OFF, false) &&
                activity.checkSelfPermission(SHARE_PERMISSION) == PackageManager.PERMISSION_GRANTED)
        } else share(false)
        val info = info(id)
        if (info == null) {
            // an id that is waiting for consent looks just like one whose app is gone
            if (id != 0 && !asking) {
                unlink()
                // lost without the driver's doing, such as CarLink being installed anew: offer it again
                prefs.edit().remove(ASKED).apply()
            }
        } else if (widget == null) {
            // CarLink draws every one there is, also those that were left behind
            if (Build.VERSION.SDK_INT >= 26) runCatching { host.appWidgetIds.filter { it != id }.forEach(host::deleteAppWidgetId) }
            pull()
        }
    }

    /**
     * CarLink draws the widget when it is asked to, and Android asks only for a new one. So this puts a new one in the place
     * of a silent one, if the driver allowed that for good; otherwise the old one stays.
     */
    private fun renew() {
        renewed = true
        val m = manager ?: return
        val old = prefs.getInt(KEY, 0)
        val provider = info(old)?.provider ?: return
        val id = runCatching { host.allocateAppWidgetId() }.getOrNull() ?: return
        if (!runCatching { m.bindAppWidgetIdIfAllowed(id, provider) }.getOrDefault(false)) {
            runCatching { host.deleteAppWidgetId(id) }
            return
        }
        prefs.edit().putInt(KEY, id).apply()
        runCatching { host.deleteAppWidgetId(old) }
        pull()
    }

    private fun pull() {
        val id = prefs.getInt(KEY, 0)
        val info = info(id) ?: return
        catchUp {
            runCatching { host.createView(activity.applicationContext, id, info) as Widget }
                .onSuccess { widget = it }.onFailure { Log.w(TAG, "view", it) }
        }
    }

    /** Android asks the driver once; [answered] picks up the answer. */
    fun link(): Link? {
        if (!available && shareable) {
            prefs.edit().remove(SHARE_OFF).apply()
            refresh()
            if (shared) return Link.LINKED
            activity.requestPermissions(arrayOf(SHARE_PERMISSION), SHARE_REQUEST)
            return Link.ASKING
        }
        val m = manager ?: return null
        // some devices list only a few widgets, but may still connect to one that is called by its name
        val provider = provider()?.provider ?: carLink()?.takeIf { it.offersWidget }?.let { ComponentName(it.packageName, PROVIDER) } ?: return null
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
        if (shared) prefs.edit().putBoolean(SHARE_OFF, true).apply()
        share(false)
        val id = prefs.getInt(KEY, 0)
        if (id != 0) runCatching { host.deleteAppWidgetId(id) }
        prefs.edit().remove(KEY).apply()
        widget = null
        said = null
        note(NavState.SILENT)
        connected = false
        onSong(null)
        drop()
    }

    /** Opens CarPlay, exactly as a tap on the widget would. */
    fun open(): Boolean = opener?.let(::send) ?: (widget?.clickTarget()?.performClick() == true)

    /**
     * Goes back to a running CarPlay instead of to the start page of its app [pkg]: CarLink up to 1.0.18 stops there.
     * False if [pkg] is another app or CarPlay is not connected.
     */
    fun openCarPlay(pkg: String?): Boolean = 
        connected && pkg != null && pkg == (opener?.creatorPackage ?: widget?.appWidgetInfo?.provider?.packageName) && open()

    /** The system first repeats the last picture it kept, which may be from a session that has ended. */
    private inline fun catchUp(block: () -> Unit) {
        catchingUp = true
        block()
        catchingUp = false
    }

    private fun show(info: NavInfo?, fresh: Boolean) {
        handler.removeCallbacks(expire)
        val now = System.currentTimeMillis()
        if (info == null) {
            memory.lost(state, now)
        } else {
            memory.seen(info, now)
            confirmed = fresh
            if (confirmed) lastTurn = now
            // during a route the widget is redrawn every second, so silence means that CarLink is stuck or gone
            handler.postDelayed(expire, if (fresh) 10_000 else 3_000)
        }
        tick.run()
    }

    private class Said(val state: NavState, val turn: NavInfo?, val song: CarPlaySong?) {
        // not the arrow: a new view may hold another copy of the same one
        private val text = listOf(state, turn?.distance, turn?.road, turn?.eta, song)
        override fun equals(other: Any?) = other is Said && other.text == text
        override fun hashCode() = text.hashCode()
    }

    private inner class Host(context: Context) : AppWidgetHost(context, HOST_ID) {
        override fun onCreateView(context: Context, id: Int, info: AppWidgetProviderInfo?): AppWidgetHostView = Widget(context)
    }

    private inner class Widget(context: Context) : AppWidgetHostView(context) {
        override fun updateAppWidget(views: RemoteViews?) {
            super.updateAppWidget(views)
            val before = said
            // just an empty view in the place of the one before
            if (catchingUp && views == null && before != null) return
            val now = System.currentTimeMillis()
            val recent = now - lookedAt < 3 * checkMs
            lookedAt = now
            val new = read(views != null)
            // fetched and the same as before is no news, or a turn from an app that is gone would never go away
            if (catchingUp && new == before) return
            said = new
            // fetched and different: CarLink is alive, only the listener was not
            val fresh = !catchingUp || before != null && recent
            if (fresh) updatedAt = now
            note(new.state)
            connected = state == NavState.ROUTE || state == NavState.NO_TURNS
            onSong(new.song)
            show(new.turn, fresh)
        }

        private fun read(drawn: Boolean): Said {
            val parts = parts()
            fun text(name: String) = (parts[name] as? TextView)?.takeIf { it.visibility == View.VISIBLE }?.text?.toString().orEmpty().trim()
            val distance = text("widget_distance")
            val state = when {
                !drawn -> NavState.NEVER_DRAWN
                distance.isEmpty() -> NavState.UNREADABLE
                else -> navState(distance)
            }
            val arrow = (parts["widget_arrow"] as? ImageView)?.drawable?.constantState
            return Said(
                state,
                if (state == NavState.ROUTE) NavInfo(arrow, distance, text("widget_road"), text("widget_eta")) else null,
                carPlaySong(text("widget_song"), appWidgetInfo?.provider?.packageName.orEmpty()),
            )
        }

        fun clickTarget() = parts()["widget_root"]?.takeIf { it.hasOnClickListeners() }

        /** The widget's views by their name in CarLink's layout. */
        private fun parts(): Map<String, View> = namedViews(this)
    }

    companion object {
        const val ASKED = "asked_nav"
        private const val TAG = "Nav"
        /** Seconds between looks at a silent widget, as chosen in the settings. */
        const val CHECK = "nav_check"
        const val SHARE_REQUEST = 3
        private const val SHARE_PERMISSION = "com.carlink.app.permission.READ_NAVIGATION"
        private const val SHARE_ACTION = "com.carlink.app.action.NAVIGATION"
        private const val SHARE_ASK = "com.carlink.app.action.ASK_NAVIGATION"
        private const val SHARE_OFF = "nav_share_off"
        private val APPS = listOf("com.carlink.app", "com.shihab.diplay")
        private const val PROVIDER = "com.shilapi.xcertplay.NavigationWidget"
        private const val HOST_ID = 2708
        private const val REQUEST = 2
        private const val KEY = "nav_widget"
    }
}
