package com.ekatama.carlauncher

import android.Manifest
import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.location.Location
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The whole launcher: the animated scene at the back, the UI on top. Every size below is in "design pixels" of the
 * 1672x941 concept and is converted with [Viewport.scale], so any landscape head unit gets the same layout regardless
 * of the density its firmware claims.
 */
class MainActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    private lateinit var root: FrameLayout
    private lateinit var scene: SceneView
    private lateinit var ui: FrameLayout
    private lateinit var sheet: FrameLayout
    private lateinit var catalog: AppCatalog
    private lateinit var tracker: DriveTracker
    private lateinit var weatherRepo: WeatherRepository
    private var guide: SceneryGuide? = null   // only while the scenery follows the GPS
    private var place: Location? = null
    private val cars by lazy { Cars(JSONArray(assets.open("cars.json").bufferedReader().use { it.readText() })) }
    private val cities by lazy { Cities(JSONObject(assets.open("cities.json").bufferedReader().use { it.readText() })) }
    private lateinit var media: MediaHub
    private lateinit var nav: NavHub
    private lateinit var statusMonitor: StatusMonitor
    private lateinit var btStart: BluetoothStart
    private lateinit var joltSensor: JoltSensor
    private lateinit var receiver: TyreReceiver
    private lateinit var carLights: CarLights
    private lateinit var camera: CameraScene
    private var cameraTold = false   // that 360 Viewer does not allow it
    private val slowCar = SlowCar()
    private var parking: Parking? = null   // what the cameras are asked for, null for the plain surroundings or none
    private var parkingSeen = false
    private var backing = false            // the way back is on screen
    private var resumed = false
    private val io = Executors.newSingleThreadExecutor()

    private var vp = Viewport(1672, 941)
    private var built = false
    private var textScale = 1f
    private var apps: List<AppEntry>? = null
    private var weather: Weather? = null
    private var gpsSpeed = 0f
    private var playing: NowPlaying? = null
    private var route: NavInfo? = null
    private var carPlayRoute: NavInfo? = null
    /** [route] comes from Google Maps on the head unit. */
    private var fromMaps = false
    private var askingLocation = false
    private var status = Status()
    private var sheetOpen = false
    private var permitting = false
    private var page = 0

    private lateinit var clock: TextView
    private lateinit var date: TextView
    private lateinit var weatherIcon: ImageView
    private lateinit var weatherText: TextView
    private lateinit var speedText: TextView
    private lateinit var smallClock: TextView
    private lateinit var btIcon: ImageView
    private lateinit var signalIcon: LevelView
    private lateinit var wifiIcon: LevelView
    private lateinit var art: ImageView
    private lateinit var source: ImageView
    private lateinit var title: TextView
    private lateinit var artist: TextView
    private lateinit var equalizer: EqualizerView
    private lateinit var playButton: ImageView
    private lateinit var dock: DockPager
    private lateinit var dateRow: View
    private lateinit var navCard: FrameLayout
    private lateinit var navArrow: ImageView
    private lateinit var navDistance: TextView
    private lateinit var navRoad: TextView
    private lateinit var navEta: TextView
    private lateinit var navPanel: GlassPanel
    private var dockViews: List<View> = emptyList()
    private var backViews: List<View> = emptyList()
    private var panels: List<GlassPanel> = emptyList()
    private var dateUp = 0f
    private var tyreTags: List<TextView> = emptyList()
    private var tyreButtons: List<View> = emptyList()
    private var roof: View? = null
    private var tapped: Wheel? = null
    private var alerts = List(Wheel.entries.size) { Alert.NONE }

    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = showTime()
    }
    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            apps = null
            loadApps()
            nav.refresh()
            AutoReturn.running?.findHomes()
            if (built) fillDock()
        }
    }

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        prefs = getSharedPreferences("launcher", MODE_PRIVATE)
        catalog = AppCatalog(this, prefs)
        weatherRepo = WeatherRepository(prefs) {
            weather = it
            showWeather()
        }
        tracker = DriveTracker(this, ::onGpsSpeed, ::onPlace)
        media = MediaHub(this) {
            playing = it
            showMedia()
        }
        nav = NavHub(this, prefs, { gpsSpeed }, { media.carPlay = it }) {
            carPlayRoute = it
            pickRoute()
        }
        statusMonitor = StatusMonitor(this) {
            status = it
            showStatus()
        }

        joltSensor = JoltSensor(this) { scene.jolt(it) }
        receiver = TyreReceiver(this, ::showTyres)
        carLights = CarLights(this, prefs, ::showLights)
        btStart = BluetoothStart(this, prefs, { catalog.launch(it).also { ok -> if (!ok) toast(R.string.cannot_open) } }, { built && !sheetOpen }, { status.bluetooth }) {
            // from the activity itself, some Android versions leave it behind the app that covers it
            val home = Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            runCatching { applicationContext.startActivity(home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }

        scene = SceneView(this, dress(), wantsLite())
        scene.renderer.scenery = scenery()
        scene.renderer.city = city()
        scene.onTooSlow = {
            if (prefs.getString("graphics", null) == null) {
                prefs.edit().putBoolean("measured_slow", true).apply()
                applyGraphics()
            }
        }
        camera = CameraScene(this, onCar = { applyCamera() }, onState = { s ->
            scene.update { cameraLive = s == CameraState.LIVE }
            showParking()
            if (s == CameraState.NOT_ALLOWED && !cameraTold) {
                cameraTold = true
                Toast.makeText(this, s.text, Toast.LENGTH_LONG).show()
            }
        })
        camera.stance = dress().car.stance
        scene.onCameraSurface = camera::draw
        scene.onCameraFlow = ::showParking
        ui = FrameLayout(this)
        sheet = FrameLayout(this).apply {
            visibility = View.GONE
            isClickable = true
        }
        root = FrameLayout(this).apply {
            addView(scene)
            addView(ui)
            addView(sheet)
        }
        setContentView(root)
        root.addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            val w = r - l
            val h = b - t
            if (w > 0 && h > 0 && (!built || w != vp.width || h != vp.height)) root.post { build(w, h) }
        }

        registerReceiver(
            packageReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            },
        )
        loadApps()
        applyTyres()
        if (!tracker.allowed && !prefs.getBoolean("asked_location", false)) {
            prefs.edit().putBoolean("asked_location", true).apply()
            askLocation()
        }
    }

    override fun onStart() {
        super.onStart()
        registerReceiver(
            timeReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            },
        )
        statusMonitor.start()
        weatherRepo.start()
        tracker.start()
        media.start()
        MapsNav.onChange = ::pickRoute
        MediaAccessService.refresh(this)
        nav.start()
        pickRoute()
        applyMotion()
        applyLights()
        if (built) showTime()
    }

    override fun onResume() {
        super.onResume()
        scene.onResume()
        hideBars()
        // permissions may have been granted in the system settings meanwhile
        tracker.start()
        if (playing == null) media.start()
        // not before the scene has been drawn: the question would sit on a black screen
        root.postDelayed(offerNavigation, 1500)
        btStart.resume()
        resumed = true
        if (AutoReturn.shown()) moveTaskToBack(true)
        if (permitting && sheetOpen) showSettings(settingsY)
        permitting = false
        applyShake()
        applyCamera()
    }

    override fun onPause() {
        root.removeCallbacks(offerNavigation)
        btStart.pause()
        resumed = false
        AutoReturn.hidden()
        joltSensor.stop()
        applyCamera()   // from now on 360 Viewer comes up in reverse gear itself
        scene.onPause()
        super.onPause()
    }

    override fun onStop() {
        unregisterReceiver(timeReceiver)
        carLights.watch(false)
        statusMonitor.stop()
        weatherRepo.stop()
        tracker.stop()
        media.stop()
        MapsNav.onChange = null
        nav.stop()
        camera.close()
        super.onStop()
    }

    override fun onDestroy() {
        nav.close()
        receiver.stop()
        ui.removeCallbacks(soundAgain)
        unregisterReceiver(packageReceiver)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Home pressed while already at home
        closeSheet()
        if (built) dock.goTo(0)
    }

    @Deprecated("A launcher has nowhere to go back to")
    override fun onBackPressed() = closeSheet()

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
        showParking()
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, results: IntArray) {
        if (code == NavHub.SHARE_REQUEST) {
            nav.refresh()
            if (nav.linked) closeSheet() else toast(R.string.nav_share_denied)
            return
        }
        askingLocation = false
        tracker.start()
        applyCamera()
    }

    /** The answer to [NavHub.link]. */
    @Deprecated("Fine without a support library")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        nav.answered()
        if (nav.linked) closeSheet() else nav.missing()?.let(::tellMissing)
    }

    @Suppress("DEPRECATION")
    private fun hideBars() {
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    private fun askLocation() {
        askingLocation = true
        requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1)
    }

    /** Asks once by itself as soon as CarLink is there; afterwards it is up to the settings. */
    private val offerNavigation = Runnable {
        if (askingLocation || nav.linked || prefs.getBoolean(NavHub.ASKED, false) || !nav.canLink) return@Runnable
        prefs.edit().putBoolean(NavHub.ASKED, true).apply()
        linkNavigation()
    }

    private fun linkNavigation() {
        when (nav.link()) {
            NavHub.Link.ASKING -> toast(R.string.nav_ask)
            NavHub.Link.NO_CONSENT_SCREEN -> AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.a_nav)
                .setMessage(getString(R.string.nav_adb, packageName))
                .setPositiveButton(android.R.string.ok, null)
                .show()
            NavHub.Link.LINKED -> Unit
            null -> nav.missing()?.let(::tellMissing)
        }
    }

    private fun loadApps() = io.execute {
        val list = catalog.load()
        runOnUiThread { apps = list }
    }

    // ---------------------------------------------------------------- home screen

    private fun build(w: Int, h: Int, keepSheet: Boolean = false) {
        vp = Viewport(w, h)
        built = true
        textScale = when (prefs.getString("text", null)) {
            "small" -> 0.88f
            "large" -> 1.15f
            "huge" -> 1.3f
            else -> 1f
        }
        val t = textScale
        val wider = (t - 1f).coerceAtLeast(0f) * 300f   // for the two cards with text
        ui.removeAllViews()
        if (sheetOpen && !keepSheet) closeSheet()
        val top = vp.offY          // extra height compared to the concept
        val panels = ArrayList<GlassPanel>()
        // UI space starts at the screen corner, scene space at the concept's corner
        fun glass(x: Float, y: Float, w: Float, h: Float, r: Float) =
            GlassPanel(x - vp.offX, y - vp.offY, w, h, r).also(panels::add)

        // left rail
        val k = vp.dh / 941f
        val homePanel = glass(25f, 65f * k, 97f, 177f, 34f)
        ui.addView(View(this).apply { background = accentBar() }, box(21f, 65f * k + 72f, 9f, 66f))
        rail(R.drawable.ic_home, R.string.home, 65f * k + 88.5f, 46f, homePanel) { if (::dock.isInitialized) dock.goTo(0) }
        rail(R.drawable.ic_nav, R.string.navigation, 322f * k, 48f) { openSlot(0) }
        rail(R.drawable.ic_music, R.string.music, 446f * k, 48f) { openMusic() }
        rail(R.drawable.ic_phone, R.string.phone, 576f * k, 52f) { openSlot(3) }
        rail(R.drawable.ic_settings, R.string.settings, 692f * k, 54f) { showSettings() }
        rail(R.drawable.ic_apps, R.string.apps, vp.dh - 91f, 50f) { showApps(null) }

        // clock, date, weather
        val lift = top * 0.45f
        clock = label(150f / t * t.coerceAtMost(1.15f), light = true).apply { letterSpacing = -0.03f }
        ui.addView(clock, box(212f, 80f + lift, 620f, 200f))
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        date = label(38f)
        weatherIcon = ImageView(this)
        weatherText = label(38f)
        row.addView(date)
        row.addView(weatherIcon, LinearLayout.LayoutParams(px(40f * t), px(40f * t)).apply { leftMargin = px(30f); rightMargin = px(10f) })
        row.addView(weatherText)
        ui.addView(row, box(226f, 289f - 27f * t + lift, 700f, 54f * t))
        dateRow = row
        for (v in listOf(clock, date, weatherText)) v.shaded()

        // status row
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.END }
        fun gap(v: View, w: Float, h: Float, left: Float) = bar.addView(v, LinearLayout.LayoutParams(px(w), px(h)).apply { leftMargin = px(left) })
        speedText = label(32f)
        btIcon = icon(R.drawable.ic_bluetooth)
        signalIcon = LevelView(this, wifi = false)
        wifiIcon = LevelView(this, wifi = true)
        smallClock = label(40f)
        speedText.shaded()
        smallClock.shaded()
        bar.addView(speedText)
        gap(btIcon, 42f, 42f, 26f)
        gap(signalIcon, 38f, 30f, 24f)
        gap(wifiIcon, 40f, 28f, 30f)
        bar.addView(smallClock, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = px(30f) })
        ui.addView(bar, box(vp.dw - 34f - 760f, 48f - 28f * t, 760f, 56f * t))

        // now playing
        val my = top + 377f
        val card = glass(170f, my, 510f + wider, 243f, 40f)
        ui.addView(tappable(View(this), card, title = null, click = ::openMusic), box(170f, my, 510f + wider, 243f))
        art = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, 16f * vp.scale)
            }
        }
        ui.addView(art, box(197f, my + 28f, 133f, 119f))
        source = ImageView(this)
        ui.addView(source, box(300f, my + 117f, 42f, 42f))
        title = label(28f).ellipsized()
        artist = label(25f, alpha = 0.72f).ellipsized()
        ui.addView(title, box(363f, my + 82f - 42f * t, 240f + wider, 42f * t))
        ui.addView(artist, box(363f, my + 84f, 240f + wider, 40f * t))
        equalizer = EqualizerView(this)
        equalizer.animated = !scene.lite
        ui.addView(equalizer, box(619f + wider, my + 60f, 37f, 41f))
        ui.addView(button(R.drawable.ic_prev, R.string.prev, 20f, media::previous), box(253f + wider / 2, my + 148f, 90f, 90f))
        playButton = button(R.drawable.ic_play, R.string.play_pause, 20f, media::toggle)
        ui.addView(playButton, box(395f + wider / 2, my + 143f, 100f, 100f))
        ui.addView(button(R.drawable.ic_next, R.string.next, 20f, media::next), box(534f + wider / 2, my + 148f, 90f, 90f))

        // next turn from CarPlay or Google Maps; takes the place of the big clock while there is a route
        val nh = 210f + wider * 0.35f
        val ny = my - 20f - nh
        navPanel = GlassPanel(170f - vp.offX, ny - vp.offY, 510f + wider, nh, 40f)
        navCard = FrameLayout(this)
        navArrow = ImageView(this).apply {
            background = tile(28f, 0xFF1E88E5.toInt())
            val p = px(20f)
            setPadding(p, p, p, p)
        }
        navDistance = label(60f / t * t.coerceAtMost(1.15f)).ellipsized()
        navRoad = label(29f).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        navEta = label(24f, alpha = 0.72f).ellipsized()
        navCard.addView(navArrow, box(27f, nh / 2 - 70f, 140f, 140f))
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(navDistance)
            addView(navRoad, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(4f) })
            addView(navEta, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(8f) })
        }
        navCard.addView(texts, box(193f, 0f, 300f + wider, nh))
        ui.addView(tappable(navCard, navPanel, title = null, click = ::openNavigation), box(170f, ny, 510f + wider, nh))
        dateUp = ny - 66f - (262f + lift)

        // the pressure of a tyre, next to it for a moment after a tap on it
        tyreTags = Wheel.entries.map { w ->
            val (x, y) = when (w) {
                Wheel.FRONT_LEFT -> 1420f to 606f
                Wheel.FRONT_RIGHT -> 866f to 610f
                Wheel.REAR_LEFT -> 1460f to 372f    // from here to the left, or it would not fit on the screen
                Wheel.REAR_RIGHT -> 1260f to 340f
            }
            val tag = label(26f).apply {
                gravity = Gravity.CENTER
                maxLines = 2
                visibility = View.GONE
                setPadding(px(20f), px(8f), px(20f), px(8f))
            }
            val side = if (w == Wheel.REAR_LEFT) Gravity.END else Gravity.CENTER_HORIZONTAL
            val holder = FrameLayout(this).apply { addView(tag, FrameLayout.LayoutParams(-2, -2, side or Gravity.CENTER_VERTICAL)) }
            ui.addView(holder, box(x - 200f + vp.offX, y - 60f + vp.offY, 400f, 120f))
            tag
        }
        // in reverse gear a tap on the roof shows the car from the other side; it gets its place in placeTyres()
        roof = View(this).apply {
            contentDescription = getString(R.string.turn_view)
            setOnClickListener { turnView() }
            visibility = View.GONE
            ui.addView(this, FrameLayout.LayoutParams(0, 0))
        }
        tyreButtons = Wheel.entries.map { w ->
            // left, top, width, height; the front left tyre covers part of the hidden one behind it
            val (l, up, wide, high) = when (w) {
                Wheel.FRONT_LEFT -> listOf(1120f, 482f, 200f, 176f)
                Wheel.FRONT_RIGHT -> listOf(766f, 405f, 200f, 200f)
                Wheel.REAR_LEFT -> listOf(1480f, 380f, 150f, 190f)
                Wheel.REAR_RIGHT -> listOf(1170f, 360f, 160f, 122f)
            }
            View(this).apply {
                contentDescription = getString(w.label)
                setOnClickListener { tapTyre(w) }
                ui.addView(this, box(l + vp.offX, up + vp.offY, wide, high))
            }
        }

        // dock
        val dy = top + 664f
        val dw = vp.dw - 180f - 90f
        val tile = (dw - 5 * GAP) / 6
        val tiles = List(6) { glass(180f + it * (tile + GAP), dy, tile, 180f, 38f) }
        val dots = DotsView(this, PAGES)
        dock = DockPager(this) {
            dots.position = it
            page = it.roundToInt()
        }
        ui.addView(dock, box(180f, dy, dw, 180f))
        ui.addView(dots, box(vp.dw / 2 - 62f, top + 888f, 124f, 16f))
        dockViews = listOf(dock, dots)

        // in reverse gear: the rear camera above the music, and instead of the dock what it is about
        rearView = listOf(170f, my - 20f - REAR_H, 510f + wider, REAR_H)
        val frame = FrameLayout(this).apply {
            background = tile(40f, Color.TRANSPARENT).apply { setStroke(px(2f), 0x59FFFFFF) }
            addView(label(22f).apply { setText(R.string.rear_camera); shaded() }, FrameLayout.LayoutParams(-2, -2).apply {
                leftMargin = px(28f)
                topMargin = px(22f)   // the lines on the road are below
            })
        }
        ui.addView(frame, rearView.let { (x, y, wide, high) -> box(x, y, wide, high) })
        val gear = label(60f / t).apply {
            text = "R"
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            background = tile(28f, 0xFFD93A2B.toInt())
        }
        val notice = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(gear, LinearLayout.LayoutParams(px(104f), px(104f)).apply { rightMargin = px(28f) })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(label(44f).apply { setText(R.string.reverse) })
                addView(label(26f, alpha = 0.72f).apply { setText(R.string.reverse_hint) }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(6f) })
            })
        }
        ui.addView(notice, box(170f, dy, 620f + wider, 150f))
        backViews = listOf(frame, notice)
        dockTiles = tiles
        dockTile = tile
        fillDock()

        this.panels = panels
        applyCamera()   // the rear camera has its place on this screen
        placeTyres()
        scene.update { glassTarget = 1f }
        showTime()
        showMedia()
        showRoute()
        showStatus()
        showSpeed()
        showTyres()
    }

    private var rearView: List<Float> = emptyList()
    private var dockTiles: List<GlassPanel> = emptyList()
    private var dockTile = 0f

    private fun fillDock() {
        val keep = page
        dock.removeAllViews()
        for (p in 0 until PAGES) {
            val content = FrameLayout(this)
            for (i in 0 until 6) {
                val slot = p * 6 + i
                val preset = catalog.preset(slot)
                val custom = catalog.custom(slot)?.let(catalog::describe) ?: preset?.let(catalog::describe)
                val name = custom?.first ?: getString(preset?.label ?: R.string.add)
                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    val image = ImageView(context).apply {
                        when {
                            custom != null -> setImageDrawable(custom.second)
                            preset != null -> setImageResource(preset.icon)
                            else -> {
                                setImageResource(R.drawable.ic_add)
                                alpha = 0.45f
                            }
                        }
                    }
                    addView(image, LinearLayout.LayoutParams(px(84f), px(84f)).apply { topMargin = px(26f) })
                    addView(
                        label(26f, alpha = if (custom == null && preset == null) 0.5f else 1f).ellipsized().apply {
                            text = name
                            gravity = Gravity.CENTER
                            fit(26f, dockTile - 16f)
                        },
                        LinearLayout.LayoutParams(-1, px(40f * textScale)).apply { topMargin = px(9f); leftMargin = px(8f); rightMargin = px(8f) },
                    )
                }
                tappable(item, dockTiles[i], name, click = { openSlot(slot) }) { showApps(slot) }
                content.addView(item, box(i * (dockTile + GAP), 0f, dockTile, 180f))
            }
            dock.addView(content, FrameLayout.LayoutParams(-1, -1))
        }
        dock.goTo(keep, animate = false)
    }

    // ---------------------------------------------------------------- actions

    private fun openSlot(slot: Int) {
        val custom = catalog.custom(slot)
        val preset = catalog.preset(slot)
        when {
            custom != null -> if (!nav.openCarPlay(custom.packageName) && !catalog.launch(custom)) {
                toast(R.string.cannot_open)
                showApps(slot)
            }
            preset == Preset.APPS -> showApps(null)
            preset == null -> showApps(slot)
            !catalog.launch(preset) -> {
                toast(R.string.not_found)
                showApps(slot)
            }
        }
    }

    private fun openMusic() {
        if (playing == null && !media.allowed) return openMediaAccess()
        if (media.fromCarPlay && nav.open() || nav.openCarPlay(media.packageName)) return
        if (!media.open()) openSlot(2)
    }

    private fun openNavigation() {
        val open = if (fromMaps) packageManager.getLaunchIntentForPackage(MapsNav.PACKAGE)?.let(catalog::start) == true else nav.open()
        if (!open) toast(R.string.cannot_open)
    }

    private fun openMediaAccess() {
        if (!catalog.start(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))) toast(R.string.cannot_open)
    }

    private fun toast(id: Int) = Toast.makeText(this, id, Toast.LENGTH_SHORT).show()

    // ---------------------------------------------------------------- live data

    private fun showTime() {
        if (!built) return
        val now = Date()
        val hm = SimpleDateFormat("HH:mm", Locale.US).format(now)
        clock.text = hm
        smallClock.text = hm
        date.text = SimpleDateFormat("EEE, d MMM yyyy", Locale("id", "ID")).format(now)
        showWeather()
        showLights()
    }

    /** Picks the backdrop from clock + weather, unless the user pinned one in the settings. */
    private fun sceneState(): SceneState {
        val part = prefs.getString("part", null)?.let(DayPart::valueOf) ?: DayPart.now()
        val fixed = prefs.getString("sky", null)?.let(Sky::valueOf)
        val w = weather
        return when {
            fixed != null -> SceneState(part, fixed)
            w != null -> SceneState(part, w.sky, w.rain)
            else -> SceneState(part, Sky.CLOUDY)
        }
    }

    private fun showWeather() {
        val s = sceneState()
        scene.update { setState(s) }
        if (!built) return
        val w = weather
        weatherIcon.visibility = if (w == null) View.GONE else View.VISIBLE
        weatherText.visibility = weatherIcon.visibility
        if (w != null) {
            weatherIcon.setImageResource(if (w.sky == Sky.CLEAR && DayPart.now() == DayPart.MALAM) R.drawable.wx_moon else w.sky.icon)
            weatherIcon.contentDescription = getString(w.sky.label)
            weatherText.text = getString(R.string.degrees, w.temperature.roundToInt())
        }
    }

    private fun onGpsSpeed(v: Float) {
        gpsSpeed = v
        applyMotion()
        if (slowCar.next(if (tracker.known) v * 3.6f else null, SystemClock.elapsedRealtime(), speedGate())) applyCamera()
    }

    private fun applyMotion() {
        val v = when (prefs.getString("motion", "gps")) {
            "demo" -> DEMO_KMH / 3.6f
            "still" -> 0f
            else -> gpsSpeed
        }
        if (v != scene.renderer.targetSpeed) scene.update { targetSpeed = v }   // parked: GPS keeps ticking, the picture rests
        showSpeed()
    }

    private fun applyShake() {
        val mode = prefs.getString("shake", null)
        if (mode == null && resumed) joltSensor.start() else joltSensor.stop()
        scene.update {
            road = when (mode) {
                "speed" -> SceneRenderer.Road.SMOOTH
                "demo" -> SceneRenderer.Road.BUMPY
                else -> SceneRenderer.Road.FELT
            }
        }
    }

    private fun shakeInfo(): String = when (prefs.getString("shake", null)) {
        "speed" -> getString(R.string.shake_speed_info)
        "demo" -> getString(R.string.shake_demo_info)
        "off" -> getString(R.string.shake_off_info)
        else -> when {
            !joltSensor.exists -> getString(R.string.shake_none)
            !joltSensor.alive -> getString(R.string.shake_silent)
            else -> getString(R.string.shake_info, joltSensor.takePeak())
        }
    }

    private fun applyTyres() {
        when (prefs.getString("tyres", null)) {
            "usb" -> receiver.start()
            else -> receiver.forget()
        }
        showTyres()
    }

    private val tyreLimit get() = prefs.getString("tyre_limit", null)?.toIntOrNull() ?: TYRE_LIMIT
    private val demoTyres get() = DemoTyres(prefs.getString("tyre_demo", null))

    private fun tyres(): List<Tyre?> = when (prefs.getString("tyres", null)) {
        "usb" -> receiver.tyres.toList()
        "demo" -> demoTyres.let { d -> Wheel.entries.map { d.tyre(it, tyreLimit) } }
        else -> List(Wheel.entries.size) { null }
    }

    private fun tyreText(t: Tyre) = getString(if (t.leaking) R.string.t_leaking else R.string.psi, t.psi)

    private fun showTyres() {
        val now = tyres()
        val simulated = prefs.getString("tyres", null) == "demo"
        val next = now.mapIndexed { i, t -> alertFor(t, tyreLimit, alerts[i]) }
        if (next != alerts || next != scene.renderer.alerts) {
            alerts = next
            scene.update { this.alerts = next }
        }
        soundTyres(now)
        val on = prefs.getString("tyres", null) != null
        val above = if (backing) parkView() else null
        tyreButtons.forEachIndexed { i, it ->
            it.visibility = if (on) View.VISIBLE else View.GONE
            // one behind the roof leaves the tap to that, unless there is something to say about it
            it.isClickable = above == null || next[i] != Alert.NONE || !above.underRoof(Wheel.entries[i])
        }
        tyreTags.forEachIndexed { i, tag ->
            val shown = on && tapped?.ordinal == i
            tag.visibility = if (shown) View.VISIBLE else View.GONE
            if (!shown) return@forEachIndexed
            val t = now[i]
            val value = if (t == null || t.noSignal) getString(R.string.t_silent) else tyreText(t)
            // never to be taken for the real thing
            val text = getString(Wheel.entries[i].label) + "\n" + if (simulated) getString(R.string.t_simulated, value) else value
            if (tag.text.toString() != text) tag.text = text
            tag.background = GradientDrawable().apply {
                cornerRadius = 22f * vp.scale
                setColor(0xD9141820.toInt())
                setStroke(
                    px(2.5f),
                    when (next[i]) {
                        Alert.SEVERE -> 0xFFFF4D3D.toInt()
                        Alert.LOW -> 0xFFFFCC1A.toInt()
                        Alert.NONE -> 0x80FFFFFF.toInt()
                    },
                )
            }
        }
    }

    private val tyreSound get() = prefs.getString("tyre_sound", null) != "off"
    private val soundAgain = Runnable { showTyres() }

    /** Works behind other apps too: as the home screen the launcher stays alive, and the receiver goes on. */
    private fun soundTyres(now: List<Tyre?>) {
        ui.removeCallbacks(soundAgain)
        // a simulated tyre is heard when it is tapped in the settings, not on every start
        if (prefs.getString("tyres", null) != "usb" || !tyreSound) return
        val time = SystemClock.elapsedRealtime()
        TyreSound.play(tyreAlarm.next(alerts, now.map { it != null && !it.noSignal }, time))
        tyreAlarm.due()?.let { ui.postDelayed(soundAgain, (it - time).coerceAtLeast(0)) }
    }

    private val untap = Runnable { tapTyre(null) }

    /** Shows the pressure of [w] for a while; a second tap puts it away. */
    private fun tapTyre(w: Wheel?) {
        tapped = w.takeIf { it != tapped }
        ui.removeCallbacks(untap)
        if (tapped != null) ui.postDelayed(untap, TYRE_TAG_MS)
        showTyres()
    }

    private fun tyresInfo(): String = when (prefs.getString("tyres", null)) {
        "demo" -> getString(R.string.tyres_demo_info)
        "usb" -> when (receiver.state) {
            TyreReceiver.State.OFF, TyreReceiver.State.NO_RECEIVER -> getString(R.string.tyres_no_receiver)
            TyreReceiver.State.UNKNOWN -> getString(R.string.tyres_unknown, receiver.stranger)
            TyreReceiver.State.NOT_ALLOWED -> getString(R.string.tyres_not_allowed)
            TyreReceiver.State.FAILED -> getString(R.string.tyres_failed)
            TyreReceiver.State.SILENT -> getString(R.string.tyres_silent)
            TyreReceiver.State.READING -> Wheel.entries.joinToString("  ·  ") { w ->
                val t = receiver.tyres[w.ordinal]
                val name = getString(w.label)
                when {
                    t == null || t.noSignal -> getString(R.string.t_no_signal, name)
                    else -> getString(R.string.t_reading, name, t.psi, t.celsius) + if (t.weakBattery) getString(R.string.t_battery) else ""
                }
            }
        }
        else -> getString(R.string.tyres_off_info)
    }

    private fun showSpeed() {
        if (!built) return
        speedText.visibility = if (prefs.getBoolean("show_speed", true)) View.VISIBLE else View.GONE
        // always the measured value, never the demo one
        speedText.text = getString(R.string.speed, (gpsSpeed * 3.6f).roundToInt())
    }

    private fun showStatus() {
        if (!built) return
        btIcon.visibility = if (status.bluetooth) View.VISIBLE else View.GONE
        signalIcon.visibility = if (status.signal != null) View.VISIBLE else View.GONE
        signalIcon.level = status.signal ?: 0
        wifiIcon.visibility = if (status.wifi != null) View.VISIBLE else View.GONE
        wifiIcon.level = status.wifi ?: 0
    }

    private fun showMedia() {
        if (!built) return
        val p = playing
        val linked = media.allowed
        title.text = p?.title ?: getString(if (linked) R.string.no_music else R.string.connect_music)
        artist.text = p?.artist ?: getString(if (linked) R.string.tap_to_play else R.string.connect_music_hint)
        if (p?.art != null) art.setImageBitmap(p.art) else art.setImageResource(R.drawable.ic_music_art)
        source.setImageDrawable(p?.sourceIcon)
        equalizer.playing = p?.playing == true
        playButton.setImageResource(if (p?.playing == true) R.drawable.ic_pause else R.drawable.ic_play)
    }

    private fun pickRoute() {
        val maps = MapsNav.turn
        val next = chooseRoute(carPlayRoute, maps)
        fromMaps = next != null && next === maps
        if (next == route) return
        route = next
        showRoute()
    }

    private fun showRoute() {
        if (!built) return
        val r = route
        // the distance changes every second; the glass behind it only when the card comes or goes
        val glass = if (backing) panels - dockTiles.toSet() else if (r == null) panels else panels + navPanel
        if (glass != scene.renderer.panels) scene.update { panels = glass }
        // in reverse gear the rear camera takes their place
        navCard.visibility = if (r == null || backing) View.GONE else View.VISIBLE
        clock.visibility = if (r == null && !backing) View.VISIBLE else View.INVISIBLE
        dateRow.visibility = if (backing) View.INVISIBLE else View.VISIBLE
        for (v in dockViews) v.visibility = if (backing) View.INVISIBLE else View.VISIBLE
        for (v in backViews) v.visibility = if (backing) View.VISIBLE else View.GONE
        dateRow.translationY = if (r == null) 0f else dateUp * vp.scale
        if (r == null) return
        navArrow.setImageDrawable(r.arrow?.newDrawable(resources) ?: getDrawable(R.drawable.ic_nav))
        navDistance.text = r.distance
        navDistance.visibility = if (r.distance.isEmpty()) View.GONE else View.VISIBLE
        navRoad.maxLines = if (r.distance.isEmpty()) 4 else 2
        navRoad.text = r.road
        navEta.text = r.eta
        navEta.visibility = if (r.eta.isEmpty()) View.GONE else View.VISIBLE
        navCard.alpha = if (r.heldSince != 0L) 0.75f else 1f
    }

    // ---------------------------------------------------------------- sheets

    private fun openSheet(heading: CharSequence, content: View, action: Pair<Int, () -> Unit>? = null) {
        sheetOpen = true
        sheet.removeAllViews()
        sheet.addView(label(44f).apply { text = heading }, box(96f, 44f, 1000f, 76f))
        sheet.addView(button(R.drawable.ic_close, R.string.close, 26f, ::closeSheet), box(vp.dw - 156f, 32f, 96f, 96f))
        action?.let { (text, run) ->
            sheet.addView(chip(getString(text), false) { run() }, box(vp.dw - 180f - 400f * textScale, 80f - 32f * textScale, 400f * textScale, 64f * textScale))
        }
        sheet.addView(content, box(80f, 144f, vp.dw - 160f, vp.dh - 164f))
        sheet.animate().cancel()
        sheet.visibility = View.VISIBLE
        sheet.alpha = 0f
        sheet.animate().alpha(1f).setDuration(240).withEndAction(null).start()
        ui.animate().alpha(0f).setDuration(200).withEndAction { ui.visibility = View.INVISIBLE }.start()
        scene.update {
            glassTarget = 0f
            sheetTarget = 1f
        }
        showParking()
    }

    private fun closeSheet() {
        if (!sheetOpen) return
        sheetOpen = false
        ui.animate().cancel()
        ui.visibility = View.VISIBLE
        ui.animate().alpha(1f).setDuration(260).withEndAction(null).start()
        sheet.animate().alpha(0f).setDuration(180).withEndAction {
            sheet.visibility = View.GONE
            sheet.removeAllViews()
        }.start()
        scene.update {
            glassTarget = 1f
            sheetTarget = 0f
        }
        showParking()
    }

    /** App drawer; with a [slot] it becomes the picker for that dock shortcut. */
    private fun showApps(slot: Int?) {
        if (slot == null) return pickApp(R.string.apps) { if (!catalog.launch(it)) toast(R.string.cannot_open) }
        fun assign(app: ComponentName?) {
            catalog.assign(slot, app)
            fillDock()
            closeSheet()
        }
        pickApp(R.string.pick_app, R.string.reset_slot to { assign(null) }, ::assign)
    }

    private fun pickApp(heading: Int, action: Pair<Int, () -> Unit>? = null, picked: (ComponentName) -> Unit) {
        val list = apps ?: catalog.load().also { apps = it }
        val grid = GridView(this).apply {
            numColumns = (vp.dw / 215f).toInt()
            verticalSpacing = px(14f)
            selector = tile(24f, 0x22FFFFFF)
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, 0, 0, px(30f))
            adapter = object : BaseAdapter() {
                override fun getCount() = list.size
                override fun getItem(i: Int) = list[i]
                override fun getItemId(i: Int) = i.toLong()
                override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                    val cell = old as? LinearLayout ?: LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_HORIZONTAL
                        setPadding(px(8f), px(20f), px(8f), px(16f))
                        addView(ImageView(context), LinearLayout.LayoutParams(px(92f), px(92f)))
                        addView(label(24f).ellipsized().apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, px(44f * textScale)).apply { topMargin = px(8f) })
                    }
                    (cell.getChildAt(0) as ImageView).setImageDrawable(list[i].icon)
                    (cell.getChildAt(1) as TextView).text = list[i].label
                    return cell
                }
            }
            setOnItemClickListener { _, _, i, _ -> picked(list[i].component) }
        }
        openSheet(getString(heading), grid, action)
    }

    private var settingsY = 0

    /** [at]: how far down to start, for a change that redraws the page. */
    private fun showSettings(at: Int = 0) {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val refresh = { showSettings(settingsY) }

        val names = 270f * textScale.coerceAtLeast(1f)
        val room = px(vp.dw - 160f - 16f - names)

        // as many next to each other as fit
        fun row(name: Int, options: List<Triple<String, Boolean, () -> Unit>>, perLine: Int = 9, dots: List<Int>? = null) {
            var line: LinearLayout? = null
            var used = 0
            options.forEachIndexed { i, (text, on, run) ->
                val item = chip(text, on, dots?.get(i), run)
                item.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
                val into = line?.takeIf { it.childCount <= perLine && used + item.measuredWidth <= room } ?: LinearLayout(this).also {
                    it.gravity = Gravity.CENTER_VERTICAL
                    it.addView(label(30f, alpha = 0.8f).apply { if (i == 0) setText(name) }, LinearLayout.LayoutParams(px(names), -2))
                    body.addView(it, LinearLayout.LayoutParams(-1, px((if (i == 0) 98f else 82f) * textScale)).apply { leftMargin = px(16f) })
                    line = it
                    used = 0
                }
                into.addView(item, LinearLayout.LayoutParams(-2, px(66f * textScale)).apply { rightMargin = px(14f) })
                used += item.measuredWidth + px(14f)
            }
        }

        /** A small line below an option. */
        fun hint(text: String = "", h: Float = 40f) = label(22f, alpha = 0.55f).also {
            it.text = text
            it.maxLines = 3
            it.minHeight = px(h * textScale)
            body.addView(it, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = px(16f + names) })
        }

        fun access(text: Int, ok: Boolean?, run: () -> Unit) {
            val state = when (ok) {
                null -> ""
                true -> "  ·  " + getString(R.string.on)
                false -> "  ·  " + getString(R.string.off)
            }
            body.addView(chip(getString(text) + state, false, run = run), LinearLayout.LayoutParams(px(620f * textScale), px(66f * textScale)).apply { leftMargin = px(16f + names); bottomMargin = px(14f) })
        }

        /** One preference, one chip per value. */
        fun choice(name: Int, key: String, values: List<Pair<String?, String>>, apply: () -> Unit) {
            val now = prefs.getString(key, null)
            row(name, values.map { (v, text) ->
                Triple(text, now == v) {
                    prefs.edit().putString(key, v).apply()
                    apply()
                    refresh()
                }
            })
        }

        val cameraOn = camera.found && prefs.getBoolean(CAMERA, false)
        val chosen = prefs.getString("scenery", null)
        val sceneries: List<Pair<String?, String>> = listOf(BY_PLACE to getString(R.string.auto)) + Scenery.entries.map { s -> s.key.takeIf { s != Scenery.CITY } to getString(s.label) }
        fun setCamera(v: Boolean) {
            prefs.edit().putBoolean(CAMERA, v).apply()
            cameraTold = false
            applyCamera(again = true)
        }
        row(
            R.string.s_scenery,
            sceneries.map { (key, text) ->
                Triple(text, !cameraOn && key == chosen) {
                    prefs.edit().putString("scenery", key).apply()
                    val s = scenery()
                    scene.update { this.scenery = s }
                    setCamera(false)
                    place?.let(::onPlace)
                    refresh()
                }
            } + if (camera.found) listOf(Triple(getString(R.string.l_camera), cameraOn) { setCamera(true); refresh() }) else emptyList(),
        )
        if (cameraOn) {
            val otherwise = getString(R.string.camera_else, sceneries.firstOrNull { it.first == chosen }?.second ?: getString(Scenery.CITY.label))
            val seen = hint(h = 48f)
            seen.post(object : Runnable {
                override fun run() {
                    seen.text = "${getString((camera.state ?: CameraState.STARTING).text)}. $otherwise"
                    if (seen.isAttachedToWindow) seen.postDelayed(this, 1_000)
                }
            })
        }
        if (camera.found) {
            val auto = prefs.getBoolean(AUTO_360, false)
            fun setAuto(v: Boolean) {
                prefs.edit().putBoolean(AUTO_360, v).apply()
                if (v && !auto) {
                    // what comes back at speed: the scenery of the place
                    prefs.edit().putString("scenery", BY_PLACE).apply()
                    val s = scenery()
                    scene.update { this.scenery = s }
                    setCamera(false)
                    place?.let(::onPlace)
                    if (!tracker.allowed) askLocation()
                } else applyCamera(again = true)
                refresh()
            }
            row(R.string.s_auto_360, listOf(Triple(getString(R.string.turned_off), !auto) { setAuto(false) }, Triple(getString(R.string.turned_on), auto) { setAuto(true) }))
            if (auto) {
                val values = ArrayList<Pair<TextView, (SpeedGate) -> Int>>()
                fun show() = values.forEach { (v, of) -> v.text = getString(R.string.speed, of(speedGate())) }
                fun limit(name: Int, of: (SpeedGate) -> Int, change: (SpeedGate, Int) -> SpeedGate) {
                    fun step(by: Int) = chip(if (by < 0) "−" else "+", false) {
                        val next = speedGate().let { change(it, of(it) + by) }
                        prefs.edit().putInt("auto_360_on", next.on).putInt("auto_360_off", next.off).apply()
                        show()
                    }
                    val value = label(30f).apply { gravity = Gravity.CENTER }
                    values += value to of
                    body.addView(LinearLayout(this).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        addView(label(30f, alpha = 0.8f).apply { setText(name) }, LinearLayout.LayoutParams(px(names), -2))
                        addView(step(-SpeedGate.STEP), LinearLayout.LayoutParams(px(100f * textScale), px(66f * textScale)))
                        addView(value, LinearLayout.LayoutParams(px(220f * textScale), -2))
                        addView(step(SpeedGate.STEP), LinearLayout.LayoutParams(px(100f * textScale), px(66f * textScale)))
                    }, LinearLayout.LayoutParams(-1, px(82f * textScale)).apply { leftMargin = px(16f) })
                }
                limit(R.string.auto_360_on, SpeedGate::on, SpeedGate::withOn)
                limit(R.string.auto_360_off, SpeedGate::off, SpeedGate::withOff)
                show()
                choice(R.string.auto_360_back, "auto_360_view", listOf(null to getString(R.string.from_front), FROM_BEHIND to getString(R.string.from_behind))) { applyCamera() }
                val seen = hint(h = 48f)
                seen.post(object : Runnable {
                    override fun run() {
                        seen.text = autoInfo()
                        if (seen.isAttachedToWindow) seen.postDelayed(this, 1_000)
                    }
                })
            }
        }
        if (guide != null || Scenery.of(prefs.getString("scenery", null)) == Scenery.CITY) {
            val fixed = prefs.getString("city", null)
            row(
                R.string.s_city,
                listOf(
                    Triple(getString(R.string.city_here, cities[prefs.getString("city_seen", Cities.FIRST)].name), fixed == null) { pickCity(null, refresh) },
                    Triple(if (fixed == null) getString(R.string.city_pick) else cities[fixed].name, fixed != null) { askCity(refresh) },
                ),
            )
        }
        guide?.let { g ->
            val text = if (g.found) getString(R.string.scenery_here, getString((g.scenery ?: Scenery.CITY).label)) else getString(R.string.scenery_wait)
            hint(text)
        }
        val car = cars[prefs.getString("car", null)]
        choice(R.string.s_car, "car", cars.all.map { it.key.takeIf { k -> k != cars.all[0].key } to it.name }, ::applyDress)
        val colour = car.colour(prefs.getString("colour_${car.key}", null))
        row(R.string.s_colour, car.colours.map { c ->
            Triple(c.name, c == colour) {
                prefs.edit().putString("colour_${car.key}", c.key).apply()
                applyDress()
                refresh()
            }
        }, perLine = 3, dots = car.colours.map { it.sample })
        row(R.string.s_plate, listOf(Triple(plateText(prefs.getString("plate", null)), false) { askPlate { refresh() } }))
        choice(
            R.string.s_plate_kind, "plate_kind",
            listOf(null to getString(R.string.auto), PLATE_WHITE to getString(R.string.plate_white), PLATE_EV to getString(R.string.plate_ev)), ::applyDress,
        )
        choice(R.string.s_time, "part", listOf(null to getString(R.string.auto)) + DayPart.entries.map { it.name to getString(it.label) }, ::showWeather)
        choice(R.string.s_weather, "sky", listOf(null to getString(R.string.auto)) + Sky.entries.map { it.name to getString(it.label) }, ::showWeather)
        hint(weatherInfo())
        choice(
            R.string.s_motion, "motion",
            listOf(null to getString(R.string.gps), "demo" to getString(R.string.demo, DEMO_KMH), "still" to getString(R.string.still)), ::applyMotion,
        )
        val lights = prefs.getString("lights", null)
        fun setLights(v: String?) {
            prefs.edit().putString("lights", v).apply()
            applyLights()
            refresh()
        }
        row(
            R.string.s_lights,
            listOf(
                Triple(getString(R.string.auto), lights == null) { setLights(null) },
                Triple(getString(R.string.lights_car), lights == "car") { if (carLights.sign == null) learnLights(refresh) else setLights("car") },
                Triple(getString(R.string.lights_clock), lights == "clock") { setLights("clock") },
                Triple(getString(R.string.turned_on), lights == "on") { setLights("on") },
            ) + if (lights == "car") listOf(Triple(getString(R.string.lights_again), false) { learnLights(refresh) }) else emptyList(),
        )
        if (lights == "clock") {
            val hours = lightHours()
            fun at(name: Int, key: String, minute: Int) = Triple(getString(name, hm(minute)), false) {
                TimePickerDialog(this, android.R.style.Theme_Material_Dialog_Alert, { _, h, m ->
                    prefs.edit().putInt(key, h * 60 + m).apply()
                    showLights()
                    refresh()
                }, minute / 60, minute % 60, true).show()
            }
            row(R.string.s_lights_hours, listOf(at(R.string.lights_from, "lights_from", hours.from), at(R.string.lights_to, "lights_to", hours.to)))
        }
        val lit = hint()
        lit.post(object : Runnable {
            override fun run() {
                lit.text = lightsInfo()
                if (lit.isAttachedToWindow) lit.postDelayed(this, 1_000)
            }
        })
        choice(
            R.string.s_shake, "shake",
            listOf(
                null to getString(R.string.shake_sensor), "speed" to getString(R.string.shake_speed),
                "demo" to getString(R.string.shake_demo), "off" to getString(R.string.shake_off),
            ),
            ::applyShake,
        )
        val felt = hint()
        felt.post(object : Runnable {
            override fun run() {
                felt.text = shakeInfo()
                if (felt.isAttachedToWindow) felt.postDelayed(this, 1_000)
            }
        })
        choice(
            R.string.s_tyres, "tyres",
            listOf(null to getString(R.string.tyres_off), "usb" to getString(R.string.tyres_usb), "demo" to getString(R.string.tyres_demo)),
            ::applyTyres,
        )
        val tyreMode = prefs.getString("tyres", null)
        if (tyreMode == "demo") {
            val demo = demoTyres
            fun side(name: Int, w: Wheel) =
                Triple(getString(R.string.t_demo, getString(name), tyreText(demo.tyre(w, tyreLimit))), demo.levels[w.ordinal] != 0) {
                    prefs.edit().putString("tyre_demo", demo.next(w)).apply()
                    showTyres()
                    if (tyreSound) TyreSound.play(alerts[w.ordinal])
                    refresh()
                }
            row(R.string.s_tyres_front, listOf(side(R.string.t_left, Wheel.FRONT_LEFT), side(R.string.t_right, Wheel.FRONT_RIGHT)))
            row(R.string.s_tyres_rear, listOf(side(R.string.t_left, Wheel.REAR_LEFT), side(R.string.t_right, Wheel.REAR_RIGHT)))
        }
        val air = hint()
        air.post(object : Runnable {
            override fun run() {
                air.text = tyresInfo()
                if (air.isAttachedToWindow) air.postDelayed(this, 1_000)
            }
        })
        if (tyreMode != null) {
            row(R.string.s_tyres_limit, listOf(26, 28, 30, 32).map { psi ->
                Triple(getString(R.string.psi, psi), psi == tyreLimit) {
                    prefs.edit().putString("tyre_limit", "$psi").apply()
                    showTyres()
                    refresh()
                }
            } + if (tyreMode == "usb") listOf(Triple(getString(R.string.tyres_retry), false) { receiver.retry() }) else emptyList())
            fun sound(name: Int, value: String?) = Triple(getString(name), prefs.getString("tyre_sound", null) == value) {
                prefs.edit().putString("tyre_sound", value).apply()
                showTyres()
                refresh()
            }
            row(R.string.s_tyres_sound, listOf(
                sound(R.string.turned_on, null), sound(R.string.tyres_off, "off"),
                Triple(getString(R.string.tyres_try_low), false) { TyreSound.play(Alert.LOW) },
                Triple(getString(R.string.tyres_try_severe), false) { TyreSound.play(Alert.SEVERE) },
            ))
        }
        choice(
            R.string.s_graphics, "graphics",
            listOf(null to getString(R.string.auto), "lite" to getString(R.string.lite), "full" to getString(R.string.full)),
        ) {
            // choosing "auto" again gives the full picture another chance
            prefs.edit().remove("measured_slow").apply()
            applyGraphics()
        }
        hint(graphicsInfo())
        choice(
            R.string.s_text, "text",
            listOf("small" to getString(R.string.text_small), null to getString(R.string.text_normal), "large" to getString(R.string.text_large), "huge" to getString(R.string.text_huge)),
        ) { build(vp.width, vp.height, keepSheet = true) }
        val shown = prefs.getBoolean("show_speed", true)
        fun setShown(v: Boolean) {
            prefs.edit().putBoolean("show_speed", v).apply()
            showSpeed()
            refresh()
        }
        row(R.string.s_speed, listOf(Triple(getString(R.string.show), shown) { setShown(true) }, Triple(getString(R.string.hide), !shown) { setShown(false) }))
        if (Build.VERSION.SDK_INT >= 26) {
            val on = prefs.getBoolean(MediaAccessService.RESUME, false)
            fun set(v: Boolean) {
                prefs.edit().putBoolean(MediaAccessService.RESUME, v).apply()
                MediaAccessService.refresh(this)
                refresh()
            }
            row(R.string.s_resume, listOf(Triple(getString(R.string.turned_off), !on) { set(false) }, Triple(getString(R.string.turned_on), on) { set(true) }))
            hint(resumeInfo(on))
            val out = prefs.getString(SoundOut.HERE, null)
            fun setOut(v: String?) {
                prefs.edit().putString(SoundOut.HERE, v).apply()
                MediaAccessService.refresh(this)
                refresh()
            }
            row(R.string.s_sound, listOf(
                Triple(getString(R.string.sound_system), out == null) { setOut(null) },
                Triple(getString(R.string.sound_here), out != null) { setOut("phone") },
                Triple(getString(R.string.sound_bt), false) { catalog.start(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
            ))
            val heard = hint()
            heard.post(object : Runnable {
                override fun run() {
                    heard.text = soundInfo()
                    if (heard.isAttachedToWindow) heard.postDelayed(this, 1_000)
                }
            })
        }
        val btApp = btStart.app?.let(catalog::describe)?.first
        fun pickBt() = pickApp(R.string.pick_bt) {
            btStart.app = it
            btStart.on = true
            refresh()
        }
        row(
            R.string.s_bt,
            listOf(
                Triple(getString(R.string.turned_off), !btStart.on) { btStart.on = false; refresh() },
                Triple(getString(R.string.turned_on), btStart.on) { if (btApp == null) pickBt() else { btStart.on = true; refresh() } },
                Triple(getString(R.string.bt_app, btApp ?: getString(R.string.bt_none)), false, ::pickBt),
            ) + if (btStart.on) listOf(Triple(getString(R.string.bt_try), false) { closeSheet(); btStart.open() }) else emptyList(),
        )
        hint(if (btStart.on && btStart.lastOpened != 0L) getString(R.string.bt_last, DateFormat.format("HH:mm", btStart.lastOpened)) else getString(R.string.bt_hint))

        body.addView(View(this), LinearLayout.LayoutParams(1, px(16f)))
        access(R.string.a_launcher, isDefaultHome()) {
            if (!catalog.start(Intent(Settings.ACTION_HOME_SETTINGS))) catalog.start(Intent(Settings.ACTION_SETTINGS))
        }
        access(R.string.a_back, AutoReturn.allowed(this)) {
            if (!AutoReturn.allowed(this)) askReturn() else if (AutoReturn.turnOff()) refresh() else openAccessibility()
        }
        hint(returnInfo(), 48f)
        access(R.string.a_music, media.allowed, ::openMediaAccess)
        val missing = nav.missing()
        access(R.string.a_nav, nav.linked && missing == null) {
            if (missing != null && (missing != NavMissing.NOT_OFFERED || nav.failed)) return@access tellMissing(missing)
            if (nav.linked) nav.unlink() else linkNavigation()
            refresh()
        }
        hint(if (missing != null) getString(missing.text) else navInfo(), 48f)
        if (nav.linked) {
            choice(R.string.nav_check, NavHub.CHECK, listOf("2" to 2, null to 5, "10" to 10).map { (v, s) -> v to getString(R.string.seconds, s) }) {}
            hint(getString(R.string.nav_check_hint), 48f)
            access(R.string.nav_history, null, ::showNavHistory)
        }
        if (packageManager.getLaunchIntentForPackage(MapsNav.PACKAGE) != null) {
            val on = prefs.getBoolean(MapsNav.ON, true)
            access(R.string.a_maps, on && media.allowed) {
                if (on && !media.allowed) return@access openMediaAccess()
                prefs.edit().putBoolean(MapsNav.ON, !on).apply()
                MediaAccessService.refresh(this)
                refresh()
            }
            hint(mapsInfo(on), 48f)
            if (on && media.allowed) access(R.string.maps_history, null, ::showMapsHistory)
        }
        access(R.string.a_location, tracker.allowed) {
            if (!tracker.allowed && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) && prefs.getBoolean("asked_twice", false)) {
                catalog.start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName")))
            } else {
                prefs.edit().putBoolean("asked_twice", true).apply()
                askLocation()
            }
        }
        access(R.string.a_system, null) { catalog.start(Intent(Settings.ACTION_SETTINGS)) }
        hint(getString(R.string.credit), 50f)

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(body)
            setOnScrollChangeListener { _, _, y, _, _ -> settingsY = y }
        }
        settingsY = at
        scroll.post { scroll.scrollTo(0, at) }
        val open = sheetOpen
        openSheet(getString(R.string.settings), scroll)
        if (open) {
            sheet.animate().cancel()
            sheet.alpha = 1f
        }
    }

    private fun dress(): Dress {
        val car = cars[prefs.getString("car", null)]
        return Dress(
            car, car.colour(prefs.getString("colour_${car.key}", null)), plateText(prefs.getString("plate", null)),
            blueStrip(prefs.getString("plate_kind", null), car),
        )
    }

    private fun applyDress() {
        val d = dress()
        scene.update { dress = d }
        camera.stance = d.car.stance
        applyCamera()
        placeTyres()
    }

    /** The surroundings from 360 Viewer instead of the scenery, if it is there and the user wants them. */
    private fun applyCamera(again: Boolean = false) {
        if (!built) return
        val found = camera.found
        camera.watch(found && resumed && autoCan(), parkingSeen && uncovered())
        val d = dress()
        val next = if (!found || !autoCan() || !camera.knowsParking || !slowCar.slow && !camera.reversing) null else Parking(
            if (prefs.getString("auto_360_view", null) == FROM_BEHIND) ParkView.FROM_BEHIND else ParkView.FROM_FRONT,
            d.colour.solid, d.plate, rearView,
        )
        val on = resumed && (next != null || found && prefs.getBoolean(CAMERA, false))
        // the other kind of picture gets a surface of its own
        if (!on || (next == null) != (parking == null)) camera.stop()
        parking = next
        if (on) camera.start(again)
        val back = camera.reversing
        scene.update {
            parking = next
            reversing = back
            cameraWanted = on
        }
        showParking()
    }

    /** Auto 360 is wanted and has what it needs, apart from 360 Viewer. */
    private fun autoCan() = prefs.getBoolean(AUTO_360, false) && dress().car.solid && tracker.allowed

    private fun speedGate() = SpeedGate().run { SpeedGate(prefs.getInt("auto_360_on", on), prefs.getInt("auto_360_off", off)) }

    private fun uncovered() = !sheetOpen && hasWindowFocus()

    /** What changes with the car among the camera pictures, as soon as they are there and when they fail. */
    private fun showParking() {
        if (!built) return
        val seen = resumed && parking != null && camera.state == CameraState.LIVE && scene.cameraFlows
        val back = seen && camera.reversing
        val moved = seen != parkingSeen || back != backing
        parkingSeen = seen
        backing = back
        camera.watch(resumed && autoCan() && camera.found, seen && uncovered())
        if (!moved) return
        placeTyres()
        showTyres()
        showRoute()
    }

    private fun autoInfo(): String {
        val s = camera.state
        return when {
            !dress().car.solid -> getString(R.string.auto_360_car)
            !tracker.allowed -> getString(R.string.auto_360_location)
            s == CameraState.NOT_ALLOWED -> getString(s.text)
            !camera.knowsParking -> getString(R.string.auto_360_update)
            parking == null -> getString(R.string.auto_360_fast, speedGate().on)
            s == CameraState.LIVE -> getString(if (camera.demo) R.string.auto_360_demo else R.string.auto_360_live)
            else -> getString((s ?: CameraState.STARTING).text)
        }
    }

    private fun parkView() = parking?.reverse?.takeIf { backing } ?: ParkView.AHEAD

    /** From above its front to above its back, or the other way round, as in the settings. */
    private fun turnView() {
        if (!backing) return
        val behind = prefs.getString("auto_360_view", null) == FROM_BEHIND
        prefs.edit().putString("auto_360_view", if (behind) null else FROM_BEHIND).apply()
        applyCamera()
        placeTyres()
        showTyres()
    }

    /** They were put where an Ayla has its tyres; other cars have them elsewhere, and so has the one among the camera pictures. */
    private fun placeTyres() {
        roof?.visibility = if (backing) View.VISIBLE else View.GONE
        if (parkingSeen) {
            val view = parkView()
            if (backing) roof?.run {
                val (l, up, r, low) = view.roof
                layoutParams = FrameLayout.LayoutParams(px(r - l), px(low - up)).apply {
                    leftMargin = px(l + vp.offX)
                    topMargin = px(up + vp.offY)
                }
            }
            for (i in Wheel.entries.indices) {
                val (x, y) = view.tyres[i].run { x to y }
                fun View.centre(atY: Float) {
                    val p = layoutParams as FrameLayout.LayoutParams
                    translationX = (x + vp.offX) * vp.scale - p.leftMargin - p.width / 2f
                    translationY = (atY + vp.offY) * vp.scale - p.topMargin - p.height / 2f
                }
                tyreButtons.getOrNull(i)?.centre(y)
                (tyreTags.getOrNull(i)?.parent as? View)?.centre(y - 90f)
            }
            return
        }
        val car = dress().car.stance
        Wheel.entries.forEachIndexed { i, w ->
            val ayla = TyreShape.of(w)
            val here = TyreShape.of(w, car)
            val dx = (here.x - ayla.x) * vp.scale
            val dy = (here.y - ayla.y) * vp.scale
            tyreButtons.getOrNull(i)?.run { translationX = dx; translationY = dy }
            // the front one is just above the dock already
            (tyreTags.getOrNull(i)?.parent as? View)?.run { translationX = dx; translationY = min(0f, dy) }
        }
    }

    private fun askPlate(done: () -> Unit) {
        val field = EditText(this).apply {
            setText(plateText(prefs.getString("plate", null)))
            setSelectAllOnFocus(true)   // typing replaces the old number
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            // keep the field next to its buttons instead of a full-screen keyboard
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            filters = arrayOf(InputFilter.LengthFilter(14))
        }
        fun save() {
            val plate = plateText(field.text.toString())
            prefs.edit().putString("plate", plate).apply()
            applyDress()
            done()
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val dialog = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.s_plate)
            .setView(FrameLayout(this).apply { setPadding(pad, pad / 2, pad, 0); addView(field) })
            .setPositiveButton(R.string.save) { _, _ -> save() }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        field.setOnEditorActionListener { _, _, _ ->
            save()
            dialog.dismiss()
            true
        }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialog.show()
    }

    private fun wantsLite() = when (prefs.getString("graphics", null)) {
        "lite" -> true
        "full" -> false
        else -> prefs.getBoolean("measured_slow", false) || isWeakDevice()
    }

    private fun isWeakDevice(): Boolean {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        return isWeak(am.isLowRamDevice, mem.totalMem, Runtime.getRuntime().availableProcessors())
    }

    private fun applyGraphics() {
        scene.lite = wantsLite()
        equalizer.animated = !scene.lite
    }

    /** What the background really does on this device; only a head unit itself can tell. */
    private fun resumeInfo(on: Boolean): String {
        if (!on) return getString(R.string.resume_hint)
        if (!media.allowed) return getString(R.string.resume_access)
        val resume = MediaAccessService.autoResume
        fun time(t: Long) = DateFormat.format("HH:mm", t)
        return when {
            resume == null || resume.lastVoice == 0L -> getString(R.string.resume_waiting)
            resume.lastResume == 0L -> getString(R.string.resume_voice, time(resume.lastVoice))
            else -> getString(R.string.resume_done, time(resume.lastVoice), time(resume.lastResume))
        }
    }

    @TargetApi(26)
    private fun soundInfo(): String = getString(when {
        prefs.getString(SoundOut.HERE, null) == null -> R.string.sound_hint
        !media.allowed -> R.string.resume_access
        else -> when (MediaAccessService.soundOut?.way) {
            SoundOut.Way.NO_BLUETOOTH -> R.string.sound_no_bt
            SoundOut.Way.PHONE -> R.string.sound_ok
            SoundOut.Way.BLUETOOTH -> R.string.sound_still_bt
            SoundOut.Way.NOTHING_PLAYS, null -> R.string.sound_waiting
        }
    })

    private fun navText(s: NavState) = getString(when (s) {
        NavState.SILENT -> R.string.nav_silent
        NavState.NEVER_DRAWN -> R.string.nav_never
        NavState.UNREADABLE -> R.string.nav_unreadable
        NavState.NO_CARPLAY -> R.string.nav_no_carplay
        NavState.NO_TURNS -> R.string.nav_no_turns
        NavState.ROUTE -> R.string.nav_route
    })

    /** Fits on one screen, so a photo of it tells the whole story. */
    private fun showNavHistory() {
        val lines = nav.history.takeLast(12).asReversed().joinToString("\n") { (t, s) -> "${DateFormat.format("HH:mm:ss", t)}  ${navText(s)}" }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.nav_history)
            .setMessage(lines.ifEmpty { getString(R.string.nav_history_none) })
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun mapsInfo(on: Boolean): String = when {
        !on -> getString(R.string.maps_off)
        !media.allowed -> getString(R.string.maps_no_access)
        MapsNav.turn != null -> getString(R.string.maps_route)
        MapsNav.lastTurn != 0L -> getString(R.string.maps_waiting) + getString(R.string.nav_last, DateFormat.format("HH:mm", MapsNav.lastTurn))
        MapsNav.notices.isNotEmpty() -> getString(R.string.maps_unreadable)
        else -> getString(R.string.maps_waiting)
    }

    /** What Maps really wrote, for a photo when the card is wrong. */
    private fun showMapsHistory() {
        val lines = MapsNav.notices.asReversed().joinToString("\n\n") {
            "${DateFormat.format("HH:mm:ss", it.at)}  ${getString(if (it.read) R.string.maps_read else R.string.maps_not_read)}\n${it.said}"
        }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.maps_history)
            .setMessage(lines.ifEmpty { getString(R.string.maps_history_none) })
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun tellMissing(missing: NavMissing) {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.a_nav)
            .setMessage(getString(missing.text) + "\n\n" + nav.facts())
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun navInfo(): String {
        if (!nav.linked) return getString(R.string.nav_off)
        val now = navText(nav.state)
        return if (nav.lastTurn == 0L) now else now + getString(R.string.nav_last, DateFormat.format("HH:mm", nav.lastTurn))
    }

    /** The scenery to show now. Following the GPS starts with the one from last time. */
    private fun scenery(): Scenery {
        val key = prefs.getString("scenery", null)
        if (key != BY_PLACE) {
            guide = null
            return Scenery.of(key)
        }
        val g = guide ?: run {
            val places = PlaceMap(assets.open("places.bin").use { it.readBytes() })
            val map = SceneryMap(places, cities, JSONObject(assets.open("scenery.json").bufferedReader().use { it.readText() }))
            SceneryGuide(map::at, prefs.getString("scenery_seen", null)?.let(Scenery::of))
        }
        guide = g
        return g.scenery ?: Scenery.CITY
    }

    /** Whose skyline to show in the city: the chosen one, or the last one the car was in. */
    private fun city(): String = prefs.getString("city", null) ?: prefs.getString("city_seen", null) ?: Cities.FIRST

    private fun pickCity(key: String?, done: () -> Unit) {
        prefs.edit().putString("city", key).apply()
        val c = city()
        scene.update { city = c }
        done()
    }

    private fun askCity(done: () -> Unit) {
        val all = cities.all.sortedBy { it.name }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.s_city)
            .setSingleChoiceItems(all.map { it.name }.toTypedArray(), all.indexOfFirst { it.key == city() }) { dialog, i ->
                dialog.dismiss()
                pickCity(all[i].key, done)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun onPlace(l: Location) {
        place = l
        weatherRepo.moved(l)
        val seen = prefs.getString("city_seen", null)
        val here = cities.at(l.latitude, l.longitude, seen).key
        if (here != seen) {
            prefs.edit().putString("city_seen", here).apply()
            val c = city()
            scene.update { city = c }
        }
        val g = guide ?: return
        if (!g.moved(l.elapsedRealtimeNanos / 1_000_000, l.latitude, l.longitude)) return
        val s = g.scenery ?: return
        prefs.edit().putString("scenery_seen", s.key).apply()
        scene.update { scenery = s }
    }

    private fun weatherInfo(): String {
        val w = weather ?: return getString(R.string.weather_none)
        return getString(R.string.weather_seen, getString(w.sky.label), w.station, w.km, DateFormat.format("HH:mm", w.time))
    }

    private fun graphicsInfo(): String {
        val mode = getString(if (scene.lite) R.string.lite else R.string.full)
        val size = "${scene.surfaceWidth}×${scene.surfaceHeight}"
        return if (scene.fps > 0) getString(R.string.graphics_info, mode, size, scene.fps) else getString(R.string.graphics_idle, mode, size)
    }

    private fun applyLights() {
        carLights.watch(prefs.getString("lights", null) == "car")
        showLights()
    }

    private fun showLights() {
        val on = when (prefs.getString("lights", null)) {
            "car" -> carLights.lit
            "clock" -> lightsByClock()
            "on" -> true
            else -> null
        }
        scene.update { headlights = on }
    }

    private fun lightHours() = LightHours().run { LightHours(prefs.getInt("lights_from", from), prefs.getInt("lights_to", to)) }

    private fun lightsByClock() = Calendar.getInstance().run { lightHours().lit(get(Calendar.HOUR_OF_DAY) * 60 + get(Calendar.MINUTE)) }

    private fun hm(minute: Int) = String.format(Locale.US, "%02d.%02d", minute / 60, minute % 60)

    private fun lightsInfo(): String {
        val sign = carLights.sign
        return when (prefs.getString("lights", null)) {
            "on" -> getString(R.string.lights_on_info)
            "clock" -> getString(R.string.lights_clock_info, getString(if (lightsByClock()) R.string.lights_lit else R.string.lights_dark))
            "car" -> when {
                sign == null || carLights.value == null -> getString(R.string.lights_lost)
                else -> getString(R.string.lights_info, getString(if (carLights.lit == true) R.string.lights_lit else R.string.lights_dark), sign.key.substringAfter(':'), carLights.value)
            }
            else -> getString(R.string.lights_auto_info)
        }
    }

    /** Has the driver switch the lights off, on and off again, and looks for what follows them. [seen]: the steps so far. */
    private fun learnLights(done: () -> Unit, seen: List<Map<String, String>> = emptyList()) {
        if (isFinishing) return
        if (seen.size < 3) {
            AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(getString(R.string.lights_step, seen.size + 1))
                .setMessage(listOf(R.string.lights_step_off, R.string.lights_step_on, R.string.lights_step_back)[seen.size])
                .setPositiveButton(R.string.lights_next) { _, _ -> io.execute { carLights.snapshot().let { runOnUiThread { learnLights(done, seen + it) } } } }
                .setNegativeButton(android.R.string.cancel, null)
                .setCancelable(false)
                .show()
            return
        }
        val found = LightSign.find(seen[0], seen[1], seen[2])
        if (found.isNotEmpty()) {
            carLights.sign = found[0]
            prefs.edit().putString("lights", "car").apply()
            applyLights()
        }
        val list = found.take(6).joinToString("\n") { "${it.key}: ${it.off} → ${it.on}" }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(if (found.isEmpty()) R.string.lights_none else R.string.lights_found)
            .setMessage(if (found.isEmpty()) getString(R.string.lights_none_text, seen[1].size) else getString(R.string.lights_found_text, list))
            .setPositiveButton(android.R.string.ok, null)
            .show()
        done()
    }

    /** Android warns in strong words on its own screen, so this says first what it is for. */
    private fun askReturn() {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.a_back)
            .setMessage(R.string.back_ask)
            .setPositiveButton(R.string.back_open) { _, _ -> openAccessibility() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun openAccessibility() {
        permitting = catalog.start(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        if (!permitting) toast(R.string.back_no_screen)
    }

    private fun returnInfo(): String {
        val service = AutoReturn.running
        return when {
            !AutoReturn.allowed(this) -> getString(R.string.back_hint)
            service == null -> getString(R.string.back_stopped)
            !isDefaultHome() -> getString(R.string.back_not_default)
            service.paused -> getString(R.string.back_paused)
            AutoReturn.lastReturn == 0L -> getString(R.string.back_ready)
            else -> getString(R.string.back_done, DateFormat.format("HH:mm", AutoReturn.lastReturn), AutoReturn.returns)
        }
    }

    // ---------------------------------------------------------------- view helpers

    private fun px(v: Float) = (v * vp.scale).roundToInt()

    private fun box(x: Float, y: Float, w: Float, h: Float) = FrameLayout.LayoutParams(px(w), px(h)).apply {
        leftMargin = px(x)
        topMargin = px(y)
    }

    /** For text right on the scenery: bright clouds and shop windows pass behind it. */
    private fun TextView.shaded() = setShadowLayer(px(12f).toFloat(), 0f, px(1f).toFloat(), 0xE6000000.toInt())

    private fun label(size: Float, light: Boolean = false, alpha: Float = 1f) = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size * textScale * vp.scale)
        setTextColor(Color.WHITE)
        typeface = Typeface.create(if (light) "sans-serif-light" else "sans-serif", Typeface.NORMAL)
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
        maxLines = 1
        this.alpha = alpha
    }

    /** Large text of a name that would be cut off is made smaller again, but not below [size], its normal one. */
    private fun TextView.fit(size: Float, width: Float) {
        val wide = paint.measureText(text.toString()) * 1.03f   // letters do not shrink evenly
        if (wide > px(width)) setTextSize(TypedValue.COMPLEX_UNIT_PX, (textSize * px(width) / wide).coerceIn(minOf(size * vp.scale, textSize), textSize))
    }

    private fun TextView.ellipsized() = apply {
        setSingleLine()
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun icon(res: Int) = ImageView(this).apply { setImageResource(res) }

    private fun tile(radius: Float, color: Int) = GradientDrawable().apply {
        cornerRadius = radius * vp.scale
        setColor(color)
    }

    private fun accentBar(): Drawable = GradientDrawable().apply {
        cornerRadius = 5f * vp.scale
        setColor(getColor(R.color.accent))
        setStroke(px(2f), 0x5535B4FF)
    }

    /** [dot]: a colour to show in front of the text. */
    private fun chip(text: String, on: Boolean, dot: Int? = null, run: () -> Unit): TextView = label(27f).apply {
        this.text = text
        if (dot != null) {
            val d = tile(17f, dot).apply {
                setStroke(px(2f), if (on) 0x66000000 else 0x99FFFFFF.toInt())
                setBounds(0, 0, px(34f), px(34f))
            }
            setCompoundDrawables(d, null, null, null)
            compoundDrawablePadding = px(14f)
        }
        gravity = Gravity.CENTER
        setPadding(px(30f), 0, px(30f), 0)
        setTextColor(if (on) 0xFF10141E.toInt() else Color.WHITE)
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), tile(33f * textScale, if (on) 0xCCFFFFFF.toInt() else 0x44FFFFFF))
            addState(intArrayOf(), tile(33f * textScale, if (on) 0xF2FFFFFF.toInt() else 0x1FFFFFFF))
        }
        isSelected = on
        setOnClickListener { run() }
    }

    private fun button(res: Int, name: Int, pad: Float, run: () -> Unit) = icon(res).apply {
        val p = px(pad)
        setPadding(p, p, p, p)
        contentDescription = getString(name)
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), tile(60f, 0x2EFFFFFF))
            addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
        }
        setOnClickListener { run() }
    }

    private fun rail(res: Int, name: Int, centreY: Float, size: Float, panel: GlassPanel? = null, run: () -> Unit) {
        val h = 104f
        val v = button(res, name, (h - size) / 2, run)
        if (panel != null) v.background = null
        ui.addView(v, box(73.5f - h / 2, centreY - h / 2, h, h))
    }

    /** Click handling plus a lit-up glass panel while the finger is down. */
    @SuppressLint("ClickableViewAccessibility")
    private fun tappable(v: View, panel: GlassPanel, title: CharSequence?, click: () -> Unit, long: (() -> Unit)? = null): View {
        v.contentDescription = title
        v.setOnClickListener { click() }
        if (long != null) v.setOnLongClickListener { long(); true }
        fun lit(on: Boolean) {
            panel.press = if (on) 1f else 0f
            scene.requestRender()
        }
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> lit(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> lit(false)
            }
            false
        }
        return v
    }

    private companion object {
        const val PAGES = 3
        const val GAP = 22f
        const val DEMO_KMH = 60
        const val CAMERA = "camera_360"
        const val AUTO_360 = "auto_360"
        const val FROM_BEHIND = "behind"
        const val REAR_H = 292f
        const val BY_PLACE = "auto"   // the scenery that follows the GPS
        const val TYRE_LIMIT = 28   // psi
        const val TYRE_TAG_MS = 6_000L

        /** Outlives the activity, so a new one does not repeat what was heard already. */
        private val tyreAlarm = TyreAlarm()
    }
}
