package com.ekatama.carlauncher

import android.annotation.TargetApi
import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.AudioTrack
import android.media.MediaRouter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** The silence of [SoundOut] is playing too, but nobody should take it for music. */
@TargetApi(26)
internal fun List<AudioPlaybackConfiguration>.others() = map { it.audioAttributes }
    .filterNot { it.usage == AudioAttributes.USAGE_MEDIA && it.contentType == AudioAttributes.CONTENT_TYPE_SONIFICATION }

/** The step of the volume that is [gain] dB louder than [now], or the last one. */
internal fun louder(now: Int, max: Int, gain: Float, db: (Int) -> Float): Int {
    if (now <= 0) return now   // muted by the driver
    val goal = db(now) + gain
    return (now..max).firstOrNull { db(it) >= goal - 0.5f } ?: max
}

/**
 * Two things about the sound of the other apps, both off until the driver wants them:
 *
 * It stays on the device itself ("This phone") although Bluetooth is connected. Android lets an app choose that for everybody,
 * but only while it plays something, and it goes back to Bluetooth as soon as another app starts to play. So there is
 * silence playing next to the music, begun anew after each change to be the last one.
 *
 * Music keeps its level during a spoken direction. Android itself turns it down to a fifth then, which no app can prevent;
 * the volume is raised instead for as long as the voice lasts, so the voice gets louder as well.
 *
 * Lives in [MediaAccessService], so it also works behind other apps.
 */
@TargetApi(26)
class SoundOut(context: Context, private val prefs: SharedPreferences) {
    enum class Way { NO_BLUETOOTH, NOTHING_PLAYS, PHONE, BLUETOOTH }

    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val router = context.getSystemService(Context.MEDIA_ROUTER_SERVICE) as MediaRouter
    private val handler = Handler(Looper.getMainLooper())
    private var here = false
    private var gain = 0f

    private var silence: AudioTrack? = null
    private var playing = emptyMap<AudioAttributes, Int>()
    private var tries = 0
    private var voiceSince = 0L

    /** For the settings screen: the time of the last voice (0 is never), and the steps before and during it. */
    var lastLift = 0L
        private set
    var lift = 0 to 0
        private set
    val fixed get() = audio.isVolumeFixed

