package com.ekatama.carlauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES
import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.util.Log
import android.view.Surface
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/** A frosted-glass panel in design pixels. The renderer draws it with the live, blurred scene behind. */
class GlassPanel(val x: Float, val y: Float, val w: Float, val h: Float, val radius: Float) {
    @Volatile var press = 0f
}

/**
 * Maps design pixels (the 1672x941 concept) onto the real screen. The scene is anchored bottom-right, so the car
 * never leaves the screen; extra width or height turns into more road and sky on the left and top.
 */
class Viewport(val width: Int, val height: Int) {
    val dw = max(REF_W, REF_H * width / height)
    val dh = dw * height / width
    val offX = dw - REF_W
    val offY = dh - REF_H

    /** Screen pixels per design pixel. */
    val scale = width / dw

    companion object {
        const val REF_W = 1672f
        const val REF_H = 941f
    }
}

/**
 * Draws sky, skyline, road, car and glass. Mirrors tools/preview/index.html, which runs the same shaders in a browser.
 *
 * In [lite] mode everything that stays put on screen (car, shadow, headlights, haze, glass) is drawn once into [still];
 * a frame is then little more than the asphalt, the wheels and that one picture on top. Its part with the car bends when
 * the car goes over a bump.
 */
class SceneRenderer(private val context: Context, dress: Dress, private val onNeedsFrames: (Boolean) -> Unit) : GLSurfaceView.Renderer {

    /** Speed to show, m/s. The renderer eases towards it so 1 Hz GPS fixes look continuous. */
    @Volatile var targetSpeed = 0f
    @Volatile var panels: List<GlassPanel> = emptyList()
    @Volatile var glassTarget = 1f
    @Volatile var sheetTarget = 0f

    @Volatile var scenery = Scenery.CITY

    /** Which of [Cities] is shown when [scenery] is a city. */
    @Volatile var city = Cities.ELSEWHERE

    /** Which car, in which colour, with which number plate. */
    @Volatile var dress = dress

    /** Weak hardware: no moving reflections, half the frame rate, most of the picture reused. */
    @Volatile var lite = false

    /** What the head unit feels right now, m/s² upwards. The body of the car answers to it. */
    @Volatile var jolt = 0f

    /** What shakes the car: the head unit's sensor through [jolt], or an invented road. */
    enum class Road { FELT, SMOOTH, BUMPY }
    @Volatile var road = Road.FELT

    /** The tyres that blink, in the order of [Wheel]. */
    @Volatile var alerts: List<Alert> = emptyList()

    /** The headlights: on, off, or null for as dark as it is outside. */
    @Volatile var headlights: Boolean? = null

    /** Show what the cameras see around the car, as long as [cameraLive]; the scenery when they see nothing. */
    @Volatile var cameraWanted = false
    @Volatile var cameraLive = false

    /** The camera picture is to have the car in it, too, and nothing else is shown but a dark studio around them. */
    @Volatile var parking: Parking? = null
    @Volatile var reversing = false

    /** Receives the surface for the camera picture, its size and what it is to show: again after every change. On the GL thread. */
    @Volatile var onCameraSurface: (Surface, Int, Int, CameraShot) -> Unit = { _, _, _, _ -> }

    /** A new camera picture waits to be drawn. On the main thread. */
    @Volatile var onCameraFrame: () -> Unit = {}

    private val picture = CameraPicture { onCameraFrame() }

    /** Receives the average frame time about every two seconds of animation. */
    @Volatile var onFrameTime: ((Float) -> Unit)? = null

    private class Program(val id: Int) {
        private val uniforms = HashMap<String, Int>()
        fun loc(n: String) = uniforms.getOrPut(n) { glGetUniformLocation(id, n) }
    }

    private class Target(val fbo: Int, val tex: Int, val w: Int, val h: Int)

    private class SkyTex(val key: String, val id: Int, val look: FloatArray)

    /** A strip of scenery behind the road that repeats every [w] design pixels and moves [pace] of them per metre. */
    private class Strip(val file: String?, val w: Float, val y: Float, val h: Float, val pace: Double) {
        constructor(a: JSONArray) :
            this(a.getString(0), a.getDouble(1).toFloat(), a.getDouble(2).toFloat(), a.getDouble(3).toFloat(), a.getDouble(4))

        var pan = 0.0
        var tex = 0
        var lights = 0   // the picture of its lights at night, 0 = none
    }

    /** [town]: which city, null for the country. */
    private class Land(val scenery: Scenery, json: JSONObject, val town: City?, props: Props) {
        /** The mountains behind a city. */
        val hills = town?.takeIf { it.hills > 0 }?.let { Strip("hills_${it.key}.webp", 2048f, 304 - it.hills, it.hills, 0.25) }

        // the rows of a city are drawn by [Skyline] and have no file
        val far = if (town != null) Strip(null, Skyline.FAR_W.toFloat(), 48f, Skyline.HEIGHT.toFloat(), 0.5) else Strip(json.getJSONArray("far"))
        val near = if (town != null) Strip(null, Skyline.NEAR_W.toFloat(), 56f, Skyline.HEIGHT.toFloat(), 2.0) else json.optJSONArray("near")?.let(::Strip)
        val ground: String = json.getString("ground")
        val lights: String? = if (json.has("lights")) json.getString("lights") else null   // of [near], outside the cities
        val glow = town?.glow ?: 0.9f
        val row: String? = if (json.has("row")) json.getString("row") else null   // of the tea or the rice beside the road
        var rowTex = 0
        /** The buildings across the street: glass and malls in the big cities, shophouses elsewhere. */
        private val side = town?.let { if (it.glow >= 1f) "metro" else "town" }
        val street = side?.let { listOf("street_hedge", "street_$it", "street_${it}_lights", "street_things", "street_things_lights") }.orEmpty()
        val ends = side?.let(props.ends::getValue).orEmpty()
        val tall = side?.let(props.tall::getValue)
        val busway = town?.busway == true
        val trains = town?.rail.orEmpty().map(props::train)
        val streetTex = IntArray(street.size)
        val strips = listOfNotNull(hills, far, near)
        val textures get() = (strips.flatMap { listOf(it.tex, it.lights) } + rowTex + streetTex.toList()).filter { it != 0 }

        /** What slides over the paint, and the colour the surroundings give it. */
        val mirror: String = json.getString("mirror")
        val around = json.getJSONArray("around").let { a -> FloatArray(4) { a.getDouble(it).toFloat() } }
        val city get() = town != null

        /** Trees right behind the guard rail, with the landscape showing above them. */
        val forest get() = ground == "forest"
    }

    /** The pictures of a [Land]: one for each strip, the lights of those that have them, what the paint mirrors, and a row of tea or rice. */
    private class LandPictures(val strips: List<Bitmap>, val lights: List<Bitmap>, val mirror: Bitmap, val row: Bitmap?, val street: List<Bitmap>) {
        fun recycle() = (strips + lights + mirror + street + listOfNotNull(row)).forEach(Bitmap::recycle)
    }

    private val loader = Executors.newSingleThreadExecutor()
    private val looks: Map<String, FloatArray>

    @Volatile private var wanted: SceneState? = null
    @Volatile private var pendingSky: Pair<String, Bitmap>? = null
    private var loadingKey: String? = null
    private val sceneries: JSONObject
    private lateinit var land: Land
    @Volatile private var pendingLand: Pair<Land, LandPictures>? = null
    private val cities: Cities
    private val skyline: Skyline
    private val props = Props(JSONObject(text("street.json")))
    private var loadingLand: Scenery? = null
    private var wantedDress: Dress? = null
    private lateinit var shownDress: Dress
    private class CarPictures(val dress: Dress, val car: Bitmap, val gloss: Bitmap, val rim: Bitmap, val tread: Bitmap)
    @Volatile private var pendingCar: CarPictures? = null
    private var loadingCar = false

