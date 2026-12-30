package com.ekatama.carlauncher

import android.annotation.TargetApi
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.AudioTrack
import android.media.MediaRouter
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.roundToInt

/** The silence of [SoundOut] is playing too, but nobody should take it for music. */
@TargetApi(26)
internal fun List<AudioPlaybackConfiguration>.others() = map { it.audioAttributes }
    .filterNot { it.usage == AudioAttributes.USAGE_MEDIA && it.contentType == AudioAttributes.CONTENT_TYPE_SONIFICATION }

/**
 * Remembers the volume the driver chose, to tell a volume that a spoken direction has left behind: one that went down while the
 * voice was heard or just before or after. All times are in milliseconds on one clock.
 */
internal class VoiceLevel {
    var own = -1
        private set
    private var now = -1
    private var changed = NEVER
    private var began = NEVER
    private var ended = NEVER
    private var voice = false

    fun volume(v: Int, time: Long) {
        if (v == now) return
        settle(time)
        now = v
        changed = time
        // a voice may come right after it, so it is not the driver's yet; but nothing except the driver turns it up
        if (v > own) own = v
    }

    /** True when a voice has just ended. */
    fun voice(on: Boolean, time: Long): Boolean {
        if (on == voice) return false
        if (on) {
            settle(time)
            // sentences that follow each other count as one
            if (began == NEVER) began = time
        } else {
            ended = time
        }
        voice = on
        return !on
    }

    /** The volume to go back to after a voice, or null when it is as it was. */
    fun back(time: Long): Int? {
        if (voice || began == NEVER) return null
        val v = own.takeIf { now in 0 until own && changed >= began - AROUND && changed <= ended + AROUND }
        began = NEVER
        settle(time)
        own = v ?: now
        return v
    }

    /** What went down without a voice near it was the driver. */
    private fun settle(time: Long) {
        if (!voice && began == NEVER && time - changed > AROUND) own = now
    }

    private companion object {
        const val NEVER = -1_000_000_000L
        const val AROUND = 1_500L
    }
}

/**
 * The levels the driver has fixed, null for one that is left alone. Android has a single volume for music and spoken directions, so
 * the one for directions holds only while there is one.
 */
internal class FixedLevels {
    var music: Int? = null
    var voice: Int? = null
    private var before = -1

    /** The volume is the one for a voice now, which says nothing about what the driver wants for the music. */
    val borrowed get() = before >= 0

    /** The volume to have now, or null for whatever it is. [own] is what the driver had chosen before the voice. */
    fun want(speaking: Boolean, own: Int): Int? {
        val v = voice
        if (speaking && v != null) {
            if (!borrowed) before = own
            return v
        }
        val back = before.takeIf { borrowed }
        before = -1
        return music.takeUnless { speaking } ?: back
    }
}

/**
 * Three things about the sound of the other apps, all off until the driver wants them:
 *
 * It stays on the device itself ("This phone") although Bluetooth is connected. Android lets an app choose that for everybody,
 * but only while it plays something, and it goes back to Bluetooth as soon as another app starts to play. So there is
 * silence playing next to the music, begun anew after each change to be the last one.
 *
 * Music comes up again after a spoken direction. Android turns it down for the voice, and up again when the navigation app gives
 * the audio focus back; if it does not, the music stays quiet. No app can lift that for another one, but the music app does by
 * asking for the focus anew, which most do when they are paused and played again. The volume itself is put back as well.
 *
 * The volume can be fixed, one level for music and one for spoken directions. Whatever else changes it is undone.
 *
 * Lives in [MediaAccessService], so it also works behind other apps.
 */
@TargetApi(26)
class SoundOut(private val context: Context) {
    enum class After { NOTHING, VOLUME, REPLAY }
    enum class Way { NO_BLUETOOTH, NOTHING_PLAYS, PHONE, BLUETOOTH }

    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val router = context.getSystemService(Context.MEDIA_ROUTER_SERVICE) as MediaRouter
    private val handler = Handler(Looper.getMainLooper())
    private var here = false
    private var after = After.NOTHING

    private var silence: AudioTrack? = null
    private var playing = emptyMap<AudioAttributes, Int>()
    private var tries = 0

    private val level = VoiceLevel()
    private var voiceSince = 0L
    private var musicBefore = false

    private val levels = FixedLevels()
    private var speaking = false
    private var undone = 0
    private var undoneSince = 0L

    /** Wall-clock times for the settings screen; 0 is never. */
    var lastVoice = 0L
        private set
    var lastReplay = 0L
        private set
    /** The volume that was found after a voice, and the one it was put back to. */
    var putBack: Pair<Int, Int>? = null
        private set

    val volume get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    val loudest = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    val unchangeable get() = audio.isVolumeFixed
    /** The volume the last voice had. */
    var voiceVolume = 0
        private set

