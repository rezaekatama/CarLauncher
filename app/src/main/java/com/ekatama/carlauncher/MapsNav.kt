package com.ekatama.carlauncher

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

/** The texts of the card. [distance] is empty when Maps names none, such as at the start or while it looks for a new route. */
internal data class MapsTurn(val distance: String, val road: String, val eta: String)

private val DISTANCE = Regex("""\d+(?:[.,]\d+)?\s*(?:km|m|mi|ft|yd|mil|kaki)""", RegexOption.IGNORE_CASE)
private val CLOCK = Regex("""\b\d{1,2}[:.]\d{2}\b(?:\s*[ap]\.?m\b\.?)?""", RegexOption.IGNORE_CASE)
private val BETWEEN = Regex("""\s*[·•]\s*|\s+[-–—|]\s+""")

/** Maps puts spaces that do not break, and marks for the writing direction, between a number and its unit. */
private fun tidy(s: CharSequence?) = s?.toString().orEmpty().replace(Regex("[\\u00a0\\u2007\\u2009\\u202f\\n]"), " ")
    .replace(Regex("[\\u200e\\u200f\\u202a-\\u202e\\u2066-\\u2069]"), "").trim()

private fun pieces(s: String) = s.split(BETWEEN).filter { it.isNotEmpty() }

/** "13 min · 4.6 km · 11:55 ETA" in the order that CarLink uses: "11:55 · 4.6 km · 13 min". */
private fun trip(s: String): String {
    val all = pieces(s)
    val left = all.firstOrNull(DISTANCE::matches)
    val arrival = all.lastOrNull { it != left && CLOCK.containsMatchIn(it) }
    val clock = arrival?.let { CLOCK.find(it)?.value }
    return (listOfNotNull(clock, left) + all.filter { it != left && it != arrival }).joinToString(" · ")
}

/**
 * Reads the notification that Maps shows while it guides: "350 m" / "Jl. Sudirman" / "13 min · 4.6 km · 11:55 ETA".
 * Older versions write "350 m - Jl. Sudirman" and put the arrival in [text]. Null: not about a route.
 */
internal fun mapsTurn(title: CharSequence?, text: CharSequence?, sub: CharSequence?): MapsTurn? {
    val head = tidy(title)
    val body = tidy(text)
    val foot = tidy(sub)
    val distance = pieces(head).firstOrNull()?.takeIf(DISTANCE::matches)
    val route = pieces(foot).let { p -> p.size > 1 && p.any(DISTANCE::matches) }
    if (distance == null) return if (route) MapsTurn("", listOf(head, body).filter { it.isNotEmpty() }.joinToString(" · "), trip(foot)) else null
    val rest = head.removePrefix(distance).replaceFirst(Regex("""^\s*[-–—|·•]\s*"""), "")
    return if (rest.isEmpty()) MapsTurn(distance, body, trip(foot)) else MapsTurn(distance, rest, trip(foot.ifEmpty { body }))
}

/** CarPlay goes first, unless it has fallen silent while Maps on the head unit is guiding. */
internal fun chooseRoute(carPlay: NavInfo?, maps: NavInfo?) = carPlay?.takeIf { it.heldSince == 0L || maps == null } ?: maps

/** A view and all that is in it, by the names in the layout of the app that made it. */
internal fun namedViews(root: View): Map<String, View> = HashMap<String, View>().also { found ->
    fun visit(v: View) {
        if (v.id != View.NO_ID) runCatching { v.resources.getResourceEntryName(v.id) }.getOrNull()?.let { found[it] = v }
        if (v is ViewGroup) for (i in 0 until v.childCount) visit(v.getChildAt(i))
    }
    visit(root)
}

/**
 * The directions of Google Maps on the head unit itself, from its notification. [MediaAccessService] hands those over;
 * all of this runs on the main thread. The notification goes away with the route, so nothing here has to expire.
 */
object MapsNav {
    const val PACKAGE = "com.google.android.apps.maps"
    /** On unless it was turned off. */
    const val ON = "maps_nav"

    /** What one notification said, for finding out why there is no card. Kept in memory only. */
    class Notice(val at: Long, val key: String, val read: Boolean, val said: String)

    val notices = ArrayDeque<Notice>()
    var turn: NavInfo? = null
        private set
    var lastTurn = 0L
        private set
    var onChange: (() -> Unit)? = null

