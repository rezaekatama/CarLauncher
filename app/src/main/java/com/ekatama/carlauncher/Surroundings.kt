package com.ekatama.carlauncher

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot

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
        val KINDS = arrayOf(null, Scenery.CITY, Scenery.MOUNTAINS, Scenery.FOREST, Scenery.LAKE, Scenery.SEA, Scenery.PADDY, null)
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
        val dy = (lat - this.lat) * 111.195
        val dx = (lon - this.lon) * 111.195 * cos(Math.toRadians(lat))
        val km = hypot(dx, dy)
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