    private lateinit var pSky: Program
    private lateinit var pCity: Program
    private lateinit var pLand: Program
    private lateinit var pGrass: Program
    private lateinit var pWater: Program
    private lateinit var pPaddy: Program
    private lateinit var pTea: Program
    private lateinit var pStand: Program
    private lateinit var pRoad: Program
    private lateinit var pWall: Program
    private lateinit var pCar: Program
    private lateinit var pRim: Program
    private lateinit var pTread: Program
    private lateinit var pGlow: Program
    private lateinit var pRain: Program
    private lateinit var pScrim: Program
    private lateinit var pBlur: Program
    private lateinit var pGlass: Program
    private lateinit var pRoadLite: Program
    private lateinit var pRoadStill: Program
    private lateinit var pPlain: Program
    private lateinit var pBody: Program
    private lateinit var pTyre: Program
    private lateinit var pBare: Program
    private lateinit var pStudio: Program
    private lateinit var pRing: Program
    private var pCamera: Program? = null                // made when it is needed: not every old GPU may know how
    private var cur = Program(0)

    private var tRoad = 0
    private var tCar = 0
    private var tRim = 0
    private var tTyres = 0
    private var tTread = 0
    private var tGloss = 0
    private var tEnv = 0
    private var tRain = 0
    private var skyA: SkyTex? = null
    private var skyB: SkyTex? = null
    private var small: Target? = null
    private var blurA: Target? = null
    private var blurB: Target? = null
    private var still: Target? = null
    private var stillPanels: List<GlassPanel>? = null   // the panels drawn into it
    private var stillAge = -1                           // frames since it was drawn; -1 = not valid
    private var stale = false                           // sky or weather moved on since it was drawn
    private var stillCamera = false                     // it was drawn to lie on the camera picture
    private var blurAge = 0                             // frames since the glass got its camera picture
    private var changing = true
    private var beam = -1f                              // of the headlights, 0..1; -1 = not drawn yet

    private var surfW = 1
    private var surfH = 1
    private var vp = Viewport(1672, 941)
    private val viewU = FloatArray(4)

    // motion state; doubles, wrapped, so a day of driving does not lose precision
    private var speed = 0f
    private var dist = 0.0
    private var block = 0.0                             // and for the streets of a city
    private var field = 0.0                             // the same for the rice, which repeats less often
    private var angle = 0.0
    private var turn = 0.0
    private var clock = 0.0
    private var panSky = 0.0
    private var panShine = 0.0
    private val springs = Suspension()
    private val bumps = BumpyRoad()
    private val smooth = SmoothRoad()
    private var liftFront = 0f
    private var liftRear = 0f
    private var lastNs = 0L
    private var mix = 0f
    private var rain = 0f
    private var mist = 0f                               // what the weather brings
    private var veil = 0f                               // haze that hides the change to another scenery
    private val fog get() = max(mist, veil * (1 - around))
    private var camera = 0f                             // how much of the camera picture shows, 0..1
    private var cameraFor: Viewport? = null             // the screen its surface was made for
    private var parked: Parking? = null                 // what its surface was made for
    private var cameraWaits = false                     // the picture before has to fade first

    /** Of [camera], the one behind the photo of the car, and the one with the car in it. */
    private val around get() = if (parked == null) camera else 0f
    private val park get() = if (parked == null) 0f else camera
    private var thunder = false
    private var shapes = emptyList<TyreShape>()
    private val stance get() = shownDress.car.stance
    private var flash = 0f
    private var nextFlash = 4.0
    private var glass = 1f
    private var sheet = 0f
    private val look = FloatArray(FIELDS)
    private var frames = 0
    private var frameTime = 0f
    private var animating = true

    init {
        sceneries = JSONObject(text("scenery.json"))
        val towns = JSONObject(text("cities.json"))
        cities = Cities(towns)
        skyline = Skyline(context, towns.getJSONArray("sprites"))
        val json = JSONObject(text("looks.json"))
        looks = json.keys().asSequence().filter { it != "fields" }.associateWith { k ->
            val a = json.getJSONArray(k)
            FloatArray(FIELDS) { a.getDouble(it).toFloat() }
        }
    }

    private fun land(s: Scenery, town: String) = Land(s, sceneries.getJSONObject(s.key), if (s == Scenery.CITY) cities[town] else null, props)

    private fun isWanted(l: Land) = l.scenery == scenery && (l.town == null || l.town.key == cities[city].key)

    private fun pictures(l: Land): LandPictures {
        val rows = l.town?.let { skyline.draw(it, lite) }.orEmpty()
        val files = l.strips.mapNotNull { it.file }.map(::bitmap)
        return LandPictures(files + rows.map { it.day }, rows.map { it.lights } + listOfNotNull(l.lights).map(::bitmap), bitmap(l.mirror), l.row?.let(::bitmap), l.street.map { bitmap("$it.webp") })
    }

    fun setState(s: SceneState) {
        wanted = s
    }

    // ---------------------------------------------------------------- lifecycle

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        pSky = program("flat", "sky")
        pCity = program("flat", "city")
        pLand = program("flat", "land")
        pGrass = program("world", "grass")
        pWater = program("world", "water")
        pPaddy = program("world", "paddy")
        pTea = program("world", "tea")
        pStand = program("stand", "stand")
        pRoad = program("world", "road")
        pWall = program("world", "wall")
        pCar = program("body", "car")
        pRim = program("rim", "rim")
        pTread = program("flat", "tread")
        pGlow = program("flat", "glow")
        pRain = program("flat", "rain")
        pScrim = program("flat", "scrim")
        pBlur = program("flat", "blur")
        pGlass = program("flat", "glass")
        pRoadLite = program("world", "road_lite")
        pRoadStill = program("world", "road_still")
        pPlain = program("flat", "plain")
        pBody = program("body", "plain")
        pTyre = program("flat", "tyre")
        pBare = program("flat", "bare")
        pStudio = program("flat", "studio")
        pRing = program("flat", "ring")
        pCamera = null
        picture.abandon()
        cameraFor = null
        camera = 0f

        tRoad = upload(bitmap("road.png"), GL_REPEAT, GL_REPEAT)
        loadingCar = false
        pendingCar = null
        dress.let {
            wantedDress = it
            showCar(carIn(it))
        }
        tRain = upload(bitmap("rain.png"), GL_REPEAT, GL_REPEAT)
        tTread = upload(bitmap("tread.png"), GL_REPEAT, GL_CLAMP_TO_EDGE)

        // the GL context is new: every texture and framebuffer name from before is gone
        small = null
        still = null
        stillAge = -1
        skyA = null
        skyB = null
        loadingKey = null
        pendingSky = null
        loadingLand = null
        pendingLand = null
        land = land(scenery, city)
        show(land, pictures(land))
        val s = wanted ?: SceneState(DayPart.now(), Sky.CLOUDY)
        skyA = makeSky(s.key, bitmap("sky_${s.key}.webp"))
        rain = s.rain
        mist = s.sky.fog
        veil = 0f
        mix = 0f