    private var key: String? = null
    private var arrow: Bitmap? = null
    private var arrowState: Drawable.ConstantState? = null

    /** [all]: every notification there is now. */
    fun start(context: Context, all: List<StatusBarNotification>) {
        if (all.none { it.key == key }) stop()
        all.forEach { posted(context, it) }
    }

    fun stop() {
        key = null
        show(null)
    }

    fun removed(n: StatusBarNotification) {
        if (n.key == key) stop()
    }

    fun posted(context: Context, n: StatusBarNotification) {
        if (n.packageName != PACKAGE || !n.isOngoing && n.notification.category != "navigation") return
        val extras = n.notification.extras
        var title = extras.getCharSequence(Notification.EXTRA_TITLE)
        var text = extras.getCharSequence(Notification.EXTRA_TEXT)
        var sub = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)
        var icon = n.notification.getLargeIcon()?.let { runCatching { it.loadDrawable(context) }.getOrNull() }
        var from = ""
        if (title.isNullOrBlank()) {
            // versions from before Android 7's own layout for this drew it themselves
            val views = drawn(context, n.notification)
            fun said(vararg names: String) = names.firstNotNullOfOrNull { (views[it] as? TextView)?.text?.takeIf(CharSequence::isNotBlank) }
            title = said("nav_title", "lockscreen_directions", "title")
            text = said("nav_description", "lockscreen_eta", "text")
            sub = said("nav_time", "header_text")
            icon = icon ?: listOf("nav_notification_icon", "right_icon", "lockscreen_notification_icon")
                .firstNotNullOfOrNull { (views[it] as? ImageView)?.drawable }
            from = "\n" + views.filterValues { it is TextView }.keys.joinToString(" ")
        }
        val now = System.currentTimeMillis()
        val read = mapsTurn(title, text, sub)
        // no distance and no trip in the one that guided until now: "Rerouting", or the driver has arrived
        val shown = read ?: if (n.key == key) MapsTurn("", tidy(title), "") else null
        note(Notice(now, n.key, read != null, "1: ${tidy(title)}\n2: ${tidy(text)}\n3: ${tidy(sub)}$from"))
        if (shown == null) return
        key = n.key
        if (read != null) lastTurn = now
        show(NavInfo(arrow(context, icon), shown.distance, shown.road, shown.eta))
    }

    private fun note(n: Notice) {
        notices.removeAll { it.key == n.key && it.read == n.read }
        notices += n
        if (notices.size > 4) notices.removeFirst()
    }

    private fun show(info: NavInfo?) {
        if (info == turn) return
        turn = info
        onChange?.invoke()
    }

    @Suppress("DEPRECATION")
    private fun drawn(context: Context, n: Notification): Map<String, View> {
        val views = n.bigContentView ?: n.contentView ?: return emptyMap()
        return runCatching { namedViews(views.apply(context, FrameLayout(context))) }.getOrDefault(emptyMap())
    }

    /** The same object for the same arrow: it comes anew with every notification. */
    private fun arrow(context: Context, icon: Drawable?): Drawable.ConstantState? {
        if (icon == null) return null
        val new = Bitmap.createBitmap(ARROW, ARROW, Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, ARROW, ARROW)
        icon.draw(Canvas(new))
        whiten(new)
        if (arrow?.sameAs(new) != true) {
            arrow = new
            arrowState = BitmapDrawable(context.resources, new).constantState
        }
        return arrowState
    }

    /** A dark arrow without a ground of its own would be lost on the blue of the card. */
    private fun whiten(b: Bitmap) {
        val p = IntArray(ARROW * ARROW)
        b.getPixels(p, 0, ARROW, 0, 0, ARROW, ARROW)
        var solid = 0
        var light = 0L
        for (c in p) if (c ushr 24 > 127) {
            solid++
            light += ((c shr 16 and 255) * 77 + (c shr 8 and 255) * 150 + (c and 255) * 29) shr 8
        }
        if (solid == 0 || solid * 2 > p.size || light / solid > 160) return
        for (i in p.indices) p[i] = p[i] or 0xFFFFFF
        b.setPixels(p, 0, ARROW, 0, 0, ARROW, ARROW)
    }

    private const val ARROW = 128
}