    private val onAudio = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) = look(configs)
    }
    private val onDevices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = again()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = again()
    }
    /** The system reports nothing when a player is killed, or when another app chooses Bluetooth again. */
    private val lookAgain = Runnable { if (silence?.routedDevice.isBluetooth) again() else look() }

    fun start() {
        putBack(left = true)   // the launcher may have been stopped in the middle of a voice
        audio.registerAudioPlaybackCallback(onAudio, handler)
        audio.registerAudioDeviceCallback(onDevices, handler)
    }

    fun stop() {
        audio.unregisterAudioPlaybackCallback(onAudio)
        audio.unregisterAudioDeviceCallback(onDevices)
        handler.removeCallbacksAndMessages(null)
        putBack()
        quiet()
    }

    fun set(here: Boolean, gain: Float) {
        if (gain != this.gain) putBack()
        if (here == this.here && gain == this.gain) return look()
        this.here = here
        this.gain = gain
        again()
    }

    private fun again() {
        playing = emptyMap()
        look()
    }

    private fun look(configs: List<AudioPlaybackConfiguration> = audio.activePlaybackConfigurations) {
        val now = configs.others()
        level(now)
        val each = now.groupingBy { it }.eachCount()
        if (!here || now.isEmpty() || !bluetooth()) {
            quiet()
        } else if (each != playing) {
            tries = 0
            claim()
        }
        playing = each
        handler.removeCallbacks(lookAgain)
        if (now.isNotEmpty()) handler.postDelayed(lookAgain, 5_000)
    }

    // ---------------------------------------------------------------- the way out

    val way get() = when {
        !bluetooth() -> Way.NO_BLUETOOTH
        silence == null -> Way.NOTHING_PLAYS
        silence?.routedDevice.isBluetooth -> Way.BLUETOOTH
        else -> Way.PHONE
    }

    private val AudioDeviceInfo?.isBluetooth get() = this?.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP

    private fun bluetooth() = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.isBluetooth }

    private fun claim() {
        handler.removeCallbacks(turn)
        handler.removeCallbacks(check)
        if (silence != null) turnNow()   // the earlier, the less is lost; it may still be overruled
        val old = silence
        silence = runCatching(::newSilence).getOrNull()
        old?.release()
        if (silence != null) handler.postDelayed(turn, 150)
    }

    private val check: Runnable = Runnable { if (silence?.routedDevice.isBluetooth && ++tries < 4) claim() }
    private val turn = Runnable {
        turnNow()
        handler.postDelayed(check, 800)
    }

    private fun turnNow() {
        runCatching { router.selectRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO, router.defaultRoute) }
    }

    /** Asks for no audio focus, so nothing is paused or turned down for it. */
    private fun newSilence(): AudioTrack {
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
        val track = AudioTrack.Builder().setAudioAttributes(attributes).setAudioFormat(format).setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(RATE).build()   // half a second
        try {
            track.write(ShortArray(RATE / 2), 0, RATE / 2)
            track.setLoopPoints(0, RATE / 2, -1)
            track.play()
        } catch (e: RuntimeException) {
            track.release()
            throw e
        }
        return track
    }

    /** Without the silence Android returns to Bluetooth by itself. */
    private fun quiet() {
        handler.removeCallbacks(turn)
        handler.removeCallbacks(check)
        silence?.release()
        silence = null
    }

    // ---------------------------------------------------------------- the level

    private var ending = false
    private val putBackSoon = Runnable { putBack() }

    private fun level(now: List<AudioAttributes>) {
        if (gain <= 0f) return
        val voice = now.any { it.usage == AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE }
        val music = now.any { it.usage == AudioAttributes.USAGE_MEDIA || it.usage == AudioAttributes.USAGE_UNKNOWN }
        val time = SystemClock.elapsedRealtime()
        if (!voice) {
            voiceSince = 0L
            // Android lets the music come up again in about half a second
            if (LIFT in prefs && !ending) {
                ending = true
                handler.postDelayed(putBackSoon, 400)
            }
            return
        }
        if (voiceSince == 0L) voiceSince = time
        // a track that stays open is not a sentence
        if (!music || time - voiceSince > LONGEST) return putBack()
        handler.removeCallbacks(putBackSoon)
        ending = false
        if (LIFT in prefs || audio.isVolumeFixed) return
        val from = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val to = louder(from, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), gain, ::db)
        lastLift = System.currentTimeMillis()
        lift = from to to
        if (to == from) return
        prefs.edit().putString(LIFT, "$from,$to").apply()
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, to, 0) }
    }

    /** [left]: from before the launcher was stopped; by now the driver may have chosen another volume. */
    private fun putBack(left: Boolean = false) {
        handler.removeCallbacks(putBackSoon)
        ending = false
        val (from, to) = prefs.getString(LIFT, null)?.split(',')?.map { it.toInt() } ?: return
        prefs.edit().remove(LIFT).apply()
        val now = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (left && now != to) return
        // turned up or down during the voice: that is kept
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (now - (to - from)).coerceAtLeast(0), 0) }
    }

    private fun db(step: Int): Float {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val type = silence?.routedDevice?.type ?: AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        val told = if (Build.VERSION.SDK_INT >= 28) runCatching { audio.getStreamVolumeDb(AudioManager.STREAM_MUSIC, step, type) }.getOrNull() else null
        return told ?: ((step - max) * 50f / max)   // about what most devices do
    }

    companion object {
        /** Settings: "phone" to stay off Bluetooth, and the dB the volume is raised by during a voice. */
        const val HERE = "sound_out"
        const val GAIN = "voice_level"
        private const val LIFT = "voice_lift"
        private const val RATE = 48_000
        private const val LONGEST = 20_000L
    }
}
