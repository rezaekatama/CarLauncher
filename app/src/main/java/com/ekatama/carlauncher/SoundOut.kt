package com.ekatama.carlauncher

import android.annotation.TargetApi
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.AudioTrack
import android.media.MediaRouter
import android.os.Handler
import android.os.Looper

/** The silence of [SoundOut] is playing too, but nobody should take it for music. */
@TargetApi(26)
internal fun List<AudioPlaybackConfiguration>.others() = map { it.audioAttributes }
    .filterNot { it.usage == AudioAttributes.USAGE_MEDIA && it.contentType == AudioAttributes.CONTENT_TYPE_SONIFICATION }

/**
 * Keeps the sound of all apps on the device itself ("This phone") although Bluetooth is connected; off until the driver wants it.
 *
 * Android lets an app choose that for everybody, but only while it plays something, and it goes back to Bluetooth as soon as
 * another app starts to play. So there is silence playing next to the music, begun anew after each change to be the last one.
 * Bluetooth stays connected, which the buttons on a steering wheel may need.
 *
 * Lives in [MediaAccessService], so it also works behind other apps.
 */
@TargetApi(26)
class SoundOut(context: Context) {
    enum class Way { NO_BLUETOOTH, NOTHING_PLAYS, PHONE, BLUETOOTH }

    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val router = context.getSystemService(Context.MEDIA_ROUTER_SERVICE) as MediaRouter
    private val handler = Handler(Looper.getMainLooper())
    private var silence: AudioTrack? = null
    private var playing = emptyMap<AudioAttributes, Int>()
    private var tries = 0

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
        audio.registerAudioPlaybackCallback(onAudio, handler)
        audio.registerAudioDeviceCallback(onDevices, handler)
        again()
    }

    fun stop() {
        audio.unregisterAudioPlaybackCallback(onAudio)
        audio.unregisterAudioDeviceCallback(onDevices)
        handler.removeCallbacksAndMessages(null)
        quiet()
    }

    private fun again() {
        playing = emptyMap()
        look()
    }

    private fun look(configs: List<AudioPlaybackConfiguration> = audio.activePlaybackConfigurations) {
        val now = configs.others()
        val each = now.groupingBy { it }.eachCount()
        if (now.isEmpty() || !bluetooth()) {
            quiet()
        } else if (each != playing) {
            tries = 0
            claim()
        }
        playing = each
        handler.removeCallbacks(lookAgain)
        if (now.isNotEmpty()) handler.postDelayed(lookAgain, 5_000)
    }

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

    companion object {
        /** Settings: "phone" to stay off Bluetooth. */
        const val HERE = "sound_out"
        private const val RATE = 48_000
    }
}
