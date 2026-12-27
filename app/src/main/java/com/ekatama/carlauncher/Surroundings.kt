package com.ekatama.carlauncher

import org.json.JSONObject
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot

private fun kmBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double) =
    hypot((lat1 - lat2) * 111.195, (lon1 - lon2) * 111.195 * cos(Math.toRadians(lat1)))

/** A city with a skyline of its own. [km] around its centre it is shown; [hills] is how high its mountains stand, 0 = none.
 * [busway]: its bus stops are the big ones in the middle of the road. [rail]: the trains that pass on a viaduct, by their names in [Props]. */
class City(val key: String, val name: String, val lat: Double, val lon: Double, val km: Double, val glow: Float, val hills: Float, val busway: Boolean, val rail: List<String>)

/** Trees, bus stops, traffic lights and a railway for the streets of a city: assets/street.json, made by tools/cities. */
class Props(json: JSONObject) {
    /** Where it is in the picture, 0..1, and its size in metres. */
    class Prop(val u: Float, val v: Float, val uw: Float, val vh: Float, val w: Float, val h: Float)

    private val all = json.keys().asSequence().filter { it !in listOf("trees", "ends", "tall") }.associateWith { k ->
        json.getJSONArray(k).let { a -> FloatArray(6) { a.getDouble(it).toFloat() } }.let { Prop(it[0], it[1], it[2], it[3], it[4], it[5]) }
    }

    /** One after the other along the road; null leaves the place empty. */
    val trees: List<Prop?> = json.getJSONArray("trees").let { a -> List(a.length()) { i -> a.getString(i).takeIf(String::isNotEmpty)?.let(all::getValue) } }
    val stopBack = all.getValue("halte1")
    val stopFront = all.getValue("halte2")
    val stopRoof = all.getValue("roof")
    val station = all.getValue("station")
    val stationEnd = all.getValue("stationend")
    val bus = all.getValue("bus")
    val red = all.getValue("stop")
    val green = all.getValue("go")
    val pillar = all.getValue("pillar")
    val deck = all.getValue("deck")
    val railStation = all.getValue("railstation")

    /** The first carriage of a train and those behind it. */
    fun train(name: String) = all.getValue(name + "1") to all.getValue(name + "2")

    /** The end wall of a building: where it begins in the picture of the street, how deep and how high it is, in metres. */
    class End(val x: Float, val depth: Float, val height: Float)

    /** The part of a picture that is drawn: all of it up to [low], and up to the height of [towers] only where they are. */
    class Skyward(val low: Float, val towers: List<Tower>)
    class Tower(val x: Float, val width: Float, val height: Float)

    val tall: Map<String, Skyward> = json.getJSONObject("tall").let { o ->
        o.keys().asSequence().associateWith { k ->
            val a = o.getJSONArray(k)
            Skyward(a.getDouble(0).toFloat(), List(a.length() - 1) { i ->
                a.getJSONArray(i + 1).let { Tower(it.getDouble(0).toFloat(), (it.getDouble(1) - it.getDouble(0)).toFloat(), it.getDouble(2).toFloat()) }
            })
        }
    }

    /** By the name of the picture, from the nearest to the furthest. */
    val ends: Map<String, List<End>> = json.getJSONObject("ends").let { o ->
        o.keys().asSequence().associateWith { k ->
            o.getJSONArray(k).let { a -> List(a.length()) { i -> a.getJSONArray(i).let { End(it.getDouble(0).toFloat(), it.getDouble(1).toFloat(), it.getDouble(2).toFloat()) } } }
        }
    }
}

/** assets/cities.json, made by tools/cities. */
class Cities(json: JSONObject) {
    val all: List<City> = json.getJSONObject("cities").let { o ->
        o.keys().asSequence().map { k ->
            val c = o.getJSONObject(k)
            val at = c.optJSONArray("at")
            City(
                k, c.getString("name"), at?.getDouble(0) ?: 0.0, at?.getDouble(1) ?: 0.0, at?.getDouble(2) ?: 0.0,
                c.getDouble("glow").toFloat(), c.optDouble("hills", 0.0).toFloat(), c.optBoolean("busway"),
                c.optJSONArray("rail")?.let { a -> List(a.length(), a::getString) }.orEmpty(),
            )
        }.toList()
    }

    operator fun get(key: String?): City = all.firstOrNull { it.key == key } ?: all.first { it.key == ELSEWHERE }

    /** The city at a place. [now] is the one shown: it stays until the car is well outside. */
    fun at(lat: Double, lon: Double, now: String?): City = all
        .filter { it.km > 0 && kmBetween(lat, lon, it.lat, it.lon) < it.km * if (it.key == now) 1.15 else 1.0 }
        .minByOrNull { it.km } ?: this[ELSEWHERE]

