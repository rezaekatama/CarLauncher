package com.ekatama.carlauncher

import org.json.JSONObject
import org.junit.Assert.assertEquals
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
    fun `weather codes map to skies`() {
        val expected = mapOf(0 to Sky.CLEAR, 1 to Sky.CLEAR, 2 to Sky.CLOUDY, 3 to Sky.OVERCAST, 45 to Sky.FOG, 61 to Sky.RAIN, 82 to Sky.RAIN, 95 to Sky.STORM, 99 to Sky.STORM)
        for ((code, sky) in expected) assertEquals("code $code", sky, Sky.fromWmo(code))
        // it rains on screen exactly when the code says so
        for (code in listOf(0, 1, 2, 3, 45, 48)) assertEquals(0f, Sky.rainAmount(code))
        for (code in listOf(51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 71, 73, 75, 77, 80, 81, 82, 85, 86, 95, 96, 99)) {
            assertTrue("code $code", Sky.rainAmount(code) > 0f)
        }
    }

    @Test
    fun `parses an Open-Meteo reply`() {
        val w = Weather.parse("""{"latitude":-6.25,"current":{"time":"2026-12-23T17:30","interval":900,"temperature_2m":28.6,"weather_code":63}}""")
        assertEquals(Sky.RAIN, w.sky)
        assertEquals(28.6f, w.temperature, 0.01f)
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
    fun `every scenery has its pictures`() {
        val json = JSONObject(File("src/main/assets/scenery.json").readText())
        assertEquals(Scenery.entries.map { it.key }.toSet(), json.keySet())
        for (s in Scenery.entries) {
            val land = json.getJSONObject(s.key)
            assertTrue(File("src/main/assets/tex/${land.getString("mirror")}").exists())
            assertEquals(4, land.getJSONArray("around").length())
            assertTrue(land.getString("ground") in listOf("street", "grass", "water"))
            for (strip in listOfNotNull(land.getJSONArray("far"), land.optJSONArray("near"))) {
                assertEquals(5, strip.length())
                assertTrue(strip.getString(0), File("src/main/assets/tex/${strip.getString(0)}").exists())
            }
        }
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
}
