package com.ekatama.carlauncher

import android.annotation.TargetApi
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.MediaRouter
import android.os.Build
import android.os.Handler
import android.os.Looper

/** What a player is for, as far as it matters to the music. */
internal enum class Heard(val label: Int) {
    MUSIC(R.string.log_music), VOICE(R.string.log_voice), ASSISTANT(R.string.log_assistant), PHONE(R.string.log_phone),
    NOTICE(R.string.log_notice), OTHER(R.string.log_other);

    companion object {
        fun of(usage: Int): Heard? = when (usage) {
            AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_UNKNOWN, AudioAttributes.USAGE_GAME -> MUSIC
            AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE -> VOICE
            AudioAttributes.USAGE_ASSISTANT, AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY -> ASSISTANT
            AudioAttributes.USAGE_VOICE_COMMUNICATION, AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING -> PHONE
            AudioAttributes.USAGE_NOTIFICATION, AudioAttributes.USAGE_NOTIFICATION_RINGTONE, AudioAttributes.USAGE_NOTIFICATION_EVENT,
            AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_REQUEST, AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT,
            AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_DELAYED, AudioAttributes.USAGE_ALARM -> NOTICE
            AudioAttributes.USAGE_ASSISTANCE_SONIFICATION -> null   // the click of a button
            else -> OTHER
        }
    }
}

/** [mic]: what each microphone in use is opened for, see [MediaRecorder.AudioSource]. */
internal data class SoundState(
    val volume: Int, val mode: Int = AudioManager.MODE_NORMAL, val bluetooth: Boolean = false,
    val mic: List<Int> = emptyList(), val players: Map<Heard, Int> = emptyMap(),
) {
    sealed class Change {
        data class Volume(val from: Int, val to: Int) : Change()
        data class Mode(val mode: Int) : Change()
        data class Way(val bluetooth: Boolean) : Change()
        data class Mic(val sources: List<Int>) : Change()
        /** [count] players of this kind now, 0 when it fell silent. */
        data class Players(val kind: Heard, val count: Int) : Change()
    }

    fun since(old: SoundState): List<Change> = buildList {
        if (mode != old.mode) add(Change.Mode(mode))
        if (mic != old.mic) add(Change.Mic(mic))
        for (k in Heard.entries) {
            val n = players[k] ?: 0
            if (n != (old.players[k] ?: 0)) add(Change.Players(k, n))
        }
        if (volume != old.volume) add(Change.Volume(old.volume, volume))
        if (bluetooth != old.bluetooth) add(Change.Way(bluetooth))
    }
}

/**
 * Writes down what happens to the sound of this device, to find out why music turns quiet or thin: a photo of the list tells
 * whether something here did it, or something further on in the car. Kept in memory only.
 *
 * Lives in [MediaAccessService], so it also sees what happens behind other apps.
 */