        // one quad, and after it the same square as a fine mesh
        val points = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f) + mesh()
        val quad = ByteBuffer.allocateDirect(points.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        quad.put(points).position(0)
        val b = IntArray(1)
        glGenBuffers(1, b, 0)
        glBindBuffer(GL_ARRAY_BUFFER, b[0])
        glBufferData(GL_ARRAY_BUFFER, points.size * 4, quad, GL_STATIC_DRAW)
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 0, 0)
        glDisable(GL_DEPTH_TEST)
        glDisable(GL_CULL_FACE)
        lastNs = 0
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        surfW = w
        surfH = h
        vp = Viewport(w, h)
        listOfNotNull(small, blurA, blurB, still).forEach(::free)
        still = null
        stillAge = -1
        small = target(w / 4, h / 4)
        blurA = target(w / 8, h / 8)
        blurB = target(w / 8, h / 8)
        lastNs = 0
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val raw = if (lastNs == 0L) 0f else (now - lastNs) / 1e9f
        lastNs = now
        tendCamera()
        advance(min(raw, 0.1f))
        measure(raw)

        val s = small ?: return
        val a = blurA ?: return
        val b = blurB ?: return
        viewU[0] = 2f / vp.dw
        viewU[1] = -2f / vp.dh
        viewU[2] = -1f + 2f * vp.offX / vp.dw
        viewU[3] = 1f - 2f * vp.offY / vp.dh

        if (lite) {
            drawLite(s, a, b)
            return
        }
        if (still != null) {
            free(still!!)
            still = null
            stillAge = -1
        }
        blurScene(s, a, b)
        screen()
        scene()
        if (park == 0f) tyres()
        over()
        use(pGlass)
        tex("uTex", 0, b.tex)
        if (glass > 0.01f) panes(panels)
        if (sheet > 0.01f) sheetPane()
    }

    private fun drawLite(s: Target, a: Target, b: Target) {
        // panels that are fading, or have rain falling behind them, cannot be part of the still picture
        // and neither can those with the camera picture behind them, which is new all the time
        val baked = if (glass >= 1f && rain <= 0.01f && camera == 0f) panels else emptyList()
        val covered = sheet >= 1f
        if (stillAge < 0 || stillCamera != (around > 0f) || baked !== stillPanels && baked != stillPanels || stale && (!changing || stillAge >= 8)) {
            blurScene(s, a, b)
            val t = still ?: target(surfW, surfH).also { still = it }
            glBindFramebuffer(GL_FRAMEBUFFER, t.fbo)
            glViewport(0, 0, t.w, t.h)
            glClearColor(0f, 0f, 0f, 0f)
            glClear(GL_COLOR_BUFFER_BIT)
            over()
            if (around == 0f) roadStill()
            car(moving = false)
            glows(0f)
            over()
            scrim()
            use(pGlass)
            tex("uTex", 0, b.tex)
            panes(baked, pressed = false)
            stillPanels = baked
            stillAge = 0
            stillCamera = around > 0f
            stale = changing
            blurAge = 0
        } else if (camera > 0f && (camera < 1f || !covered && ++blurAge >= 4)) {
            blurScene(s, a, b)
            blurAge = 0
        }
        stillAge++

        screen()
        if (!covered) {
            if (park < 1f) {
                if (around < 1f) {
                    backdrop()
                    glDisable(GL_BLEND)
                    roadLite()
                    walls()
                }
                if (around > 0f) {
                    over()
                    if (around < 1f) roadStill()   // not in the still picture now
                    surroundings()
                }
                over()
                stillPicture(still!!)
                rims()
                if (rain > 0.01f) rain()
                if (park == 0f) tyres()
            }
            if (park > 0f) studio()
        }
        over()
        use(pGlass)
        tex("uTex", 0, b.tex)
        if (!covered && glass > 0.01f) panes(if (baked.isEmpty()) panels else panels.filter { it.press > 0f })
        if (sheet > 0.01f) sheetPane()
    }

    private fun stillPicture(t: Target) {
        val x = -vp.offX
        val y = -vp.offY
        if (liftFront == 0f && liftRear == 0f) {
            use(pPlain)
            f("uRect", x, y, vp.dw, vp.dh)
            tex("uTex", 0, t.tex)
            draw()
            return
        }
        // the same pixels, but the part with the car in it as a mesh that gives
        use(pBody)
        tex("uTex", 0, t.tex)
        val right = CAR_X + CAR_W
        val bottom = CAR_Y + CAR_H
        part(x, y, vp.dw, CAR_Y - y)
        part(x, bottom, vp.dw, y + vp.dh - bottom)
        part(x, CAR_Y, CAR_X - x, CAR_H)
        part(right, CAR_Y, x + vp.dw - right, CAR_H)
        part(CAR_X, CAR_Y, CAR_W, CAR_H, moves = true)
    }

    private fun part(x: Float, y: Float, w: Float, h: Float, moves: Boolean = false) {
        f("uRect", x, y, w, h)
        f("uPart", (x + vp.offX) / vp.dw, (y + vp.offY) / vp.dh, w / vp.dw, h / vp.dh)
        body(moves)
    }

    /** The rectangle set before, with the body of the car up or down if it [moves]. */
    private fun body(moves: Boolean) {
        if (moves && (liftFront != 0f || liftRear != 0f)) {
            f("uMove", liftFront, liftRear)
            glUniform4fv(cur.loc("uTyres"), 4, stance.tyres, 0)
            stance.outline.let { f("uOutline", it[0], it[1], it[2]) }
            glDrawArrays(GL_TRIANGLE_STRIP, 4, MESH_POINTS)
        } else {
            f("uMove", 0f, 0f)
            draw()
        }
    }

    private fun screen() {
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        glViewport(0, 0, surfW, surfH)
        // tells tile-based GPUs that the old picture need not be read back
        glClear(GL_COLOR_BUFFER_BIT)
    }

    /** A small copy of the scene, blurred, to look through the glass. */
    private fun blurScene(s: Target, a: Target, b: Target) {
        glBindFramebuffer(GL_FRAMEBUFFER, s.fbo)
        glViewport(0, 0, s.w, s.h)
        scene()
        glDisable(GL_BLEND)
        use(pBlur)
        glUniform4f(cur.loc("uView"), 2f, -2f, -1f, 1f)
        f("uRect", 0f, 0f, 1f, 1f)
        var src = s
        repeat(3) {
            for (pass in 0..1) {
                val dst = if (pass == 0) a else b
                glBindFramebuffer(GL_FRAMEBUFFER, dst.fbo)
                glViewport(0, 0, dst.w, dst.h)
                tex("uTex", 0, src.tex)
                f("uDir", if (pass == 0) 1f / dst.w else 0f, if (pass == 0) 0f else 1f / dst.h)
                draw()
                src = dst
            }
        }
    }

    private fun panes(list: List<GlassPanel>, pressed: Boolean = true) {
        f("uTint", 0.13f, 0.15f, 0.21f, 0.30f)
        f("uAlpha", glass)
        for (p in list) pane(p.x, p.y, p.w, p.h, p.radius, if (pressed) p.press else 0f)
    }

    private fun sheetPane() {
        f("uTint", 0.07f, 0.09f, 0.14f, 0.55f)
        f("uAlpha", sheet)
        val m = 60f
        pane(-vp.offX - m, -vp.offY - m, vp.dw + 2 * m, vp.dh + 2 * m, 20f, 0f)
    }

    private fun pane(x: Float, y: Float, w: Float, h: Float, r: Float, press: Float) {
        f("uRect", x, y, w, h)
        f("uScreen", (x + vp.offX) / vp.dw, 1f - (y + vp.offY) / vp.dh, w / vp.dw, -h / vp.dh)
        f("uHalf", w / 2 / r, h / 2 / r)
        f("uPx", vp.dw / surfW / r)
        f("uPress", press)
        draw()
    }

    // ---------------------------------------------------------------- simulation

    private fun advance(dt: Float) {
        val ease = 1f - exp(-dt / 0.9f)
        speed += (targetSpeed - speed) * ease
        if (targetSpeed == 0f && speed < 0.05f) speed = 0f
        val step = (speed * dt).toDouble()
        dist = (dist + step) % 24.0
        field = (field + step) % 96.0
        block = (block + step) % (SLOTS * 12.0)
        angle = (angle + step / stance.rolls) % (2 * PI)
        turn = (turn + min(step / stance.rolls * TREADS / (2 * PI), TURN_MAX)) % 1.0
        clock += dt
        panSky = (panSky + step * 2e-5) % 1.0
        for (l in land.strips) l.pan = (l.pan + step * l.pace / l.w) % 1.0
        panShine = (panShine + step / SHINE_M) % 1.0
        picture.update()
        val seen = if (cameraWanted && cameraLive && picture.current) 1f else 0f
        camera += (seen - camera).coerceIn(-dt / 0.3f, dt / 0.6f)
        val road = road
        val felt = when (road) {
            Road.FELT -> jolt
            Road.SMOOTH -> smooth.jolt(dt, speed)
            Road.BUMPY -> bumps.jolt(dt, speed)
        }
        springs.advance(dt, felt, speed)
        liftFront = lift(springs.front)
        liftRear = lift(springs.rear) * 0.75f   // further away
        val shaking = road == Road.BUMPY || springs.moving || abs(felt) > Suspension.DEAD

        val fade = dt / 0.28f
        glass += (glassTarget - glass).coerceIn(-fade, fade)
        sheet += (sheetTarget - sheet).coerceIn(-fade, fade)

        // cross-fade to the requested sky; it is decoded off the GL thread
        val want = wanted
        if (want != null) {
            pendingSky?.let { (k, bmp) ->
                pendingSky = null
                loadingKey = null
                if (skyB == null && k == want.key && k != skyA?.key) {
                    skyB = makeSky(k, bmp)
                    mix = 0f
                } else {
                    bmp.recycle()
                }
            }
            if (skyB == null && skyA?.key != want.key && loadingKey == null) {
                loadingKey = want.key
                val k = want.key
                loader.execute { pendingSky = k to bitmap("sky_$k.webp") }
            }
            val drift = dt / 5f
            rain += (want.rain - rain).coerceIn(-drift, drift)
            mist += (want.sky.fog - mist).coerceIn(-drift, drift)
            thunder = want.sky.thunder
        }
        skyB?.let { b ->
            mix += dt / 5f
            if (mix >= 1f) {
                glDeleteTextures(1, intArrayOf(skyA!!.id), 0)
                skyA = b
                skyB = null
                mix = 0f
            }
        }
        // haze draws in, the scenery changes behind it, and the haze lifts again
        veil = if (pendingLand != null) min(1f, veil + dt / 0.8f) else max(0f, veil - dt / 1.2f)
        pendingLand?.takeIf { veil >= 1f }?.let { (l, pictures) ->
            pendingLand = null
            loadingLand = null
            if (isWanted(l)) {
                land.textures.toIntArray().let { glDeleteTextures(it.size, it, 0) }
                glDeleteTextures(1, intArrayOf(tEnv), 0)
                show(l, pictures)
                land = l
                stale = true
            } else {
                pictures.recycle()
            }
        }
        pendingCar?.let {
            pendingCar = null
            loadingCar = false
            glDeleteTextures(4, intArrayOf(tCar, tGloss, tRim, tTyres), 0)
            showCar(it)
            stale = true
        }
        if (wantedDress != dress && !loadingCar) {
            val d = dress
            wantedDress = d
            loadingCar = true
            loader.execute { pendingCar = carIn(d) }
        }
        if (!isWanted(land) && loadingLand == null) {
            val l = land(scenery, city)
            loadingLand = l.scenery
            loader.execute { pendingLand = l to pictures(l) }
        }
        val la = skyA!!.look
        val lb = (skyB ?: skyA!!).look
        val m = mix * mix * (3 - 2 * mix)
        for (i in look.indices) look[i] = la[i] + (lb[i] - la[i]) * m

        flash = max(0f, flash - dt * 3.2f)
        if (thunder && clock > nextFlash) {
            flash = Random.nextDouble(0.5, 1.0).toFloat()
            nextFlash = clock + if (Random.nextFloat() < 0.4f) 0.18 else Random.nextDouble(5.0, 14.0)
        }

        val shine = when (headlights) {
            null -> look[LAMP]
            true -> max(look[LAMP], DAY_BEAM)
            false -> 0f
        }
        beam = if (beam < 0f) shine else beam + (shine - beam).coerceIn(-dt / 0.3f, dt / 0.3f)

        changing = beam != shine || skyB != null || veil > 0f || loadingKey != null || loadingLand != null || loadingCar ||
            (want != null && (skyA?.key != want.key || rain != want.rain || mist != want.sky.fog))
        if (changing) stale = true
        // an open sheet hides everything that moves
        val hidden = lite && sheet >= 1f && sheetTarget >= 1f && !stale && camera == seen
        // nor does anything move in the studio but the camera picture, which asks for a frame itself
        val outside = park < 1f && (speed > 0f || targetSpeed > 0f || shaking || rain > 0f || flash > 0f || thunder)
        val busy = !hidden && (outside || warning || changing || lite && stale || camera != seen || cameraWaits || glass != glassTarget || sheet != sheetTarget)
        if (busy != animating) {
            animating = busy
            onNeedsFrames(busy)
        }
        if (!busy) lastNs = 0   // the pause until the next frame is not a slow frame
    }

    private fun measure(raw: Float) {
        if (raw <= 0f || raw > 0.4f) return
        frames++
        frameTime += raw
        if (frameTime >= 2f) {
            onFrameTime?.invoke(frameTime / frames)
            frames = 0
            frameTime = 0f
        }
    }

    // ---------------------------------------------------------------- drawing

    /** The street lights. */
    private val lamp get() = look[LAMP]

    /** 1 where the road has street lights. */
    private val pool get() = if (land.city) 1f else 0f
    private val skyMix get() = if (skyB == null) 0f else mix * mix * (3 - 2 * mix)

    /** Metres per frame, for motion blur. */
    private val step get() = speed / if (lite) 30f else 60f

    private fun scene() {
        if (park < 1f) {
            if (around < 1f) {
                backdrop()
                glDisable(GL_BLEND)
                road()
                walls()
            }
            if (around > 0f) surroundings()
            over()
            car(moving = true)
            rims()
            glows(liftFront)
            over()
            if (rain > 0.01f) rain()
            scrim()
        }
        if (park > 0f) studio()
    }

    /** The car among what its cameras see, in a dark studio. Until it shows in full, it lies over the scenery. */
    private fun studio() {
        val p = parked ?: return
        val view = if (reversing) p.reverse else ParkView.AHEAD
        over()
        use(pStudio)
        view.pool.let { f("uPool", it[0], it[1], it[2], it[3]) }
        f("uAlpha", camera)
        f("uRect", -vp.offX, -vp.offY, vp.dw, vp.dh)
        draw()
        picture(if (reversing) p.inset else null)
        if (!warning) return
        // the tyres that want air, also those behind the car
        val alerts = alerts
        use(pRing)
        for (w in Wheel.entries) {
            val alert = alerts[w.ordinal]
            if (alert == Alert.NONE) continue
            val t = view.tyres[w.ordinal]
            f("uRect", t.area[0], t.area[1], t.area[2], t.area[3])
            f("uCentre", t.x, t.y)
            f("uInv", t.inverse[0], t.inverse[1], t.inverse[2], t.inverse[3])
            f("uSweep", t.sweep[0], t.sweep[1])
            if (alert == Alert.SEVERE) f("uColor", 1f, 0.20f, 0.13f) else f("uColor", 1f, 0.80f, 0.05f)
            f("uLight", (0.15f + 0.85f * blink(clock, alert)) * camera)
            draw()
        }
    }

    /** The camera picture, with sky and bare ground where it ends. Until it shows in full, it lies over the scenery. */
    private fun surroundings() {
        if (camera < 1f) {
            glEnable(GL_BLEND)
            glBlendColor(0f, 0f, 0f, camera)
            glBlendFunc(GL_CONSTANT_ALPHA, GL_ONE_MINUS_CONSTANT_ALPHA)
        } else {
            glDisable(GL_BLEND)
        }
        sky()
        over()
        use(pBare)
        rgb("uHaze", HAZE)
        rgb("uTint", ROAD)
        f("uFog", fog)
        f("uAlpha", camera)
        f("uRect", -vp.offX, HORIZON, vp.dw, vp.dh - vp.offY - HORIZON)
        draw()
        picture(null)
    }

    /** What 360 Viewer has drawn. [inset]: where the picture of the rear camera is in it. */
    private fun picture(inset: List<Float>?) {
        use(pCamera ?: return)
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_EXTERNAL_OES, picture.texture)
        glUniform1i(cur.loc("uTex"), 0)
        glUniformMatrix4fv(cur.loc("uCrop"), 1, false, picture.crop, 0)
        f("uAlpha", camera)
        f("uStudio", if (parked == null) 0f else 1f)
        f("uUnit", 1 / vp.dw, 1 / vp.dh)
        if (inset == null) f("uInset", 0f, 0f, -1f, -1f)
        else inset.let { (l, t, w, h) -> f("uInset", l + w / 2 - vp.offX, t + h / 2 - vp.offY, w / 2, h / 2) }
        f("uRect", -vp.offX, -vp.offY, vp.dw, vp.dh)
        draw()
    }

    /** At once. What was around the car now must not be seen when the launcher comes back. On the GL thread. */
    fun dropCamera() {
        picture.close()
        cameraFor = null
        camera = 0f
    }

    /** Has a surface ready for the camera picture while it is wanted, and lets go of it after it has faded. */
    private fun tendCamera() {
        if (!cameraWanted) {
            cameraWaits = false
            cameraFor = null
            if (picture.surface != null && camera == 0f) picture.close()
            return
        }
        val p = parking
        cameraWaits = picture.surface != null && (p == null) != (parked == null)
        if (cameraWaits) {
            if (camera > 0f) return
            picture.close()
            cameraFor = null
            cameraWaits = false
        }
        if (cameraFor === vp && parked == p) return
        cameraFor = vp
        parked = p
        if (pCamera == null) pCamera = program("flat", "camera")
        val (w, h) = cameraSize(surfW, surfH)
        onCameraSurface(picture.open(w, h), w, h, p?.shot(vp, w, h) ?: CameraShot(cameraMatrix(vp)))
    }

    /** Sky and skyline. */
    private fun backdrop() {
        glDisable(GL_BLEND)
        sky()
        skyline()
    }

    private fun sky() {
        val a = skyA!!
        val x0 = -vp.offX
        use(pSky)
        f("uRect", x0, -vp.offY, vp.dw, HORIZON + vp.offY + 16f)
        tex("uSkyA", 0, a.id)
        tex("uSkyB", 1, (skyB ?: a).id)
        f("uMix", skyMix)
        f("uPan", panSky.toFloat())
        f("uSpan", vp.dw / 1827f)
        rgb("uHaze", HAZE)
        f("uFog", fog)
        f("uFlash", flash)
        draw()
    }

    private fun skyline() {
        over()
        land.hills?.let {
            use(pLand)
            rgb("uHaze", HAZE)
            f("uTint", look[CITY] * 1.05f, look[CITY + 1] * 1.12f, look[CITY + 2] * 1.3f)
            f("uMist", 0.30f)
            strip(it, min(1f, look[CLEAR] * 0.6f + 0.4f) * (1 - fog * 0.85f))
        }
        if (land.city) {
            withLights()
        } else {
            use(pLand)
            rgb("uHaze", HAZE)
            rgb("uTint", CITY, LAND)
        }
        f("uMist", if (land.forest) 0.18f else 0.30f)
        strip(land.far, (if (land.forest) min(1f, clear * 1.25f) else clear) * (1 - fog * 0.85f))
        if (land.lights != null) withLights()
        if (land.forest) f("uMist", 0f)   // it stands right behind the guard rail
        land.near?.let { strip(it, if (land.forest || land.row != null) (0.5f + 0.5f * clearNear) * (1 - fog * 0.5f) else clearNear) }
        if (!land.city) ground()
    }

    /** For strips with [Strip.lights]. */
    private fun withLights() {
        use(pCity)
        rgb("uHaze", HAZE)
        rgb("uTint", CITY, if (land.city) 1f else LAND)
        f("uLights", look[LIGHTS] * look[LIGHTS] * land.glow * (1 - veil))
    }

    /** How much of the scenery gets through the haze. Hills and trees are darker than houses and need less of it. */
    private val clear get() = if (land.city) look[CLEAR] * 0.65f + 0.35f else min(1f, look[CLEAR] * 0.6f + 0.4f)
    private val clearNear get() = min(1f, clear * 1.35f) * (1 - fog * 0.7f)

    private fun strip(l: Strip, clear: Float) {
        f("uSpan", vp.dw / l.w)
        f("uClear", clear * (1 - veil))
        f("uRect", -vp.offX, l.y, vp.dw, l.h)
        f("uPan", l.pan.toFloat())
        tex("uTex", 0, l.tex)
        if (l.lights != 0) tex("uGlow", 1, l.lights)
        draw()
    }

    /** Grass from the road to the horizon, or a verge with water, paddies, tea or a forest behind it. */
    private fun ground() {
        glDisable(GL_BLEND)
        val water = land.ground == "water"
        if (water) {
            val a = skyA!!
            val shore = land.near ?: land.far
            use(pWater)
            f("uDist", dist.toFloat())
            tex("uTex", 0, tRoad)
            tex("uSkyA", 1, a.id)
            tex("uSkyB", 2, (skyB ?: a).id)
            tex("uLand", 3, shore.tex)
            f("uMirror", 1f / shore.w, vp.offX / shore.w - shore.pan.toFloat(), 1f / shore.h, 0.75f)
            f("uClear", clearNear)
            f("uMix", skyMix)
            f("uPan", panSky.toFloat())
            rgb("uHaze", HAZE)
            rgb("uTint", CITY, LAND)
            f("uFog", fog)
            groundQuad(10f, -1.2f, 700f)
        }
        if (land.row != null) rows(land.ground == "paddy")
        use(pGrass)
        f("uDist", dist.toFloat())
        tex("uTex", 0, tRoad)
        rgb("uHaze", HAZE)
        rgb("uTint", ROAD)
        f("uFog", fog)
        f("uSmear", min(1f, speed / 7f))
        groundQuad(8.9f, 0f, if (water) 1.2f else if (land.row != null) 3.2f else if (land.forest) 2.6f else 700f)
    }

    /** What grows on the slope that rises from the roadside, the last row first: rice in three plots, or hedges of tea. */
    private fun rows(rice: Boolean) {
        over()
        use(if (rice) pPaddy else pTea)
        f("uDist", (if (rice) field else dist).toFloat())
        tex("uTex", 0, land.rowTex)
        rgb("uHaze", HAZE)
        rgb("uTint", ROAD)
        f("uFog", fog)
        f("uSmear", min(1f, speed / 7f))
        f("uAxA", 214f, 0f, 0f)
        f("uAxB", 0f, 0f, if (rice) 1.125f else 1.5f)
        for (i in ROWS - 1 downTo 0) {
            if (rice) {
                val plot = i / 2
                val back = i % 2
                val foot = 0.5f * plot - 0.35f
                f("uRow", plot * 37f + 11f + back * 0.9f, foot, if (back == 1) 0.86f else 1f)
                f("uOrg", -14f, 12.8f + 4.5f * plot + 1.6f * back, foot)
            } else {
                val foot = 0.02f + i * (0.25f + 0.02f * i)
                f("uRow", i * 0.381f % 1f, foot, if (i % 3 == 1) 0.9f else 1f, if (i % 2 == 1) 1f else -1f)   // never the same bush above the other
                f("uOrg", -14f, 11.2f + 2f * i, foot)
            }
            draw()
        }
        glDisable(GL_BLEND)
    }

    private fun groundQuad(t: Float, h: Float, width: Float) {
        f("uOrg", -6f, t, h)   // clear of the camera, or depth goes wrong on some GPUs
        f("uAxA", 1500f, 0f, 0f)
        f("uAxB", 0f, width, 0f)
        draw()
    }

    private fun roadQuad() {
        f("uOrg", -14f, -9f, 0f)
        f("uAxA", 214f, 0f, 0f)
        f("uAxB", 0f, 18f, 0f)
        draw()
    }

    private fun roadLite() {
        use(pRoadLite)
        f("uDist", dist.toFloat())
        tex("uTex", 0, tRoad)
        rgb("uTint", ROAD)
        f("uSmear", min(1f, speed / 7f))
        f("uStep", step)
        f("uLamp", lamp)
        f("uPool", pool)
        roadQuad()
    }

    private fun roadStill() {
        use(pRoadStill)
        roadLook()
        roadQuad()
    }

    private fun road() {
        use(pRoad)
        f("uDist", dist.toFloat())
        tex("uTex", 0, tRoad)
        roadLook()
        f("uSmear", min(1f, speed / 7f))
        f("uStep", step)
        f("uFlash", flash)
        f("uPool", lamp * pool)
        roadQuad()
    }

    private fun roadLook() {
        val a = skyA!!
        tex("uSkyA", 1, a.id)
        tex("uSkyB", 2, (skyB ?: a).id)
        f("uMix", skyMix)
        f("uPan", panSky.toFloat())
        rgb("uHaze", HAZE)
        rgb("uTint", ROAD)
        f("uFog", fog)
        f("uWet", min(1f, rain * 1.2f))
        f("uShadow", look[SHADOW])
        stance.shadow.let { f("uUnder", it[0], it[1], it[2]) }
        f("uLamp", beam)
    }

    /** Kerb, pavement and all that stands behind them in town, a guard rail elsewhere. */
    private fun walls() {
        val d = dist.toFloat()
        use(pWall)
        f("uDist", d)
        tex("uTex", 0, tRoad)
        rgb("uHaze", HAZE)
        rgb("uTint", ROAD, 1.15f)
        f("uFog", fog)
        f("uLamp", lamp * pool)
        f("uStep", step)
        f("uAxA", 214f, 0f, 0f)
        if (!land.city) {
            over()
            wall(4f, 9.6f, 0f, 0f, 0.5f)
            return
        }
        wall(1f, 9f, 0.18f, 2.75f, 0f)
        wall(0f, 9f, 0f, 0f, 0.18f)
        over()
        street()
    }

    /** Where place [id] of every 64 is now, in metres along the road, or [NOWHERE]. */
    private fun place(id: Int, last: Int = 12): Float {
        val first = (block / 12).toInt()
        for (k in last downTo -4) if ((k - first).mod(64) == id) return 12 * k + (block % 12).toFloat()
        return NOWHERE
    }

    /** What stands beside the road in town, from the furthest to the nearest. tools/cities/street.py makes the pictures. */
    private fun street() {
        val (hedge, side, sideGlow, things, thingsGlow) = land.streetTex
        val lights = look[LIGHTS] * look[LIGHTS] * 0.72f   // so white text stays readable in front of them
        val first = (block / 12).toInt()
        val into = (block % 12).toFloat()
        val crossing = place(46)
        val stop = place(20)

        if (crossing > -20f) {   // on the road, so before everything that stands
            f("uKind", 2f)
            f("uDist2", crossing + 1.8f)
            f("uShadow", if (lite) 0f else look[SHADOW])
            stance.shadow.let { f("uUnder", it[0], it[1], it[2]) }
            f("uHead", if (lite) 0f else beam)
            f("uOrg", crossing - 1f, -1.2f, 0.004f)
            f("uAxA", 7f, 0f, 0f)
            f("uAxB", 0f, 9.7f, 0f)
            draw()
        }

        use(pStand)
        f("uDist", dist.toFloat())
        rgb("uHaze", HAZE)
        far(0.0018f, 0.24f)
        f("uLamp", 0f)
        if (land.trains.isNotEmpty()) {
            tex("uTex", 0, things)
            tex("uGlow", 1, thingsGlow)
            railway(lights)
        }
        tex("uTex", 0, side)
        tex("uGlow", 1, sideGlow)
        // the end walls first: they are behind what grows in front of them
        rgb("uTint", CITY, 0.80f)
        f("uLights", lights * 0.55f)
        for (n in 1 downTo -1) for (i in land.ends.indices.reversed()) {
            val e = land.ends[i]
            val s = e.x + (block % SIDE_L).toFloat() + n * SIDE_L.toFloat()
            if (s < 2f || s > 400f) continue
            f("uUv", e.x / SIDE_L.toFloat(), 1f, e.depth / SIDE_L.toFloat(), -e.height / SIDE_H)
            f("uOrg", s, SIDE_T, 0f)
            f("uAxA", 0f, e.depth, 0f)
            f("uAxB", 0f, 0f, e.height)
            draw()
        }
        rgb("uTint", CITY, 1.25f)
        f("uLights", lights)
        val tall = land.tall ?: return
        f("uUv", ((-12 - block) / SIDE_L % 1).toFloat(), 1f, (1400 / SIDE_L).toFloat(), -tall.low / SIDE_H)
        stand(-12f, SIDE_T, 0f, 1400f, tall.low)
        for (n in 3 downTo -1) for (o in tall.towers) {
            val s = o.x + (block % SIDE_L).toFloat() + n * SIDE_L.toFloat()
            if (s + o.width < 0f || s > 700f) continue
            f("uUv", o.x / SIDE_L.toFloat(), 1 - tall.low / SIDE_H, o.width / SIDE_L.toFloat(), (tall.low - o.height) / SIDE_H)
            stand(s, SIDE_T, tall.low, o.width, o.height - tall.low)
        }

        tex("uTex", 0, things)
        tex("uGlow", 1, thingsGlow)
        far(0.0045f, 0.5f)
        if (land.busway && stop != NOWHERE) station(stop, lights)
        rgb("uTint", ROAD)
        f("uLamp", lamp * 0.45f)
        f("uLights", 0f)
        for (k in 11 downTo -1) {
            val id = (k - first).mod(SLOTS)
            if (land.busway && id % 64 in 19..22) continue   // nothing in front of the station
            val p = props.trees[id % props.trees.size] ?: continue
            val size = 0.88f + id * 3 % 4 * 0.08f
            val s = 12 * k + into + id * 5 % 8 * 0.45f - 1.5f
            facing(p, s, 13.4f, size)
        }

        tex("uTex", 0, hedge)
        far(0.0045f, 0.5f, min(1f, speed / 7f) * 0.8f)
        f("uLamp", lamp * 0.8f)
        f("uUv", ((-14 - dist) / 24).toFloat(), 1f, 214f / 24f, -1f)
        stand(-14f, 11.7f, 0.16f, 214f, 1.5f)

        tex("uTex", 0, things)
        far(0.0045f, 0.5f)
        f("uLights", lights)
        var shown = land.busway || stop < -13f
        for (k in 7 downTo -1) {
            val s = -12f + 24f * k + dist.toFloat()
            if (!shown && s < stop) {
                busStop(stop)
                shown = true
            }
            use(pWall)
            f("uKind", 3f)
            f("uAxA", 0.16f, 0f, 0f)
            f("uAxB", 0f, 0f, 9f)
            f("uOrg", s, 9.5f, 0f)
            draw()
            use(pStand)
        }
        if (!shown) busStop(stop)
        // green for a moving car
        if (crossing > -20f) facing(if (speed > 1f) props.green else props.red, crossing - 0.29f, 9.65f, 1f, 0.18f)
    }

    /**
     * The viaduct behind the buildings. Its trains go the way of the car and faster, but only while the car moves,
     * so nothing has to be drawn for them when it stands still.
     */
    private fun railway(lights: Float) {
        rgb("uTint", CITY, 1.15f)
        f("uLights", lights)
        uv(props.pillar)
        for (i in 7 downTo 0) stand(i * 32 + (block % 32).toFloat(), 89f, 0f, props.pillar.w, props.pillar.h)
        for (i in 0 until TRAINS) {
            val s = ((360 + i * TRAIN_GAP - TRAIN_PACE * block).mod(TRAINS * TRAIN_GAP) - 300).toFloat()
            if (s < -80f || s > 400f) continue
            val (first, next) = land.trains[i % land.trains.size]
            for (c in 3 downTo 0) {
                val p = if (c % 3 == 0) first else next
                // the last one is the first one, turned around
                if (c == 3) f("uUv", p.u + p.uw, p.v + p.vh, -p.uw, -p.vh) else uv(p)
                stand(s + c * p.w, 91f, 9.1f, p.w, p.h)
            }
        }
        val deck = props.deck
        f("uUv", deck.u + deck.uw / 2, deck.v + deck.vh, 0f, -deck.vh)
        stand(-12f, 88f, 7.5f, 1400f, deck.h)
        val s = place(0, last = 30)
        if (s == NOWHERE) return
        uv(props.railStation)
        stand(s, 87.5f, 8f, props.railStation.w, props.railStation.h)
    }

    /** The big bus stop in the middle of the road: its end, its long side, and a bus in front of it. */
    private fun station(s: Float, lights: Float) {
        val front = props.station
        val end = props.stationEnd
        val bus = props.bus
        f("uLamp", lamp * 0.3f)
        f("uLights", lights)
        rgb("uTint", ROAD, 0.8f)
        uv(end)
        f("uOrg", s, 20f + end.w, 0f)
        f("uAxA", 0f, -end.w, 0f)
        f("uAxB", 0f, 0f, end.h)
        draw()
        rgb("uTint", ROAD)
        uv(front)
        stand(s, 20f, 0f, front.w, front.h)
        uv(bus)
        stand(s + 19f, 17f, 0f, bus.w, bus.h)
    }

    /** Its glass wall, its ceiling and its front, so it has depth when it passes. */
    private fun busStop(s: Float) {
        uv(props.stopBack)
        stand(s, 11.5f, 0.18f, props.stopBack.w, props.stopBack.h)
        uv(props.stopRoof)
        f("uOrg", s, 10.1f, 2.84f)
        f("uAxB", 0f, 1.4f, 0f)
        draw()
        uv(props.stopFront)
        stand(s, 10.1f, 0.18f, props.stopFront.w, props.stopFront.h)
    }

    /** Turned to the camera, with its middle at [s], [t]. */
    private fun facing(p: Props.Prop, s: Float, t: Float, size: Float, foot: Float = 0f) {
        val w = p.w * size
        uv(p)
        f("uOrg", s - 0.325f * w, t + 0.38f * w, foot)
        f("uAxA", 0.65f * w, -0.76f * w, 0f)
        f("uAxB", 0f, 0f, p.h * size)
        draw()
    }

    /** Along the road from [s], [t] metres to the side of the car. */
    private fun stand(s: Float, t: Float, foot: Float, length: Float, height: Float) {
        f("uOrg", s, t, foot)
        f("uAxA", length, 0f, 0f)
        f("uAxB", 0f, 0f, height)
        draw()
    }

    private fun uv(p: Props.Prop) = f("uUv", p.u, p.v + p.vh, p.uw, -p.vh)

    /** How fast it fades into the haze, and how much of it at most. */
    private fun far(rate: Float, most: Float, blur: Float = 0f) = f("uFar", rate + 0.06f * fog, most + (1 - most) * fog, blur)

    private fun car(moving: Boolean) {
        use(pCar)
        f("uRect", CAR_X, CAR_Y, CAR_W, CAR_H)
        f("uPart", 0f, 0f, 1f, 1f)
        tex("uTex", 0, tCar)
        rgb("uTint", CAR)
        rgb("uLift", LIFT)
        f("uSat", look[SAT])
        f("uFlash", flash)
        tex("uGloss", 1, tGloss)
        f("uMirror", shownDress.colour.mirror)
        tex("uEnv", 2, tEnv)
        // one street light every 24 m, in step with the posts
        f("uShine", if (moving) panShine.toFloat() else 0f, dist.toFloat() / 24f)
        rgb("uHaze", HAZE)
        f("uLamp", if (moving) lamp * pool * (1 - camera) else 0f)
        val a = land.around
        f("uAround", look[CITY] * LAND * a[0], look[CITY + 1] * LAND * a[1], look[CITY + 2] * LAND * a[2], a[3])
        body(moving)
    }

    /**
     * Wheels: real rolling angle. Past a few km/h the eight spokes would strobe on a 60 Hz screen,
     * so blend towards pre-blurred copies the way a camera shutter would.
     */
    private fun rims() {
        treads()
        use(pRim)
        tex("uTex", 0, tRim)
        val g = min(45f, step / stance.rolls * 57.3f * 0.75f)
        val i = if (g > BLUR[2]) 2 else if (g > BLUR[1]) 1 else 0
        f("uCellA", i.toFloat())
        f("uCellB", i + 1f)
        f("uMix", (g - BLUR[i]) / (BLUR[i + 1] - BLUR[i]))
        f("uRot", cos(angle).toFloat(), sin(angle).toFloat())
        stance.rims.forEachIndexed { n, r -> rim(r[0], r[1], r[2], r[3], r[4], if (n == 0) 1f else 0.86f) }
    }

    /**
     * The pattern of the tyres turns too. At speed it would strobe, or seem to stand still or run backwards. The eye sees no
     * grooves then but light and dark gliding by, so that is shown, never faster than can be followed from frame to frame.
     */
    private fun treads() {
        use(pTread)
        tex("uMap", 0, tTyres)
        tex("uTread", 1, tTread)
        f("uTurn", turn.toFloat())
        f("uMix", (step / stance.rolls * 57.3f - 1f).coerceIn(0f, 2f) / 2f)
        glBlendFunc(GL_DST_COLOR, GL_SRC_COLOR)
        TREAD_AT.forEachIndexed { n, r ->
            f("uRect", r[0], r[1], r[2], r[3])
            f("uCell", n * 0.5f)
            draw()
        }
        over()
    }

    private val warning get() = alerts.any { it != Alert.NONE }

    /** The hidden ones first: a tyre in view is in front of them. */
    private fun tyres() {
        val alerts = alerts
        if (alerts.all { it == Alert.NONE }) return
        over()
        use(pTyre)
        for (w in TYRE_ORDER) {
            val alert = alerts[w.ordinal]
            if (alert == Alert.NONE) continue
            val t = shapes[w.ordinal]
            f("uRect", t.area[0], t.area[1], t.area[2], t.area[3])
            f("uCentre", t.x, t.y)
            f("uInv", t.inverse[0], t.inverse[1], t.inverse[2], t.inverse[3])
            f("uSweep", t.sweep[0], t.sweep[1])
            if (alert == Alert.SEVERE) f("uColor", 1f, 0.20f, 0.13f) else f("uColor", 1f, 0.80f, 0.05f)
            f("uPulse", blink(clock, alert))
            f("uHidden", if (w == Wheel.FRONT_RIGHT || w == Wheel.REAR_RIGHT) 1f else 0f)
            draw()
        }
    }

    private fun glows(lift: Float) {
        glBlendFunc(GL_ONE, GL_ONE)
        use(pGlow)
        for (l in shownDress.car.headlights) glow(l[0], l[1], lift, l[2], 1f, 0.95f, 0.84f, beam * l[3])
        for (l in shownDress.car.daylights) glow(l[0], l[1], lift, l[2], 0.9f, 0.96f, 1f, (0.25f + 0.5f * beam) * l.getOrElse(3) { 1f })
    }

    private fun rain() {
        use(pRain)
        f("uRect", -vp.offX, -vp.offY, vp.dw, vp.dh)
        tex("uTex", 0, tRain)
        f("uAspect", vp.dw / vp.dh)
        f("uAmount", min(1f, rain * 1.1f))
        f("uSlant", 0.06f + min(speed, 30f) * 0.012f)
        f("uFallA", 0f, (clock * 1.9 % 1.0).toFloat())
        f("uFallB", 0.37f, (clock * 2.6 % 1.0).toFloat())
        f("uColor", 0.35f + 0.65f * look[HAZE], 0.35f + 0.65f * look[HAZE + 1], 0.35f + 0.65f * look[HAZE + 2])
        draw()
    }

    private fun scrim() {
        use(pScrim)
        f("uRect", -vp.offX, -vp.offY, vp.dw, vp.dh)
        f("uDark", look[SCRIM])
        f("uRail", RAIL_W - vp.offX)
        draw()
    }

    private fun wall(kind: Float, t: Float, h: Float, dt: Float, dh: Float) {
        f("uKind", kind)
        f("uOrg", -14f, t, h)
        f("uAxB", 0f, dt, dh)
        draw()
    }

    /** Wheel ellipse in car-photo pixels. */
    private fun rim(x: Float, y: Float, a: Float, b: Float, tilt: Float, dim: Float) {
        val c = cos(tilt) * CAR_K
        val s = sin(tilt) * CAR_K
        rgb("uTint", CAR, dim)
        f("uCentre", CAR_X + x * CAR_K, CAR_Y + y * CAR_K)
        f("uMat", a * c, a * s, -b * s, b * c)
        draw()
    }

    private fun glow(x: Float, y: Float, lift: Float, r: Float, cr: Float, cg: Float, cb: Float, k: Float) {
        if (k < 0.01f) return
        f("uRect", CAR_X + x * CAR_K - r, CAR_Y + y * CAR_K - lift - r, 2 * r, 2 * r)
        f("uColor", cr * k, cg * k, cb * k)
        draw()
    }

    // ---------------------------------------------------------------- GL helpers

    private fun use(p: Program) {
        cur = p
        glUseProgram(p.id)
        glUniform4fv(p.loc("uView"), 1, viewU, 0)
    }

    private fun over() {
        glEnable(GL_BLEND)
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
    }

    private fun draw() = glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    private fun f(n: String, a: Float) = glUniform1f(cur.loc(n), a)
    private fun f(n: String, a: Float, b: Float) = glUniform2f(cur.loc(n), a, b)
    private fun f(n: String, a: Float, b: Float, c: Float) = glUniform3f(cur.loc(n), a, b, c)
    private fun f(n: String, a: Float, b: Float, c: Float, d: Float) = glUniform4f(cur.loc(n), a, b, c, d)
    private fun rgb(n: String, i: Int, k: Float = 1f) = f(n, look[i] * k, look[i + 1] * k, look[i + 2] * k)

    private fun tex(n: String, unit: Int, id: Int) {
        glActiveTexture(GL_TEXTURE0 + unit)
        glBindTexture(GL_TEXTURE_2D, id)
        glUniform1i(cur.loc(n), unit)
    }

    private fun text(path: String) = context.assets.open(path).bufferedReader().use { it.readText() }

    private fun bitmap(name: String): Bitmap = context.assets.open("tex/$name").use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inScaled = false })
    } ?: error("Cannot decode $name")

    /** The picture of the car, painted and with its plate on, and what it mirrors. */
    private fun carIn(d: Dress): CarPictures {
        val car = context.assets.open("tex/${d.car.picture}").use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inScaled = false; inMutable = true })
        } ?: error("Cannot decode ${d.car.picture}")
        if (!d.colour.original) bitmap(d.car.mask).let { mask ->
            d.colour.paint(car, mask)
            mask.recycle()
        }
        Plate.draw(context, car, d.car.plate, d.plate, d.blueStrip)
        return CarPictures(d, car, bitmap(d.car.gloss), bitmap(d.car.rim), bitmap(d.car.tyres))
    }

    private fun showCar(pictures: CarPictures) {
        shownDress = pictures.dress
        shapes = Wheel.entries.map { TyreShape.of(it, stance) }
        tCar = upload(pictures.car, GL_CLAMP_TO_EDGE, GL_CLAMP_TO_EDGE)
        tGloss = upload(pictures.gloss, GL_CLAMP_TO_EDGE, GL_CLAMP_TO_EDGE, mip = false)
        tRim = upload(pictures.rim, GL_CLAMP_TO_EDGE, GL_CLAMP_TO_EDGE)
        tTyres = upload(pictures.tread, GL_CLAMP_TO_EDGE, GL_CLAMP_TO_EDGE, mip = false)
    }

    private fun makeSky(key: String, bmp: Bitmap) =
        SkyTex(key, upload(bmp, GL_REPEAT, GL_CLAMP_TO_EDGE), looks.getValue(key))

    private fun show(l: Land, pictures: LandPictures) {
        l.strips.zip(pictures.strips).forEach { (s, bmp) -> s.tex = upload(bmp, GL_REPEAT, GL_CLAMP_TO_EDGE) }
        // in the country only the near strip has them
        (if (l.town != null) listOf(l.far, l.near) else listOf(l.near)).filterNotNull().zip(pictures.lights).forEach { (s, bmp) -> s.lights = upload(bmp, GL_REPEAT, GL_CLAMP_TO_EDGE) }
        tEnv = upload(pictures.mirror, GL_REPEAT, GL_CLAMP_TO_EDGE, mip = false)
        l.rowTex = pictures.row?.let { upload(it, GL_REPEAT, GL_CLAMP_TO_EDGE) } ?: 0
        pictures.street.forEachIndexed { i, bmp -> l.streetTex[i] = upload(bmp, if (i < 3) GL_REPEAT else GL_CLAMP_TO_EDGE, GL_CLAMP_TO_EDGE) }
    }

    private fun upload(bmp: Bitmap, wrapS: Int, wrapT: Int, mip: Boolean = true): Int {
        val id = IntArray(1)
        glGenTextures(1, id, 0)
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_2D, id[0])
        GLUtils.texImage2D(GL_TEXTURE_2D, 0, bmp, 0)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, wrapS)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, wrapT)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, if (mip) GL_LINEAR_MIPMAP_LINEAR else GL_LINEAR)
        if (mip) glGenerateMipmap(GL_TEXTURE_2D)
        if (mip && "GL_EXT_texture_filter_anisotropic" in (glGetString(GL_EXTENSIONS) ?: "")) {
            glTexParameterf(GL_TEXTURE_2D, 0x84FE, 4f)
        }
        bmp.recycle()
        return id[0]
    }

    private fun free(t: Target) {
        glDeleteFramebuffers(1, intArrayOf(t.fbo), 0)
        glDeleteTextures(1, intArrayOf(t.tex), 0)
    }

    private fun target(w: Int, h: Int): Target {
        val t = IntArray(1)
        val fb = IntArray(1)
        glGenTextures(1, t, 0)
        glBindTexture(GL_TEXTURE_2D, t[0])
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, max(1, w), max(1, h), 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glGenFramebuffers(1, fb, 0)
        glBindFramebuffer(GL_FRAMEBUFFER, fb[0])
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, t[0], 0)
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        return Target(fb[0], t[0], max(1, w), max(1, h))
    }

    private fun program(vert: String, frag: String): Program {
        val id = glCreateProgram()
        for ((type, name) in listOf(GL_VERTEX_SHADER to "$vert.vert", GL_FRAGMENT_SHADER to "$frag.frag")) {
            val s = glCreateShader(type)
            glShaderSource(s, text("shaders/$name"))
            glCompileShader(s)
            val ok = IntArray(1)
            glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) Log.e(TAG, "$name: ${glGetShaderInfoLog(s)}")
            glAttachShader(id, s)
            glDeleteShader(s)
        }
        glBindAttribLocation(id, 0, "aPos")
        glLinkProgram(id)
        val ok = IntArray(1)
        glGetProgramiv(id, GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) Log.e(TAG, "$vert+$frag: ${glGetProgramInfoLog(id)}")
        return Program(id)
    }

    companion object {
        const val RAIL_W = 148f
        private const val HORIZON = 297f   // as in world.vert
        private val TYRE_ORDER = listOf(Wheel.REAR_RIGHT, Wheel.FRONT_RIGHT, Wheel.REAR_LEFT, Wheel.FRONT_LEFT)
        private const val TAG = "Scene"
        /** Metres until the mirrored surroundings repeat. Longer than life, so they glide instead of flicker. */
        const val SHINE_M = 60.0
        private const val ROWS = 6
        /** Places for a tree, 12 m apart, until the street begins anew. */
        const val SLOTS = 192
        /** Of the buildings across the street, in metres: how far they are, how high the picture is and how long. */
        private const val SIDE_T = 60f
        private const val SIDE_H = 24f
        private const val SIDE_L = 256.0
        private const val NOWHERE = -1000f
        /** How many trains, the metres between them, and how fast they overtake: TRAIN_PACE * SLOTS * 12 = TRAINS * TRAIN_GAP. */
        const val TRAINS = 3
        const val TRAIN_GAP = 691.2
        const val TRAIN_PACE = 0.9
        /** Headlights that are on in daylight. */
        private const val DAY_BEAM = 0.8f
        /** The landscape photos are darker than the skyline drawings. */
        private const val LAND = 1.7f
        private const val CAR_X = 722f
        private const val CAR_Y = 128f
        private const val CAR_K = 0.5f
        private const val CAR_W = 900f
        private const val CAR_H = 559.5f

        /** The front and the rear tyre in view, in design pixels, as in tread.py. */
        private val TREAD_AT = arrayOf(floatArrayOf(1130f, 440f, 200f, 225f), floatArrayOf(1405f, 395f, 200f, 215f))
        /** How often tread.png goes round a tyre, and how much of it may go by in a frame. */
        private const val TREADS = 16
        private const val TURN_MAX = 0.15

        /** Design pixels the body moves up or down at most. */
        private const val LIFT_MAX = 9f
        private const val PX_PER_M = 220f
        private const val MESH_X = 96
        private const val MESH_Y = 60
        private const val MESH_POINTS = MESH_Y * (2 * MESH_X + 4)

        private fun lift(m: Float) = LIFT_MAX * tanh(m * PX_PER_M / LIFT_MAX)

        /** The unit square as one long strip, its rows joined by triangles without area. */
        private fun mesh(): FloatArray {
            val out = FloatArray(MESH_POINTS * 2)
            var n = 0
            fun point(x: Int, y: Int) {
                out[n++] = x.toFloat() / MESH_X
                out[n++] = y.toFloat() / MESH_Y
            }
            for (y in 0 until MESH_Y) {
                point(0, y)
                for (x in 0..MESH_X) {
                    point(x, y)
                    point(x, y + 1)
                }
                point(MESH_X, y + 1)
            }
            return out
        }
        private val BLUR = floatArrayOf(0f, 10f, 24f, 45f)

        // field offsets in looks.json
        private const val HAZE = 0
        private const val CITY = 3
        private const val CLEAR = 6
        private const val LIGHTS = 7
        private const val ROAD = 8
        private const val CAR = 11
        private const val LIFT = 14
        private const val SAT = 17
        private const val SHADOW = 18
        private const val LAMP = 19
        private const val SCRIM = 20
        private const val FIELDS = 21
    }
}
