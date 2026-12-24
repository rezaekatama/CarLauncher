package com.ekatama.carlauncher

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * When a warning is to be heard: once when a tyre gets worse, and a severe one twice more, a minute apart. A tyre that was
 * fine in between counts as new again, but not within [REST], or a bad contact would beep all the way.
 * Times are in milliseconds on one clock.
 */
class TyreAlarm {
    private class Heard {
        var alert = Alert.NONE   // now
        var worst = Alert.NONE   // that was sounded
        var at = 0L
        var times = 0
        var recovered = false
    }

    private val wheels = Wheel.entries.map { Heard() }

    /** What to sound now. [known] is false for a tyre without a signal: that says nothing about its pressure. */
    fun next(alerts: List<Alert>, known: List<Boolean>, now: Long): Alert {
        var sound = Alert.NONE
        wheels.forEachIndexed { i, w ->
            w.alert = alerts[i]
            if (w.alert == Alert.NONE) {
                if (known[i]) w.recovered = true
                return@forEachIndexed
            }
            if (w.recovered && now - w.at >= REST) w.worst = Alert.NONE
            w.recovered = false
            val worse = w.alert > w.worst
            if (!worse && !(repeats(w) && now - w.at >= AGAIN)) return@forEachIndexed
            w.times = if (worse) 1 else w.times + 1
            w.worst = w.alert
            w.at = now
            sound = maxOf(sound, w.alert)
        }
        return sound
    }

    private fun repeats(w: Heard) = w.alert == Alert.SEVERE && w.worst == Alert.SEVERE && w.times < TIMES

    /** When to ask again even if nothing changes, or null. */
    fun due(): Long? = wheels.filter(::repeats).minOfOrNull { it.at + AGAIN }

    companion object {
        const val AGAIN = 60_000L
        const val REST = 300_000L
        const val TIMES = 3
    }
}

/** The warning sounds, made here. Two calm notes for low pressure, six urgent ones for a leak. */
object TyreSound {
    private const val RATE = 44_100
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var track: AudioTrack? = null
    private val end = Runnable {
        runCatching { track?.release() }
        track = null
    }

    /**
     * Mixed over whatever is playing. It does not ask for the audio focus, as that would pause the music or CarPlay. "Game"
     * goes by the media volume like music does, but is taken for neither music by [MediaHub] nor a direction by [AutoResume].
     */
    fun play(alert: Alert) {
        if (alert == Alert.NONE) return
        main.removeCallbacks(end)
        end.run()
        val pcm = samples(alert)
        runCatching {
            @Suppress("DEPRECATION")   // the builder does the same
            val t = AudioTrack(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                pcm.size * 2, AudioTrack.MODE_STATIC, 0,
            )
            track = t
            t.write(pcm, 0, pcm.size)
            t.play()
            main.postDelayed(end, pcm.size * 1000L / RATE + 500)
        }.onFailure {
            Log.w("Tyres", "sound", it)
            end.run()
        }
    }

    /** Pitch in Hz and length in seconds, of a note or (0 Hz) a rest. The first rest gives a sleeping amplifier time to wake up. */
    private fun notes(alert: Alert) = if (alert == Alert.SEVERE) {
        listOf(0f to 0.15f) + List(6) { listOf((if (it % 2 == 0) 1320f else 988f) to 0.13f, 0f to 0.05f) }.flatten()
    } else {
        listOf(0f to 0.15f, 784f to 0.22f, 0f to 0.08f, 1047f to 0.34f, 0f to 0.05f)
    }

    fun samples(alert: Alert): ShortArray {
        val out = ArrayList<Short>()
        for ((pitch, length) in notes(alert)) {
            val n = (length * RATE).toInt()
            for (i in 0 until n) {
                // without a soft start and end each note would click
                val edge = min(1f, min(i, n - 1 - i) / (0.012f * RATE))
                val a = 2 * PI * pitch * i / RATE
                // some overtones, to be heard over the road
                out += (Short.MAX_VALUE * 0.6 * edge * (0.75 * sin(a) + 0.17 * sin(2 * a) + 0.08 * sin(3 * a))).toInt().toShort()
            }
        }
        return out.toShortArray()
    }
}
