package com.ekatama.carlauncher

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LogicTest {
    @Test
    fun `backdrop follows the clock and wraps past midnight`() {
        assertEquals(DayPart.MALAM, DayPart.at(0f))
        assertEquals(DayPart.MALAM, DayPart.at(4.99f))
        assertEquals(DayPart.PAGI, DayPart.at(5f))
        assertEquals(DayPart.SIANG, DayPart.at(10f))
        assertEquals(DayPart.SIANG, DayPart.at(15.4f))
        assertEquals(DayPart.SORE, DayPart.at(17.7f))
        assertEquals(DayPart.MALAM, DayPart.at(18.25f))
        assertEquals(DayPart.MALAM, DayPart.at(23.99f))
    }

    @Test
    fun `reads what airports observe`() {
        val expected = mapOf(
            "METAR WIII 240830Z 27012KT 9999 SCT018 32/24 Q1007 NOSIG" to (Sky.CLOUDY to 0f),
            "METAR WIHH 240000Z 21005KT 7000 FEW020 28/25 Q1010 NOSIG" to (Sky.CLEAR to 0f),
            "METAR WADD 231930Z VRB02KT 7000 -RA FEW015CB BKN016 27/27 Q1009 TEMPO TL2100 +TSRA" to (Sky.RAIN to 0.4f),
            "METAR WIHH 230700Z 27010KT 7000 -TSRA SCT016 FEW017CB 31/24 Q1008 RMK CB TO W" to (Sky.STORM to 0.4f),
            "METAR WIII 230700Z 27010KT 2000 +SHRA OVC010 25/24 Q1008" to (Sky.RAIN to 1f),
            // rain that is only expected, or nearby, is not rain here
            "METAR WIII 230700Z 27010KT 9999 VCSH SCT016 31/24 Q1008 TEMPO 3000 TSRA" to (Sky.CLOUDY to 0f),
            "SPECI WARR 240843Z 10007KT 9999 TS SCT020CB 32/27 Q1006 NOSIG" to (Sky.STORM to 0f),
            "METAR WIII 222230Z 25003KT 5000 HZ OVC017 25/25 Q1009" to (Sky.OVERCAST to 0f),
            "METAR WICC 222230Z 00000KT 0300 FG VV001 20/20 Q1012" to (Sky.FOG to 0f),
            "METAR WIII 222230Z 25003KT CAVOK 25/25 Q1009" to (Sky.CLEAR to 0f),
        )
        for ((raw, state) in expected) assertEquals(raw, state, Weather.metar(raw))
        assertEquals(null, Weather.metar("METAR WIII 222230Z NIL="))
    }

    @Test
    fun `takes the nearest airport with a recent report`() {
        fun report(name: String, lat: Double, lon: Double, minutes: Int, wx: String) =
            """{"obsTime":${600_000 - minutes * 60},"temp":32,"lat":$lat,"lon":$lon,"name":"$name, JK, ID","rawOb":"METAR XXXX 240830Z 29011KT 8000 ${wx}SCT018 32/24 Q1007"}"""
        fun at(vararg r: String) = Weather.fromAirports(r.joinToString(",", "[", "]"), -6.2, 106.8, 600_000_000)
        val halim = report("Halim", -6.267, 106.891, 20, "")
        val hatta = report("Hatta", -6.125, 106.659, 10, "-RA ")
        assertEquals(Weather(Sky.CLOUDY, 0f, 32f, 598_800_000, "Halim", 13), at(hatta, halim))
        // a stale one does not count, a later one from the same place wins
        assertEquals("Hatta", at(hatta, report("Halim", -6.267, 106.891, 120, ""))?.station)
        assertEquals(0.4f, at(halim, report("Halim", -6.267, 106.891, 5, "-RA "))?.rain)
        assertEquals(null, at(report("Bandung", -6.9, 107.58, 5, "")))
        assertEquals(null, at())
        assertEquals(null, Weather.fromAirports("", -6.2, 106.8, 0))
    }

    private val metre = 1 / 111_195.0   // degrees of latitude

    @Test
    fun `speed filter trusts the receiver and bridges fixes without speed`() {
        val f = SpeedFilter()
        assertEquals(16.7f, f.next(1_000, 0.0, 0.0, 16.7f, 5f), 0f)
        assertEquals(16.7f, f.next(1_600, 0.0, 0.0, null, 5f), 0f)
        assertEquals(16.7f, f.next(2_600, 0.0, 0.0, null, 5f), 0f)
        assertEquals(0f, f.next(3_000, 0.0, 0.0, 0.4f, 5f), 0f)
    }

    @Test
    fun `speed filter measures distance when the chip has no speed`() {
        val f = SpeedFilter()
        assertEquals(0f, f.next(1_000, 500 * metre, 0.0, null, 5f), 0f)    // first fix: nothing to compare with
        assertEquals(0f, f.next(2_000, 501.5 * metre, 0.0, null, 8f), 0f)  // wander
        assertEquals(12f, f.next(3_000, 513.5 * metre, 0.0, null, 8f), 0.05f)
        assertEquals(12f, f.next(3_400, 513.5 * metre, 0.0, null, 8f), 0.05f) // repeated position, too soon to judge
        assertEquals(12f, f.next(4_000, 525.5 * metre, 0.0, null, 8f), 0.05f)
        assertEquals(0f, f.next(5_000, 9_000 * metre, 0.0, null, 8f), 0f)  // GPS jump
    }

    @Test
    fun `every state has a look and a sky picture`() {
        val looks = JSONObject(File("src/main/assets/looks.json").readText())
        val fields = looks.getJSONArray("fields").length()
        assertEquals(21, fields)
        for (p in DayPart.entries) for (s in Sky.entries) {
            val key = SceneState(p, s).key
            assertEquals(key, fields, looks.getJSONArray(key).length())
            assertTrue(key, File("src/main/assets/tex/sky_$key.webp").exists())
        }
    }

    @Test
    fun `a plate number is tidied up`() {
        assertEquals("B 2708 FMN", plateText(null))
        assertEquals("B 2708 FMN", plateText("  "))
        assertEquals("B 2708 FMN", plateText("b2708fmn"))
        assertEquals("AB 1 C", plateText("ab-1.c"))
        assertEquals("D 1234", plateText("d 1234"))
        assertEquals("AYLA", plateText("ayla"))
        assertEquals("AYLA RS DEL", plateText("ayla rs deluxe"))
    }

    @Test
    fun `an electric car has the blue strip on its plate unless the user wants otherwise`() {
        val cars = Cars(JSONArray(File("src/main/assets/cars.json").readText()))
        assertEquals(listOf("air_ev"), cars.all.filter { blueStrip(null, it) }.map { it.key })
        for (car in cars.all) {
            assertTrue(blueStrip(PLATE_EV, car))
            assertFalse(blueStrip(PLATE_WHITE, car))
        }
    }

    @Test
    fun `every scenery has its pictures`() {
        val json = JSONObject(File("src/main/assets/scenery.json").readText())
        assertEquals(Scenery.entries.map { it.key }.toSet(), json.keySet())
        for (s in Scenery.entries) {
            val land = json.getJSONObject(s.key)
            assertTrue(File("src/main/assets/tex/${land.getString("mirror")}").exists())
            assertEquals(4, land.getJSONArray("around").length())
            assertTrue(land.getString("ground") in listOf("street", "grass", "water", "forest", "paddy", "tea"))
            assertEquals(s == Scenery.CITY, land.optJSONArray("far") == null)   // cities are drawn by Skyline
            for (strip in listOfNotNull(land.optJSONArray("far"), land.optJSONArray("near"))) {
                assertEquals(5, strip.length())
                assertTrue(strip.getString(0), File("src/main/assets/tex/${strip.getString(0)}").exists())
            }
        }
        for (s in listOf("teh", "sawah")) for (k in listOf("lights", "row")) assertTrue(File("src/main/assets/tex/${json.getJSONObject(s).getString(k)}").exists())
        assertEquals(Scenery.CITY, Scenery.of(null))
        assertEquals(Scenery.LAKE, Scenery.of("danau"))
    }

    @Test
    fun `car stays fully on screen on common head units`() {
        for ((w, h) in listOf(800 to 480, 1024 to 600, 1280 to 720, 1280 to 800, 1920 to 720, 1920 to 1080, 2000 to 1200)) {
            val v = Viewport(w, h)
            assertTrue(v.offX >= -0.01f && v.offY >= -0.01f)
            assertTrue("$w x $h", (1592 + v.offX) * v.scale <= w && (655 + v.offY) * v.scale <= h)
        }
    }

    @Test
    fun `camera picture has the perspective of the road`() {
        for ((w, h) in listOf(1672 to 941, 1280 to 720, 1920 to 720, 1280 to 800)) {
            val v = Viewport(w, h)
            val m = cameraMatrix(v)
            // the front and the rear tyre on the ground, a place far ahead and one above the road
            for ((s, t, up) in listOf(Triple(0f, 0f, 0f), Triple(2.455f, 0f, 0f), Triple(40f, 9f, 0f), Triple(3f, 5f, 1.5f))) {
                val clip = FloatArray(4) { m[it] * s + m[4 + it] * t + m[8 + it] * up + m[12 + it] }
                // as in world.vert
                val x = 0.627f + s * 0.650f - t * 0.760f
                val z = 4.140f + s * 0.760f + t * 0.650f
                assertEquals(1004f + 1473f * x / z, (clip[0] / clip[3] + 1) / 2 * v.dw - v.offX, 0.05f)
                assertEquals(297f + 1473f * (1.006f - up) / z, (1 - clip[1] / clip[3]) / 2 * v.dh - v.offY, 0.05f)
                assertEquals(z - 1, clip[2], 0.001f)
                assertEquals(z, clip[3], 0.001f)
            }
        }
        assertEquals(0.745f, Stance().middle, 0.0001f)
    }

    @Test
    fun `camera picture is no larger than needed`() {
        assertEquals(1024 to 600, cameraSize(1024, 600))
        for ((w, h) in listOf(1920 to 1080, 1920 to 720, 2000 to 1200, 1280 to 720)) {
            val (cw, ch) = cameraSize(w, h)
            assertTrue("$cw x $ch", cw * ch <= 1280 * 720 && cw * ch > 1260 * 700)
            assertEquals(w.toFloat() / h, cw.toFloat() / ch, 0.01f)
        }
    }

    @Test
    fun `cameras come on below one speed and go off above the other`() {
        val gate = SpeedGate(40, 45)
        val car = SlowCar()
        var now = 0L
        fun at(kmh: Float?, seconds: Int = 1): Boolean {
            repeat(seconds) {
                now += 1_000
                car.next(kmh, now, gate)
            }
            return car.slow
        }
        assertTrue("parked at first", car.slow)
        assertTrue("no signal in the garage", at(null, 30))
        assertTrue(at(44.9f, 30))
        assertFalse(at(45.1f))
        assertFalse("still between the two", at(41f, 30))
        assertFalse("one odd fix", at(0f))
        assertFalse(at(60f))
        assertFalse("a tunnel on the highway", at(null, 60))
        assertFalse(at(39f, 2))
        assertTrue(at(39f))
        assertFalse("only changes count", car.next(20f, now + 1_000, gate))
        assertTrue(car.next(80f, now + 2_000, gate))
    }

    @Test
    fun `speed limits keep their distance`() {
        assertEquals(SpeedGate(40, 45), SpeedGate())
        assertEquals(SpeedGate(45, 50), SpeedGate().withOn(45))
        assertEquals(SpeedGate(35, 45), SpeedGate().withOn(35))
        assertEquals(SpeedGate(35, 40), SpeedGate().withOff(40))
        assertEquals(SpeedGate(5, 10), SpeedGate(5, 10).withOff(5))
        assertEquals(SpeedGate(5, 10), SpeedGate(5, 10).withOn(0))
        assertEquals(SpeedGate(115, 120), SpeedGate(115, 120).withOn(120))
    }

    @Test
    fun `parking views show the car where it was designed, on every screen`() {
        for (v in listOf(Viewport(1672, 941), Viewport(1024, 600), Viewport(1920, 720))) {
            for (view in listOf(ParkView.AHEAD, ParkView.FROM_FRONT, ParkView.FROM_BEHIND)) {
                val m = view.matrix(v)
                for ((tail, side, up) in listOf(Triple(0f, -0.8f, 0f), Triple(2.45f, 0.8f, 0f), Triple(1f, 0f, 1.5f), Triple(6f, 2f, 0f))) {
                    val clip = FloatArray(4) { m[it] * tail + m[4 + it] * side + m[8 + it] * up + m[12 + it] }
                    val (x, y) = view.pixel(tail.toDouble(), side.toDouble(), up.toDouble())
                    assertEquals(x, (clip[0] / clip[3] + 1) / 2 * v.dw - v.offX, 0.1f)
                    assertEquals(y, (1 - clip[1] / clip[3]) / 2 * v.dh - v.offY, 0.1f)
                    assertTrue("between near and far", clip[2] > -clip[3] && clip[2] < clip[3])
                }
            }
        }
        // ahead: seen from behind, the tail is closer to the lower edge and the left of the car is on the left
        fun ParkView.y(tail: Double) = pixel(tail, 0.0, 0.0).second
        fun ParkView.x(side: Double) = pixel(1.0, side, 0.0).first
        for (view in listOf(ParkView.AHEAD, ParkView.FROM_BEHIND)) assertTrue(view.y(3.0) > view.y(0.0) && view.x(0.8) > view.x(-0.8))
        assertTrue(ParkView.FROM_FRONT.y(3.0) < ParkView.FROM_FRONT.y(0.0) && ParkView.FROM_FRONT.x(0.8) < ParkView.FROM_FRONT.x(-0.8))
    }

    @Test
    fun `tyre marks follow the car while parking`() {
        for (view in listOf(ParkView.AHEAD, ParkView.FROM_FRONT, ParkView.FROM_BEHIND)) for (w in Wheel.entries) {
            val t = view.tyres[w.ordinal]
            val tail = if (w == Wheel.FRONT_LEFT || w == Wheel.FRONT_RIGHT) 0.0 else 2.45
            val side = if (w == Wheel.FRONT_LEFT || w == Wheel.REAR_LEFT) -0.79 else 0.62
            val (a, b, c, d) = t.inverse
            val outline = List(36) { Math.toRadians(it * 10.0) }.map { view.pixel(tail + 0.29 * Math.cos(it), side, 0.29 + 0.29 * Math.sin(it)) }
            for ((x, y) in outline) {
                assertTrue("$w", Math.hypot((a * (x - t.x) + b * (y - t.y)).toDouble(), (c * (x - t.x) + d * (y - t.y)).toDouble()) < 1.06)
                assertTrue("$w", x > t.area[0] + 40 && x < t.area[0] + t.area[2] - 40 && y > t.area[1] + 40 && y < t.area[1] + t.area[3] - 40)
            }
            // and what is drawn is as large as the tyre, but for what is added to a narrow one
            val det = Math.abs(a * d - b * c)
            val wide = Math.hypot(d.toDouble(), b.toDouble()) / det - outline.maxOf { (x, _) -> Math.abs(x - t.x) }
            val high = Math.hypot(c.toDouble(), a.toDouble()) / det - outline.maxOf { (_, y) -> Math.abs(y - t.y) }
            assertTrue("$w $wide $high", wide > -4 && wide < 9 && high > -4 && high < 9)
            // never so thin that its outline would run on beyond its ends
            assertTrue("$w", Math.abs(t.inverse[0] * t.inverse[3] - t.inverse[1] * t.inverse[2]) < 1 / (9f * 30f))
        }
    }

    @Test
    fun `roof can be tapped in reverse gear`() {
        for (view in listOf(ParkView.FROM_FRONT, ParkView.FROM_BEHIND)) {
            val (left, top, right, bottom) = view.roof
            assertTrue("${view.roof.toList()}", right - left > 200 && bottom - top > 200 && left > 700 && right < 1672 && top > 60 && bottom < 941)
            // the tyres on the side that is seen stay free
            assertFalse(view.underRoof(Wheel.FRONT_LEFT) || view.underRoof(Wheel.REAR_LEFT))
        }
    }

    @Test
    fun `rear camera lies inside the picture`() {
        for (v in listOf(Viewport(1672, 941), Viewport(1024, 600), Viewport(1920, 720))) {
            val (w, h) = cameraSize(v.width, v.height)
            val p = Parking(ParkView.FROM_FRONT, listOf(0.8f, 0.2f, 0f), "B 1 A", listOf(170f, v.offY + 65f, 510f, 292f))
            val (l, t, wide, high) = p.shot(v, w, h).inset!!.toList()
            assertTrue(l >= 0 && t >= 0 && l + wide <= w && t + high <= h)
            assertEquals(510f / 292f, wide.toFloat() / high, 0.03f)
        }
    }

    @Test
    fun `knows what 360 Viewer answers`() {
        assertEquals(CameraState.LIVE, CameraState.of(1))
        assertEquals(CameraState.NOT_ALLOWED, CameraState.of(5))
        assertNull(CameraState.of(9))
    }

    @Test
    fun `card follows whatever started playing last`() {
        class P(val playing: Boolean, val titled: Boolean = true)
        fun choose(all: List<P>, current: P? = null, started: P? = null) = choosePlayer(all, current, started, { it.playing }, { it.titled })

        val youtube = P(true)
        val bluetooth = P(true)
        val nameless = P(true, titled = false)
        val paused = P(false)
        val idle = P(false, titled = false)
        assertEquals(bluetooth, choose(listOf(youtube, bluetooth), current = youtube, started = bluetooth))
        assertEquals(bluetooth, choose(listOf(youtube, bluetooth), current = bluetooth))
        assertEquals(youtube, choose(listOf(paused, nameless, youtube), current = paused))
        // Bluetooth without track info is still better than a paused song
        assertEquals(nameless, choose(listOf(paused, nameless), current = paused))
        assertEquals(paused, choose(listOf(idle, paused)))
        assertEquals(null, choose(listOf(idle), current = idle))
        // a session that is gone does not stay on the card
        assertEquals(paused, choose(listOf(paused), current = youtube))
    }

    @Test
    fun `navigation card needs a distance`() {
        for (d in listOf("350 m", "1.2 km", "0 m", "٣٥٠ م")) assertTrue(d, isRoute(d))
        for (d in listOf("CarPlay", "DiPlay", "", null)) assertTrue("$d", !isRoute(d))
    }

    @Test
    fun `tells why there is no navigation card`() {
        assertEquals(NavState.ROUTE, navState("350 m"))
        assertEquals(NavState.NO_TURNS, navState("CarPlay"))
        assertEquals(NavState.NO_CARPLAY, navState("DiPlay"))
        assertEquals(NavState.SILENT, navState(null))
    }

    @Test
    fun `opens the Bluetooth app once per start of the head unit`() {
        val last = Wake(5, 100_000, 0)
        assertTrue(Wake(5, 100_000, 0).isNew(null))
        assertTrue(!Wake(5, 900_000, 0).isNew(last))              // still the same journey
        assertTrue(!Wake(5, 900_000, 20_000).isNew(last))
        assertTrue(Wake(5, 9_000_000, 8_000_000).isNew(last))     // woke up
        assertTrue(Wake(6, 200_000, 0).isNew(last))               // booted
        assertTrue(Wake(5, 40_000, 0).isNew(last))
    }

    @Test
    fun `reads the song from the navigation widget`() {
        assertEquals(CarPlaySong("Gut Genug", "KITSCHKRIEG", true, "p"), carPlaySong("♪ Gut Genug — KITSCHKRIEG", "p"))
        assertEquals(CarPlaySong("A — B", "C", false, "p"), carPlaySong("❚❚ A — B — C", "p"))
        assertEquals(CarPlaySong("Podcast", "", true, "p"), carPlaySong("♪ Podcast", "p"))
        for (t in listOf(null, "", "♪ ")) assertEquals(null, carPlaySong(t, "p"))
    }

    /** [seconds] of CarLink repeating the same turn, from second [from]. */
    private fun TurnMemory.drive(from: Int, seconds: Int, distance: String = "350 m") {
        for (s in from..from + seconds) seen(NavInfo(null, distance, "Jl. Asia Afrika", "17:42"), s * 1000L)
    }

    @Test fun `a widget that is being replaced does not end the route`() {
        val m = TurnMemory()
        m.seen(NavInfo(null, "350 m", "Jl. Braga", "17:42"), 1_000)
        m.lost(NavState.SILENT, 11_000)
        m.lost(NavState.NEVER_DRAWN, 16_000)
        m.lost(NavState.NO_TURNS, 17_000)
        assertEquals("350 m", m.current(200_000)?.distance)
        m.lost(NavState.NO_CARPLAY, 201_000)
        assertEquals(null, m.current(202_000))
    }

    @Test
    fun `keeps the turn while the iPhone is silent at a standstill`() {
        val m = TurnMemory()
        m.drive(0, 30)
        assertEquals(0L, m.current(30_000)!!.heldSince)
        m.lost(NavState.NO_TURNS, 31_000)
        assertEquals("350 m", m.current(32_000)!!.distance)
        assertEquals(30_000L, m.current(500_000)!!.heldSince)
        assertEquals(null, m.current(640_000))
        // and it does not come back by itself
        assertEquals(null, m.current(100_000))
    }

    @Test
    fun `counts a held turn down when the car moves on, until it is reached`() {
        val m = TurnMemory()
        m.drive(0, 30)
        m.lost(NavState.NO_TURNS, 31_000)
        m.moved(120f)
        assertEquals("±230 m", m.current(40_000)!!.distance)
        m.moved(235f)
        assertEquals(null, m.current(50_000))

        // far away still, but too long ago to rely on
        m.drive(100, 30, "4.2 km")
        m.lost(NavState.NO_TURNS, 131_000)
        m.moved(1_000f)
        assertTrue(m.current(180_000)!!.distance.startsWith("±3"))
        assertEquals(null, m.current(191_000))
    }

    @Test
    fun `a route that ends or a dropped connection clears the card soon`() {
        val m = TurnMemory()
        // new distances up to the end: the iPhone was not silent
        for (s in 0..40) m.seen(NavInfo(null, "${500 - s * 10} m", "", ""), s * 1000L)
        m.lost(NavState.NO_TURNS, 41_000)
        assertTrue(m.current(45_000) != null)      // could be a new route being worked out
        assertEquals(null, m.current(61_000))
        m.drive(100, 60)
        m.lost(NavState.NO_TURNS, 161_000)
        assertTrue(m.current(300_000) != null)
        m.lost(NavState.NO_CARPLAY, 301_000)
        assertEquals(null, m.current(302_000))
        // back in time: the turn is current again
        m.drive(400, 5)
        m.lost(NavState.NO_CARPLAY, 406_000)
        assertTrue(m.current(410_000)!!.heldSince != 0L)
        m.drive(412, 1)
        assertEquals(0L, m.current(413_000)!!.heldSince)
    }

    @Test
    fun `reads distances as the widget writes them`() {
        assertEquals(350f, metres("350 m"))
        assertEquals(1200f, metres("1.2 km"))
        assertEquals(1200f, metres("1,2 km"))
        assertEquals(12000f, metres("12 km"))
        assertEquals(null, metres("٣٥٠ م"))
    }

    @Test
    fun `light mode starts on weak devices and caps the background size`() {
        val gb = 1_000_000_000L
        assertTrue(isWeak(false, 2 * gb, 8))
        assertTrue(isWeak(false, 4 * gb, 4))
        assertTrue(isWeak(true, 4 * gb, 8))
        assertTrue(!isWeak(false, 4 * gb, 8))

        assertEquals(1f, sceneScale(2000, 1200, lite = false, level = 0), 0f)
        assertEquals(1f, sceneScale(1024, 600, lite = true, level = 0), 0f)
        val s = sceneScale(2000, 1200, lite = true, level = 0)
        assertEquals(1280f * 720f, 2000 * s * 1200 * s, 2000f)
        assertTrue(sceneScale(2000, 1200, lite = true, level = 2) < s)
    }

    @Test
    fun `music is resumed after a direction only`() {
        // stopped by the direction: play two seconds after the voice, and once more if that did not help
        PromptPause().run {
            assertTrue(voices(1, 10_000))
            paused(10_300)
            assertEquals(25_300L, due())
            voices(0, 14_000)
            assertEquals(16_000L, due())
            pressed(16_000)
            assertEquals(20_000L, due())
            pressed(20_000)
            assertEquals(null, due())
        }
        // stopped just before the voice, which is followed by a second one
        PromptPause().run {
            paused(9_500)
            assertEquals(null, due())
            voices(1, 10_000)
            voices(0, 12_000)
            voices(1, 13_000)
            voices(0, 16_000)
            assertEquals(18_000L, due())
            cancel()
            assertEquals(null, due())
        }
        // resumed, then paused by the driver
        PromptPause().run {
            voices(1, 10_000)
            paused(10_300)
            voices(0, 12_000)
            pressed(14_000)
            cancel()
            paused(14_800)
            assertEquals(null, due())
            // the next direction counts again
            cancel()
            assertTrue(voices(1, 30_000))
            paused(30_200)
            voices(0, 33_000)
            assertEquals(35_000L, due())
        }
        // paused by the driver: long before or after a voice, or with the button on the card
        PromptPause().run {
            paused(1_000)
            voices(1, 10_000)
            voices(0, 12_000)
            assertEquals(null, due())
            cancel()
            paused(16_000)
            assertEquals(null, due())
            cancel()
            voices(1, 20_000)
            wanted(20_500)
            paused(20_900)
            voices(0, 22_000)
            assertEquals(null, due())
        }
        // a voice track that stays open is not a direction
        PromptPause().run {
            voices(1, 10_000)
            paused(60_000)
            assertEquals(null, due())
            cancel()
            voices(0, 61_000)
            paused(62_000)
            assertEquals(null, due())
        }
    }

    /** The largest and last output of a sensor that sits at an angle; [force] gives forward and upward m/s² over time. */
    private fun felt(force: (Float) -> Pair<Float, Float>): Float {
        val v = Vertical()
        var most = 0f
        for (i in 0..500) {
            val (forward, up) = force(i * 0.02f)
            val u = 9.81f + up
            // leaning back by 30 degrees
            most = maxOf(most, kotlin.math.abs(v.feed(0.4f, forward * 0.866f + u * 0.5f, u * 0.866f - forward * 0.5f, if (i == 0) 0f else 0.02f)))
        }
        return most
    }

    @Test
    fun `feels bumps but not brakes or the engine`() {
        assertEquals(0f, felt { 0f to 0f }, 0.01f)
        assertTrue(felt { t -> 0f to if (t in 5f..5.15f) 4f else 0f } > 3f)
        assertTrue(felt { t -> (if (t in 5f..7f) -3f else 0f) to 0f } < 0.7f)
        assertTrue(felt { t -> 0f to 0.8f * kotlin.math.sin(t * 6.28f * 20f) } < Suspension.DEAD)
        // a sensor that is not there
        val none = Vertical()
        repeat(5) { assertEquals(0f, none.feed(0f, 0f, 0f, 0.02f), 0f) }
        assertEquals(false, none.alive)
    }

    @Test
    fun `body rides over a bump, rear after front, and comes to rest`() {
        for (frame in floatArrayOf(1 / 60f, 1 / 30f)) {
            val s = Suspension()
            val front = ArrayList<Float>()
            val rear = ArrayList<Float>()
            var t = 0f
            while (t < 6f) {
                s.advance(frame, if (t < 0.12f) 4f else 0f, 10f)
                front += s.front
                rear += s.rear
                t += frame
            }
            assertTrue("" + front.max(), front.max() in 0.02f..0.05f)
            assertEquals(front.max(), rear.max(), 0.002f)
            assertEquals(0.245f, (rear.indexOf(rear.max()) - front.indexOf(front.max())) * frame, 0.04f)
            assertEquals(false, s.moving)
        }
        val still = Suspension()
        repeat(100) { still.advance(0.02f, 0.3f, 0f) }
        assertEquals(false, still.moving)
        // the demo keeps within what the picture can show, and does move
        val road = BumpyRoad(kotlin.random.Random(1))
        val demo = Suspension()
        var most = 0f
        repeat(3600) {
            demo.advance(1 / 60f, road.jolt(1 / 60f, 16.7f), 16.7f)
            most = maxOf(most, kotlin.math.abs(demo.front))
        }
        assertTrue("$most", most in 0.02f..0.09f)
    }

    @Test
    fun `invented road is gentle, livelier with speed and still when parked`() {
        fun ride(speed: Float): Pair<Float, Int> {
            val road = SmoothRoad(kotlin.random.Random(3))
            val s = Suspension()
            var most = 0f
            var bumps = 0
            var before = 0f
            repeat(60 * 120) {
                val j = road.jolt(1 / 60f, speed)
                if (j != 0f && before == 0f) bumps++
                before = j
                s.advance(1 / 60f, j, speed)
                most = maxOf(most, kotlin.math.abs(s.front))
            }
            return most to bumps
        }
        assertEquals(0f to 0, ride(0f))
        val (slow, few) = ride(5f)
        val (fast, many) = ride(20f)
        assertTrue("$slow $fast", slow > 0.002f && fast > slow && fast < 0.03f)
        assertTrue("$few $many", few in 10..30 && many > 2 * few)
    }

    private fun bytes(vararg v: Int) = v.map(Int::toByte).toByteArray()

    private fun tyreFrame(wheel: Int, pressure: Int, temperature: Int, flags: Int = 0): ByteArray {
        val f = intArrayOf(0x55, 0xAA, 8, wheel, pressure, temperature, flags)
        return bytes(*f, f.reduce { a, b -> a xor b })
    }

    @Test
    fun `tyre receiver frames are understood, whole, in pieces and between rubbish`() {
        val seen = ArrayList<Pair<Wheel, Tyre>>()
        val frames = TyreFrames { w, t -> seen += w to t }
        // 29.9 psi and 29 degrees, as in the photo of the app that comes with it
        assertTrue(frames.feed(tyreFrame(0x00, 60, 79)))
        assertEquals(Wheel.FRONT_LEFT, seen[0].first)
        assertEquals(29.94f, seen[0].second.kPa / KPA_PER_PSI, 0.01f)
        assertEquals(29, seen[0].second.celsius)
        seen.clear()

        // byte by byte, with a header cut short before it and a wrong checksum after it
        val bad = tyreFrame(0x01, 10, 80).also { it[7] = (it[7] + 1).toByte() }
        val stream = bytes(0x00, 0x55, 0xAA, 0x08, 0x10) + tyreFrame(0x01, 50, 80, 0x08) + bad + tyreFrame(0x10, 61, 81, 0x10) +
            tyreFrame(0x11, 0, 50, 0x20) + tyreFrame(0x05, 0, 50) + bytes(0x55, 0xAA, 9, 1, 1, 2, 3, 4, 0xF2)
        for (b in stream) frames.feed(byteArrayOf(b))
        assertEquals(listOf(Wheel.FRONT_RIGHT, Wheel.REAR_LEFT, Wheel.REAR_RIGHT), seen.map { it.first })
        assertEquals(listOf(true, false, false), seen.map { it.second.leaking })
        assertEquals(listOf(false, true, false), seen.map { it.second.weakBattery })
        assertEquals(listOf(false, false, true), seen.map { it.second.noSignal })

        // rubbish without end does not fill up or break anything
        val noise = kotlin.random.Random(5)
        repeat(50) { frames.feed(noise.nextBytes(64)) }
        seen.clear()
        repeat(3) { frames.feed(tyreFrame(0x11, 70, 80)) }
        assertTrue(seen.any { it.first == Wheel.REAR_RIGHT && it.second.psi == 35 })
    }

    @Test
    fun `what is sent to the receiver matches the known commands`() {
        assertEquals(bytes(0x55, 0xAA, 6, 0x19, 0, 0xE0).toList(), TyreFrames.HELLO.toList())
        assertEquals(bytes(0x55, 0xAA, 6, 0, 0, 0xF9).toList(), TyreFrames.RECEIVED.toList())
        assertEquals(0xD982 to 0x06, TyreReceiver.ch340Speed(19200))
        for (baud in listOf(2400, 9600, 19200, 115200)) {
            // what the chip makes of the two values
            val (high, low) = TyreReceiver.ch340Speed(baud)
            val factor = (0x10000 - (high and 0xFF00 or low)) * (1L shl 3 * (3 - (high and 0x03)))
            assertEquals(baud.toFloat(), 1532620800f / factor, baud * 0.003f)
        }
    }

    @Test
    fun `alerts follow the limit without flickering, and never come from a lost signal`() {
        fun psi(v: Float) = Tyre(v * KPA_PER_PSI, 30)
        assertEquals(Alert.NONE, alertFor(null, 28))
        assertEquals(Alert.NONE, alertFor(psi(28f), 28))
        assertEquals(Alert.LOW, alertFor(psi(27.5f), 28))
        assertEquals(Alert.LOW, alertFor(psi(28.5f), 28, Alert.LOW))
        assertEquals(Alert.NONE, alertFor(psi(29.5f), 28, Alert.LOW))
        assertEquals(Alert.SEVERE, alertFor(psi(20f), 28))
        assertEquals(Alert.LOW, alertFor(psi(23f), 28, Alert.SEVERE))
        assertEquals(Alert.SEVERE, alertFor(psi(33f).copy(leaking = true), 28))
        assertEquals(Alert.NONE, alertFor(Tyre(0f, 0, noSignal = true, leaking = true), 28, Alert.SEVERE))
        assertEquals(0f, blink(0.0, Alert.LOW), 1e-4f)
        assertEquals(1f, blink(0.5, Alert.LOW), 1e-4f)
    }

    @Test
    fun `each tap on a simulated tyre goes one further, at any limit`() {
        for (limit in listOf(26, 28, 30, 32)) {
            var saved: String? = "0000"
            for (want in listOf(Alert.LOW, Alert.SEVERE, Alert.NONE)) {
                saved = DemoTyres(saved).next(Wheel.REAR_RIGHT)
                val now = Wheel.entries.map { alertFor(DemoTyres(saved).tyre(it, limit), limit) }
                assertEquals(listOf(Alert.NONE, Alert.NONE, Alert.NONE, want), now)
            }
        }
        for (odd in listOf(null, "", "9x")) assertEquals(listOf(1, 0, 0, 1), DemoTyres(odd).levels.toList())
    }

    @Test
    fun `tyre marks sit on the tyres of the photo`() {
        // the wheels in view, measured in the photo (see body.vert)
        val front = TyreShape.of(Wheel.FRONT_LEFT)
        val rear = TyreShape.of(Wheel.REAR_LEFT)
        assertEquals(1242f, front.x, 5f)
        assertEquals(550.5f, front.y, 5f)
        assertEquals(1556f, rear.x, 5f)
        assertEquals(475.5f, rear.y, 5f)
        for (w in Wheel.entries) {
            val t = TyreShape.of(w)
            // the edge of the tyre is inside the area that is drawn
            val (x, y, width, height) = t.area.toList()
            assertTrue("$w", t.x > x && t.x < x + width && t.y > y && t.y < y + height)
            assertEquals("$w", 1f, t.inverse[3] * (TyreShape.project(if (w.code < 0x10) 0f else 2.455f, if (w.ordinal % 2 == 0) -0.045f else 1.375f, 0f)[1] - t.y), 0.05f)
        }
        // the hidden ones are on the far side of the car: further left, higher up and smaller
        val hidden = TyreShape.of(Wheel.FRONT_RIGHT)
        assertTrue(hidden.x < front.x && hidden.y < front.y && hidden.area[3] < front.area[3])
    }

    @Test
    fun `tyre alarm sounds when it gets worse, repeats a leak, and does not nag`() {
        val alarm = TyreAlarm()
        val all = List(4) { true }
        fun at(s: Int, vararg a: Alert, known: List<Boolean> = all) =
            alarm.next(List(4) { a.getOrElse(it) { Alert.NONE } }, known, s * 1000L)
        assertEquals(Alert.NONE, at(1))
        assertEquals(Alert.LOW, at(2, Alert.LOW))
        assertEquals(null, alarm.due())
        assertEquals(Alert.NONE, at(100, Alert.LOW))
        // another tyre, and the first one getting worse
        assertEquals(Alert.LOW, at(110, Alert.LOW, Alert.LOW))
        assertEquals(Alert.SEVERE, at(120, Alert.SEVERE, Alert.LOW))
        // twice more, a minute apart, and then no more
        assertEquals(180_000L, alarm.due())
        assertEquals(Alert.NONE, at(179, Alert.SEVERE, Alert.LOW))
        assertEquals(Alert.SEVERE, at(180, Alert.SEVERE, Alert.LOW))
        assertEquals(Alert.SEVERE, at(240, Alert.SEVERE, Alert.LOW))
        assertEquals(null, alarm.due())
        assertEquals(Alert.NONE, at(400, Alert.SEVERE, Alert.LOW))
        // a lost signal is no recovery
        assertEquals(Alert.NONE, at(900, known = List(4) { false }))
        assertEquals(Alert.NONE, at(901, Alert.SEVERE, Alert.LOW))
        // air put in long ago: new again, even if nothing was reported since
        assertEquals(Alert.NONE, at(1000))
        assertEquals(Alert.LOW, at(5000, Alert.LOW))
        // a bad contact
        assertEquals(Alert.NONE, at(5010))
        assertEquals(Alert.NONE, at(5011, Alert.LOW))
        assertEquals(Alert.NONE, at(5020))
        assertEquals(Alert.LOW, at(5400, Alert.LOW))
    }

    @Test
    fun `warning sounds are short, loud enough and free of clicks`() {
        for (alert in listOf(Alert.LOW, Alert.SEVERE)) {
            val pcm = TyreSound.samples(alert).map { it.toInt() }
            assertTrue(pcm.size in 30_000..80_000)
            assertTrue(pcm.max() in 12_000..26_000)
            assertEquals(0, pcm.first())
            assertEquals(0, pcm.last())
            // no step larger than the tone itself makes
            assertTrue(pcm.zipWithNext { a, b -> kotlin.math.abs(a - b) }.max() < 6_500)
        }
    }

    @Test fun `auto return gives up for a while when the stock launcher insists`() {
        val g = ReturnGuard()
        assertEquals(listOf(true, true, true, false, false), listOf(0L, 5_000L, 10_000L, 15_000L, 60_000L).map(g::allow))
        assertTrue(g.paused(300_000))
        assertTrue(!g.paused(316_000))
        assertTrue(g.allow(316_000))
        // now and then is fine, however often
        val h = ReturnGuard()
        assertTrue((0..20L).all { h.allow(it * 20_000) })
    }

    @Test fun `auto return makes sure of what is in front`() {
        fun looks(told: Boolean, vararg f: Front) = Sight().let { s -> f.map { s.look(it, told) } }
        assertEquals(listOf(false, true), looks(true, Front.STOCK, Front.STOCK))
        // the camera came up right behind it
        assertEquals(listOf(false, false, false, false), looks(true, Front.STOCK, Front.OTHER, Front.STOCK, Front.OTHER))
        assertEquals(listOf(false, false, false, true), looks(true, Front.OTHER, Front.UNKNOWN, Front.STOCK, Front.STOCK))
        // Android cannot tell: enough only if the other launcher spoke up
        val nothing = Array(8) { Front.UNKNOWN }
        assertTrue(looks(true, *nothing).last())
        assertTrue(looks(false, *nothing).none { it })
        val covered = Sight().apply { repeat(6) { look(Front.OTHER, true) } }
        assertTrue(!covered.waiting)
    }

    @Test fun `the map knows what the country looks like`() {
        val map = PlaceMap(File("src/main/assets/places.bin").readBytes())
        fun check(want: Scenery?, vararg places: Pair<Double, Double>) = places.forEach { (lat, lon) -> assertEquals("$lat, $lon", want, map.at(lat, lon)) }
        // Jakarta, Bekasi, Bandung, Surabaya, Medan, Makassar
        check(Scenery.CITY, -6.21 to 106.82, -6.24 to 107.0, -6.915 to 107.61, -7.26 to 112.74, 3.59 to 98.67, -5.14 to 119.43)
        // Tangkuban Perahu and the hills around the new capital
        check(Scenery.FOREST, -6.76 to 107.61, -0.97 to 116.70)
        // Dieng, Bromo
        check(Scenery.MOUNTAINS, -7.21 to 109.91, -7.94 to 112.95)
        // Rengasdengklok, the toll road past Subang, Indramayu, Maros
        check(Scenery.PADDY, -6.17 to 107.30, -6.47 to 107.65, -6.42 to 108.20, -5.02 to 119.57)
        // Toba, Maninjau, Jatiluhur
        check(Scenery.LAKE, 2.66 to 98.93, -0.29 to 100.22, -6.54 to 107.38)
        // Anyer, Pangandaran, Parangtritis
        check(Scenery.SEA, -6.05 to 105.92, -7.69 to 108.655, -8.02 to 110.33)
        // the Java Sea, Japan, Sydney, and the ends of the earth
        check(null, -4.9 to 110.0, 35.0 to 139.0, -33.9 to 151.2, 90.0 to -180.0, -90.0 to 180.0)
    }

    @Test fun `every city has its pictures and its place`() {
        val assets = File("src/main/assets")
        val json = JSONObject(File(assets, "cities.json").readText())
        val sprites = json.getJSONArray("sprites")
        val cities = Cities(json)
        for (c in cities.all) {
            if (c.hills > 0) assertTrue(c.key, File(assets, "tex/hills_${c.key}.webp").exists())
            val plan = JSONObject(File(assets, "cities/${c.key}.json").readText())
            for (row in listOf("pale", "far", "near")) {
                val items = plan.getJSONArray(row)
                for (i in 0 until items.length()) {
                    val item = items.getJSONArray(i)
                    assertTrue(c.key, item.getInt(0) in 0 until sprites.length() && item.getInt(3) != 0)
                }
            }
        }

        fun check(want: String, lat: Double, lon: Double, now: String? = null) = assertEquals("$lat, $lon", want, cities.at(lat, lon, now).key)
        check("jakarta", -6.175, 106.827)       // Monas
        check("bodetabek", -6.24, 107.0)        // Bekasi
        check("bogor", -6.60, 106.80)
        check("bandung", -6.902, 107.619)       // Gedung Sate
        check("surabaya", -7.246, 112.738)
        check(Cities.ELSEWHERE, -7.43, 109.24)  // Purwokerto
        check(Cities.ELSEWHERE, 1.35, 103.82)
        // 15 km from the middle of Jakarta: whichever was there first
        check("bodetabek", -6.335, 106.82)
        check("jakarta", -6.335, 106.82, "jakarta")
        assertEquals("jakarta", cities["jakarta"].key)
        assertEquals(Cities.ELSEWHERE, cities["atlantis"].key)
        // the map sees forest, slopes or water here
        assertTrue(cities.downtown(-0.305, 100.37) && cities.downtown(-3.695, 128.18) && cities.downtown(-2.55, 140.70))
        assertTrue(!cities.downtown(-6.76, 107.61))
    }

    @Test fun `tea grows in Puncak and city centres are cities`() {
        val assets = File("src/main/assets")
        val map = SceneryMap(
            PlaceMap(File(assets, "places.bin").readBytes()),
            Cities(JSONObject(File(assets, "cities.json").readText())), JSONObject(File(assets, "scenery.json").readText()),
        )
        fun check(want: Scenery?, vararg places: Pair<Double, Double>) = places.forEach { (lat, lon) -> assertEquals("$lat, $lon", want, map.at(lat, lon)) }
        // Megamendung, Cisarua, Gunung Mas, Puncak Pass, Ciloto, Rancabali, Malabar, Ciater
        check(Scenery.TEA, -6.665 to 106.90, -6.685 to 106.94, -6.705 to 106.985, -6.711 to 107.003, -6.715 to 107.02, -7.15 to 107.37, -7.20 to 107.58, -6.74 to 107.65)
        // Bogor, Ambon, Bukittinggi
        check(Scenery.CITY, -6.597 to 106.799, -3.695 to 128.18, -0.305 to 100.37)
        // Tangkuban Perahu, Cipanas, the Java Sea
        check(Scenery.FOREST, -6.76 to 107.61)
        check(Scenery.MOUNTAINS, -6.735 to 107.04)
        check(null, -4.9 to 110.0)
    }

    @Test fun `the scenery follows the car but does not flicker`() {
        val km = 1 / 111.195
        // one degree of latitude is 111 km, the country changes with the distance from the equator
        fun drive(from: Double, to: Double, guide: SceneryGuide, start: Long): Pair<Double, Long>? {
            var t = start
            var d = from
            while (d < to) {
                if (guide.moved(t, d * km, 0.0)) return d to t
                d += 0.02
                t += 1_000
            }
            return null
        }
        val g = SceneryGuide({ lat, _ -> if (lat / km < 10) Scenery.CITY else Scenery.PADDY }, null)
        assertTrue(g.moved(0, 0.0, 0.0))
        assertEquals(Scenery.CITY, g.scenery)
        val change = drive(0.0, 20.0, g, 1_000)!!.first
        assertTrue("$change", change in 12.0..13.0)
        assertEquals(Scenery.PADDY, g.scenery)

        // along a border that is crossed every 1.5 km nothing happens
        val zigzag = SceneryGuide({ lat, _ -> if ((lat / km / 1.5).toInt() % 2 == 0) Scenery.FOREST else Scenery.PADDY }, null)
        zigzag.moved(0, 0.0, 0.0)
        assertEquals(null, drive(0.0, 60.0, zigzag, 1_000))

        // parked at a new place after a tunnel, or back from another app: at once
        val back = SceneryGuide({ lat, _ -> if (lat / km < 10) Scenery.CITY else Scenery.PADDY }, Scenery.CITY)
        assertTrue(!back.moved(0, 0.0, 0.0))
        assertTrue(back.moved(600_000, 30 * km, 0.0))

        // at sea or abroad the last one stays
        val ferry = SceneryGuide({ _, _ -> null }, Scenery.SEA)
        assertTrue(!ferry.moved(0, 0.0, 0.0))
        assertEquals(Scenery.SEA, ferry.scenery)
        assertTrue(!ferry.found)
    }

    @Test fun `navigation is checked every five seconds unless chosen otherwise`() {
        assertEquals(listOf(5_000L, 2_000L, 10_000L, 5_000L, 2_000L), listOf(null, "2", "10", "x", "0").map(::navCheckMs))
    }

    @Test
    fun `lights by the clock run past midnight`() {
        val usual = LightHours()
        assertEquals(listOf(false, true, true, true, false), listOf(1049, 1050, 0, 359, 360).map(usual::lit))
        assertEquals(listOf(false, true, false), listOf(59, 60, 120).map(LightHours(60, 120)::lit))
        assertEquals(false, LightHours(60, 60).lit(60))
    }

    @Test
    fun `finds what follows the lights of the car`() {
        val off = mapOf("system:screen_brightness" to "200", "prop:sys.ill.state" to "0", "night:mode" to "16", "global:count" to "5", "system:volume" to "7")
        val on = off + mapOf("system:screen_brightness" to "60", "prop:sys.ill.state" to "1", "night:mode" to "32", "global:count" to "6", "system:late" to "1")
        val back = off + mapOf("global:count" to "7", "system:late" to "0")
        // what counts on by itself is not a sign, and the brightness is the last resort
        assertEquals(listOf("prop:sys.ill.state", "night:mode", "system:late", "system:screen_brightness"), LightSign.find(off, on, back).map { it.key })
        assertEquals(emptyList<LightSign>(), LightSign.find(off, off, off))
        val s = LightSign("system:screen_brightness", "200", "60")
        assertEquals(listOf(true, false, true, false, null, null), listOf("60", "200", "80", "255", "130", null).map(s::lit))
        assertEquals(null, LightSign("prop:x", "day", "night").lit("dusk"))
        assertEquals(s, LightSign.load(s.save()))
        assertEquals(null, LightSign.load("?"))
    }

    @Test
    fun `a building hides what is behind it and adds its lights`() {
        fun picture(vararg p: Long) = Pixels(2, 2).apply { p.forEachIndexed { i, v -> at[i] = v.toInt() } }
        fun Pixels.hex() = at.map { String.format("%08X", it) }
        // left half solid, right half see-through; one window on, one very bright
        val day = picture(0xFF102030, 0, 0xFF102030, 0)
        val lights = picture(0xFF000040, 0xFF000000, 0xFF000000, 0xFF0000F0)
        val a = picture(0xFF808080, 0xFF808080, 0xFF808080, 0xFF808080)
        val b = picture(0xFF505050, 0xFF505050, 0xFF505050, 0xFF505050)
        stamp(day, lights, 0, 0, 2, 2, a, b, 0f, 0f, 1f, false, 255)
        assertEquals(listOf("FF102030", "FF808080", "FF102030", "FF808080"), a.hex())
        assertEquals(listOf("40", "505050", "0", "5050FF"), b.at.map { String.format("%X", it and 0xFFFFFF) })
        // mirrored, and partly outside the row
        val c = Pixels(2, 2)
        stamp(day, lights, 0, 0, 2, 2, c, Pixels(2, 2), -1f, 1f, 1f, true, 255)
        assertEquals(listOf("00000000", "00000000", "FF102030", "00000000"), c.hex())
    }

    @Test
    fun `the streets of a city have all their pictures`() {
        val props = Props(JSONObject(File("src/main/assets/street.json").readText()))
        assertTrue(props.trees.filterNotNull().size > props.trees.size / 2)
        assertEquals(0, SceneRenderer.SLOTS % props.trees.size)   // or they jump when the street begins anew
        for (p in props.trees.filterNotNull() + props.stopBack + props.stopFront + props.stopRoof + props.station + props.stationEnd + props.bus + props.red + props.green) {
            assertTrue(p.u >= 0 && p.v >= 0 && p.u + p.uw <= 1.001f && p.v + p.vh <= 1.001f && p.w > 0)
        }
        assertEquals(SceneRenderer.TRAINS * SceneRenderer.TRAIN_GAP, SceneRenderer.TRAIN_PACE * SceneRenderer.SLOTS * 12, 1e-6)
        val towns = Cities(JSONObject(File("src/main/assets/cities.json").readText()))
        assertEquals(3, towns["jakarta"].rail.map(props::train).size)
        for (c in towns.all) c.rail.forEach(props::train)
        for (e in listOf("metro", "town").flatMap(props.ends::getValue)) assertTrue(e.x in 0f..256f && e.height <= 24f)
        for (n in listOf("hedge", "metro", "metro_lights", "town", "town_lights", "things", "things_lights")) {
            assertTrue(n, File("src/main/assets/tex/street_$n.webp").exists())
        }
        for (t in props.tall.values) assertTrue(t.towers.all { it.width > 0 && it.height > t.low && it.height <= 24f })
    }

    @Test
    fun everyCarHasItsPicturesAndColours() {
        val cars = Cars(JSONArray(File("src/main/assets/cars.json").readText()))
        assertEquals("ayla_2017", cars[null].key)
        assertEquals("ayla_2017", cars["sold"].key)
        assertEquals("orange", cars[null].colour(null).key)
        assertEquals("orange", cars[null].colour("yellow").key)   // the Agya came in yellow, the Ayla did not
        for (car in cars.all) {
            for (f in listOf(car.picture, car.mask, car.gloss, car.rim, car.tyres)) assertTrue(f, File("src/main/assets/tex/$f").exists())
            assertEquals(car.key, car.colours.size, car.colours.map { it.key }.toSet().size)
        }
        assertEquals(cars.all.size, cars.all.map { it.key }.toSet().size)
    }

    @Test
    fun everyCarStandsOnItsOwnWheels() {
        val cars = Cars(JSONArray(File("src/main/assets/cars.json").readText()))
        for (car in cars.all) {
            val s = car.stance
            assertEquals(car.key, listOf(2, 5, 5), listOf(s.rims.size, s.rims[0].size, s.rims[1].size))
            assertEquals(car.key, listOf(3, 3, 16), listOf(s.shadow.size, s.outline.size, s.tyres.size))
            // the marks of the tyres lie around the rims of the picture
            for ((w, rim) in listOf(Wheel.FRONT_LEFT, Wheel.REAR_LEFT).zip(s.rims)) {
                val t = TyreShape.of(w, s)
                assertEquals("${car.key} $w x", 722 + rim[0] / 2, t.x, 8f)
                assertEquals("${car.key} $w y", 128 + rim[1] / 2, t.y, 8f)
            }
        }
        assertEquals(1.859f, cars["air_ev"].stance.wheelbase, 0f)
        assertEquals(2.455f, cars["agya_2020"].stance.wheelbase, 0f)
    }

    @Test
    fun readsTheNotificationOfMaps() {
        assertEquals(MapsTurn("350 m", "Jl. Jend. Sudirman", "11:55 · 4.6 km · 13 min"), mapsTurn("350\u00a0m", "Jl. Jend. Sudirman", "13 min · 4.6\u00a0km · 11:55 ETA"))
        assertEquals(MapsTurn("1,2 km", "Tol Dalam Kota", "11.55 · 4,65 km · 1 jam 3 mnt"), mapsTurn("1,2 km", "Tol Dalam Kota", "1 jam 3 mnt · 4,65 km · 11.55"))
        assertEquals(MapsTurn("100 yd", "High St", "1:05 PM · 4.6 mi · 13 min"), mapsTurn("100 yd", "High St", "13 min · 4.6 mi · 1:05 PM ETA"))
        // the older one-line form
        assertEquals(MapsTurn("350 m", "Jl. Thamrin - arah Monas", "11:55 · Monas"), mapsTurn("350 m - Jl. Thamrin - arah Monas", "Monas - 11:55 ETA", null))
        // no distance to the turn yet
        assertEquals(MapsTurn("", "Ke arah utara · Jl. Braga", "11:55 · 4.6 km · 13 min"), mapsTurn("Ke arah utara", "Jl. Braga", "13 min · 4.6 km · 11:55 ETA"))
        for ((title, text) in listOf(null to null, "Rerouting..." to null, "Mengunduh peta offline" to "12% · 40 MB", "Lokasi dibagikan" to "Sampai 11:55", "5 menit" to "")) {
            assertNull(mapsTurn(title, text, null))
        }
    }

    @Test
    fun carPlayGoesBeforeMapsWhileItSpeaks() {
        val carPlay = NavInfo(null, "1 km", "A", "")
        val maps = NavInfo(null, "2 km", "B", "")
        assertEquals(carPlay, chooseRoute(carPlay, maps))
        assertEquals(maps, chooseRoute(null, maps))
        assertEquals(maps, chooseRoute(carPlay.copy(heldSince = 5), maps))
        assertEquals(carPlay.copy(heldSince = 5), chooseRoute(carPlay.copy(heldSince = 5), null))
        assertNull(chooseRoute(null, null))
    }

    @Test
    fun theFastPaintIsTheSamePaint() {
        for (car in Cars(JSONArray(File("src/main/assets/cars.json").readText())).all) for (c in car.colours.filter { !it.original }) {
            var worst = 0
            for (r in 0..255 step 15) for (g in 0..255 step 15) for (b in 0..255 step 15) {
                worst = maxOf(worst, c.error(0xFF shl 24 or (r shl 16) or (g shl 8) or b))
            }
            assertTrue("${car.key} ${c.key}: $worst", worst <= 3)
        }
    }

    @Test
    fun paintKeepsLightAndShadow() {
        val car = Cars(JSONArray(File("src/main/assets/cars.json").readText()))["ayla_2017"]
        fun luma(c: Int) = (c shr 16 and 255) * 0.3 + (c shr 8 and 255) * 0.59 + (c and 255) * 0.11
        val door = 0xFF942600.toInt()
        val shadow = 0xFF451200.toInt()
        val sky = 0xFFFAD0C0.toInt()
        assertEquals(door, car.colour("orange").paint(door))
        for (c in car.colours.filter { !it.original }) {
            assertTrue(c.key, luma(c.paint(shadow)) < luma(c.paint(door)))
            assertTrue(c.key, luma(c.paint(door)) < luma(c.paint(sky)))
            assertEquals(c.key, 0x80, c.paint(door and 0xFFFFFF or (0x80 shl 24)) ushr 24)
        }
        val white = car.colour("white").paint(door)
        assertTrue(luma(white) > 180)
        assertTrue(kotlin.math.abs((white shr 16 and 255) - (white and 255)) < 12)
        assertTrue(luma(car.colour("black").paint(door)) < 25)
    }

    @Test
    fun `the reason for no navigation card`() {
        assertEquals(NavMissing.NO_CARLINK, navMissing(installed = false, widgets = false, sdCard = false))
        assertEquals(NavMissing.NO_CARLINK, navMissing(installed = false, widgets = true, sdCard = false))
        assertEquals(NavMissing.NO_WIDGETS, navMissing(installed = true, widgets = false, sdCard = true))
        assertEquals(NavMissing.ON_SD_CARD, navMissing(installed = true, widgets = true, sdCard = true))
        assertEquals(NavMissing.NOT_OFFERED, navMissing(installed = true, widgets = true, sdCard = false))
    }
}