    private val onAudio = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) = look(configs)
    }
    private val onDevices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = again()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = again()
    }
    /** The system reports nothing when a player is killed, or when another app chooses Bluetooth again. */
    private val lookAgain = Runnable { if (silence?.routedDevice.isBluetooth) again() else look() }

    /** Not in the documentation, but sent by every version; without it the volume is only looked at when a player changes. */
    private val onVolume = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            lookAtVolume()
            handler.removeCallbacks(undo)
            handler.postDelayed(undo, 400)
        }
    }

    fun start() {
        lookAtVolume()
        audio.registerAudioPlaybackCallback(onAudio, handler)
        audio.registerAudioDeviceCallback(onDevices, handler)
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(onVolume, filter, Context.RECEIVER_NOT_EXPORTED) else context.registerReceiver(onVolume, filter)
    }

    fun stop() {
        audio.unregisterAudioPlaybackCallback(onAudio)
        audio.unregisterAudioDeviceCallback(onDevices)
        context.unregisterReceiver(onVolume)
        handler.removeCallbacksAndMessages(null)
        speaking = false
        hold()
        // not in the middle of the short pause
        playAgain()
        quiet()
    }

    /** [music] and [voice] in percent, or null to leave the volume alone. */
    fun set(here: Boolean, after: After, music: Int?, voice: Int?) {
        this.after = after
        levels.music = music?.let(::step)
        levels.voice = voice?.let(::step)
        if (here == this.here) return look()
        this.here = here
        again()
    }

    private fun step(percent: Int) = (loudest * percent / 100f).roundToInt().coerceAtLeast(1)

    private fun again() {
        playing = emptyMap()
        look()
    }

    private fun look(configs: List<AudioPlaybackConfiguration> = audio.activePlaybackConfigurations) {
        val now = configs.others()
        voice(now)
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

    // ---------------------------------------------------------------- after a voice

    private var paused = emptyList<MediaController>()
    private val restore = Runnable { restoreNow() }
    private val playSoon = Runnable { playAgain() }

    private fun lookAtVolume() {
        if (!levels.borrowed) level.volume(volume, SystemClock.elapsedRealtime())
    }

    /** True when the volume had to be changed. */
    private fun hold(): Boolean {
        val want = levels.want(speaking, level.own) ?: return false
        if (want == volume || audio.isVolumeFixed) return false
        SoundLog.note(context.getString(R.string.log_we_volume, want))
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, want, 0) }
        lookAtVolume()
        return true
    }

    /** Something else has changed the volume. If it insists, it wins for a while, or the music would go up and down all the time. */
    private val undo = Runnable {
        val time = SystemClock.elapsedRealtime()
        if (time - undoneSince > 10_000) {
            undoneSince = time
            undone = 0
        }
        if (undone < 8 && hold()) undone++
    }

    private fun voice(now: List<AudioAttributes>) {
        val time = SystemClock.elapsedRealtime()
        val heard = now.any { it.usage == AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE }
        if (!heard) voiceSince = 0L else if (voiceSince == 0L) voiceSince = time
        // a track that stays open for longer is not a sentence any more, though it may well keep the focus
        val on = heard && time - voiceSince < LONGEST
        if (on) {
            handler.removeCallbacks(restore)
            lastVoice = System.currentTimeMillis()
            if (now.any { it.usage == AudioAttributes.USAGE_MEDIA || it.usage == AudioAttributes.USAGE_UNKNOWN }) musicBefore = true
        }
        // time for Android to do it by itself, and for the next sentence
        if (level.voice(on, time)) handler.postDelayed(restore, SETTLE)
        speaking = on
        hold()
        if (on) voiceVolume = volume
    }

    private fun restoreNow() {
        lookAtVolume()
        val back = level.back(SystemClock.elapsedRealtime())
        val music = musicBefore
        musicBefore = false
        if (after == After.NOTHING) return
        if (back != null && levels.music == null && !audio.isVolumeFixed) {
            putBack = volume to back
            SoundLog.note(context.getString(R.string.log_we_volume, back))
            runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, back, 0) }
        }
        if (after != After.REPLAY || !music || audio.mode != AudioManager.MODE_NORMAL) return
        val sessions = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        paused = runCatching { sessions.getActiveSessions(ComponentName(context, MediaAccessService::class.java)) }.getOrDefault(emptyList())
            .filter { it.isPlaying && !isBluetooth(it.packageName) && (it.playbackState?.actions ?: 0) and CAN_PAUSE != 0L }.take(1)
        if (paused.isEmpty()) return
        SoundLog.note(context.getString(R.string.log_we_replay))
        paused.forEach { it.transportControls.pause() }
        lastReplay = System.currentTimeMillis()
        handler.postDelayed(playSoon, PAUSE)
    }

    private fun playAgain() {
        handler.removeCallbacks(playSoon)
        paused.forEach { it.transportControls.play() }
        paused = emptyList()
    }

    companion object {
        /** Settings: "phone" to stay off Bluetooth, and what to do after a voice: "volume" or "replay". */
        const val HERE = "sound_out"
        const val AFTER = "after_voice"
        /** Settings: the fixed levels, in percent. */
        const val MUSIC = "volume_music"
        const val VOICE = "volume_voice"
        private const val RATE = 48_000
        private const val LONGEST = 20_000L
        private const val SETTLE = 1_500L
        private const val PAUSE = 400L
        private const val CAN_PAUSE = PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE
    }
}