@TargetApi(26)
class SoundLog(private val context: Context) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val router = context.getSystemService(Context.MEDIA_ROUTER_SERVICE) as MediaRouter
    private val handler = Handler(Looper.getMainLooper())
    private var last: SoundState? = null

    private val onAudio = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) = look()
    }
    private val onMic = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) = look()
    }
    private val onDevices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = devices(R.string.log_device_on, added)
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = devices(R.string.log_device_off, removed)
    }
    private val onVolume = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = look()
    }
    private val lookAgain = Runnable { look() }

    fun start() {
        audio.registerAudioPlaybackCallback(onAudio, handler)
        audio.registerAudioRecordingCallback(onMic, handler)
        audio.registerAudioDeviceCallback(onDevices, handler)
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(onVolume, filter, Context.RECEIVER_NOT_EXPORTED) else context.registerReceiver(onVolume, filter)
        look()
    }

    fun stop() {
        audio.unregisterAudioPlaybackCallback(onAudio)
        audio.unregisterAudioRecordingCallback(onMic)
        audio.unregisterAudioDeviceCallback(onDevices)
        context.unregisterReceiver(onVolume)
        handler.removeCallbacksAndMessages(null)
    }

    private fun look() {
        val players = audio.activePlaybackConfigurations.others().mapNotNull { Heard.of(it.usage) }.groupingBy { it }.eachCount()
        val now = SoundState(
            audio.getStreamVolume(AudioManager.STREAM_MUSIC), audio.mode,
            router.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO)?.deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH,
            audio.activeRecordingConfigurations.map { it.clientAudioSource }.sorted(), players,
        )
        last?.let { now.since(it) }?.forEach { note(text(it)) }
        last = now
        // nothing reports the mode or the way out on every version
        handler.removeCallbacks(lookAgain)
        if (players.isNotEmpty() || now.mode != AudioManager.MODE_NORMAL) handler.postDelayed(lookAgain, 3_000)
    }

    private fun devices(what: Int, list: Array<out AudioDeviceInfo>) {
        val names = list.filter { it.isSink }.map { name(it) }.distinct()
        if (names.isNotEmpty()) note(context.getString(what, names.joinToString(", ")))
        look()
    }

    private fun name(d: AudioDeviceInfo) = when (d.type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "speaker"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "earpiece"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth audio (${d.productName})"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth telepon (${d.productName})"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB (${d.productName})"
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "kabel audio"
        AudioDeviceInfo.TYPE_TELEPHONY -> "jaringan telepon"
        else -> "tipe ${d.type}"
    }

    private fun text(c: SoundState.Change): String = when (c) {
        is SoundState.Change.Volume -> context.getString(R.string.log_volume, c.from, c.to)
        is SoundState.Change.Mode -> context.getString(R.string.log_mode, modeName(c.mode))
        is SoundState.Change.Way -> context.getString(if (c.bluetooth) R.string.log_way_bt else R.string.log_way_here)
        is SoundState.Change.Mic -> if (c.sources.isEmpty()) context.getString(R.string.log_mic_off) else
            context.getString(R.string.log_mic_on, c.sources.joinToString(", ", transform = ::micName))
        is SoundState.Change.Players -> context.getString(c.kind.label) + when (c.count) {
            0 -> context.getString(R.string.log_ends)
            1 -> context.getString(R.string.log_begins)
            else -> context.getString(R.string.log_several, c.count)
        }
    }

    private fun modeName(mode: Int) = when (mode) {
        AudioManager.MODE_NORMAL -> context.getString(R.string.log_mode_normal)
        AudioManager.MODE_RINGTONE -> context.getString(R.string.log_mode_ring)
        AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION -> context.getString(R.string.log_mode_call)
        else -> "$mode"
    }

    private fun micName(source: Int) = when (source) {
        MediaRecorder.AudioSource.VOICE_RECOGNITION, HOTWORD -> context.getString(R.string.log_mic_assistant)
        MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.VOICE_CALL -> context.getString(R.string.log_mic_phone)
        else -> context.getString(R.string.log_mic_other, source)
    }

    /** How things are at this moment, for the top of the list. */
    fun now(): String {
        look()
        val s = last ?: return ""
        return context.getString(
            R.string.log_now, s.volume, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), modeName(s.mode),
            if (s.bluetooth) "Bluetooth" else "This phone",
            if (s.mic.isEmpty()) context.getString(R.string.log_mic_none) else s.mic.joinToString(", ", transform = ::micName),
        )
    }

    companion object {
        private const val HOTWORD = 1999   // hidden, but what an assistant listens with
        private const val MOST = 200
        /** Wall-clock time and what happened, oldest first. */
        val history = ArrayDeque<Pair<Long, String>>()

        /** Also for what the launcher does itself, so that it is not taken for something else. */
        fun note(text: String) {
            if (history.size >= MOST) history.removeFirst()
            history.addLast(System.currentTimeMillis() to text)
        }
    }
}