    /** Near the middle of a city, where the map may well see trees, a slope or the shore. */
    fun downtown(lat: Double, lon: Double) = all.any { it.km > 0 && kmBetween(lat, lon, it.lat, it.lon) < it.km * 0.45 }

    companion object {
        const val ELSEWHERE = "kota"
        const val FIRST = "jakarta"   // before the first GPS fix ever
    }
}

/**
 * What the country looks like, for every square of about 1.5 km in Indonesia: assets/places.bin, made from ESA
 * WorldCover 2021 and Terrain Tiles. The file holds five numbers (rows, columns, northern and western edge in degrees,
 * squares per degree), the length of every row, and the rows from north to south. A row is a series of runs, one byte
 * each: the kind in the lower three bits, the length less one above them.
 */
class PlaceMap(private val data: ByteArray) {
    private val rows = short(0)
    private val cols = short(1)
    private val north = short(2)
    private val west = short(3)
    private val perDegree = short(4)
    private val starts = IntArray(rows + 1).also { s ->
        s[0] = 2 * (5 + rows)
        for (r in 0 until rows) s[r + 1] = s[r] + short(5 + r)
    }

    private fun short(i: Int) = (data[2 * i].toInt() shl 8) or (data[2 * i + 1].toInt() and 255)

    /** Null out at sea and outside Indonesia. */
    fun at(lat: Double, lon: Double): Scenery? {
        val row = Math.floor((north - lat) * perDegree).toInt()
        val col = Math.floor((lon - west) * perDegree).toInt()
        if (row !in 0 until rows || col !in 0 until cols) return null
        var end = 0
        for (i in starts[row] until starts[row + 1]) {
            val run = data[i].toInt() and 255
            end += (run shr 3) + 1
            if (col < end) return KINDS[run and 7]
        }
        return null
    }

    private companion object {
        // tea is not in the file, see SceneryMap
        val KINDS = arrayOf(null, Scenery.CITY, Scenery.MOUNTAINS, Scenery.FOREST, Scenery.LAKE, Scenery.SEA, Scenery.PADDY, null)
    }
}

/**
 * What to show where: [map], but the middle of a known city is always a city, and there are tea gardens where satellites
 * only see trees. [scenery] is assets/scenery.json, with those places as latitude, longitude and km around it.
 */
class SceneryMap(private val map: PlaceMap, private val cities: Cities, scenery: JSONObject) {
    private val gardens = scenery.getJSONObject(Scenery.TEA.key).getJSONArray("places").let { a ->
        List(a.length()) { i -> a.getJSONArray(i).let { doubleArrayOf(it.getDouble(0), it.getDouble(1), it.getDouble(2)) } }
    }

    fun at(lat: Double, lon: Double): Scenery? {
        if (cities.downtown(lat, lon)) return Scenery.CITY
        val seen = map.at(lat, lon)
        val open = seen == Scenery.FOREST || seen == Scenery.MOUNTAINS || seen == Scenery.PADDY
        return if (open && gardens.any { kmBetween(lat, lon, it[0], it[1]) < it[2] }) Scenery.TEA else seen
    }
}

/**
 * Picks the scenery for where the car is. A new kind of country has to last for about 2.5 km, or four minutes at a
 * standstill, so that a road along a border does not make the picture change all the time.
 */
class SceneryGuide(private val at: (Double, Double) -> Scenery?, var scenery: Scenery?) {
    private val share = FloatArray(Scenery.entries.size)   // how much of the last few kilometres was what
    private var time = 0L
    private var lat = 0.0
    private var lon = 0.0
    private var known = false

    /** Whether the place is on the map; false until the first fix. */
    var found = false
        private set

    /** @return true when [scenery] has changed */
    fun moved(timeMs: Long, lat: Double, lon: Double): Boolean {
        val gap = timeMs - time
        val km = kmBetween(lat, lon, this.lat, this.lon)
        // the first fix, back from another app, or the last place was an old one: no reason to wait
        val fresh = !known || gap > 120_000 || km > 5
        // several fixes a second would only add up the noise
        if (!fresh && gap < 2_000) return false
        known = true
        time = timeMs
        this.lat = lat
        this.lon = lon
        val here = at(lat, lon)
        found = here != null
        if (here == null) return false
        if (fresh) {
            share.fill(0f)
            share[here.ordinal] = 1f
            return switch(here)
        }
        val keep = exp(-maxOf(km, gap / 1000.0 * STANDING) / MEMORY).toFloat()
        for (i in share.indices) share[i] *= keep
        share[here.ordinal] += 1 - keep
        val old = scenery?.let { share[it.ordinal] } ?: 0f
        return share[here.ordinal] > old + 0.4f && switch(here)
    }

    private fun switch(to: Scenery): Boolean {
        if (scenery == to) return false
        scenery = to
        return true
    }

    private companion object {
        const val MEMORY = 2.0       // km
        const val STANDING = 0.010   // km that a second counts for at least
    }
}
