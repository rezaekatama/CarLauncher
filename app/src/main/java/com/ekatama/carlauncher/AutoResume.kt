package com.ekatama.carlauncher

import android.annotation.TargetApi
import android.content.ComponentName
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Tells a pause caused by a spoken direction from one the driver wanted: only a pause that falls together with a voice
 * counts, and each voice is answered once. All times are in milliseconds on one clock.
 */
internal class PromptPause {
    private var voices = 0
    private var began = NEVER
    private var ended = NEVER
    private var pausedAt = NEVER
    private var caused = false
    private var presses = 0
    private var pressedAt = NEVER
    private var ignoreUntil = NEVER

    /** [count] navigation voices are sounding. True when another one has just begun. */
    fun voices(count: Int, now: Long): Boolean {
        val more = count > voices
        if (more) {
            began = now
            // the music is often stopped just before the voice is heard
            if (pausedAt != NEVER && now - pausedAt <= BEFORE) caused = true
        } else if (count == 0 && voices > 0) {
            // not if it was answered already, or went on for so long that it was no direction
            ended = if (now - began <= LONGEST) now else NEVER
        }
        voices = count
        return more
    }

    fun paused(now: Long) {
        if (now < ignoreUntil) return
        pausedAt = now
        caused = if (voices > 0) now - began <= LONGEST else now - ended <= AFTER
        presses = 0
    }

    /** Music is playing again, or something else, such as a call, is the reason for the silence. */
    fun cancel() {
        pausedAt = NEVER
        caused = false
    }

    /** The driver pressed pause in the launcher itself. */
    fun wanted(now: Long) {
        cancel()
        ignoreUntil = now + 2_000
    }

    /** When to press play, or null. */
    fun due(): Long? {
        if (!caused) return null
        val quiet = if (voices > 0) pausedAt + PATIENCE else maxOf(ended, pausedAt) + SETTLE
        return if (presses == 0) quiet else maxOf(quiet, pressedAt + RETRY)
    }

    fun pressed(now: Long) {
        pressedAt = now
        // the driver has the last word: another pause needs another voice
        began = NEVER
        ended = NEVER
        if (++presses == 2) cancel()
    }

    private companion object {
        const val NEVER = -1_000_000_000L
        const val BEFORE = 3_000
        const val AFTER = 3_000
        /** A track that is open for longer is not a sentence. */
        const val LONGEST = 20_000
        /** CarLink gives the sound back one second after a direction. */
        const val SETTLE = 2_000
        const val PATIENCE = 15_000
        const val RETRY = 4_000
    }
}

/** Presses play when a direction spoken by CarPlay leaves the music paused. Lives in [MediaAccessService], so it also works behind CarPlay. */
@TargetApi(26)
class AutoResume(context: Context) {
    private val sessions = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val component = ComponentName(context, MediaAccessService::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val rule = PromptPause()
    private var players = emptyMap<MediaSession.Token, Player>()
    /** Players that stopped since the music last played, first one first. */
    private val stopped = LinkedHashSet<MediaSession.Token>()
    private val pressSoon = Runnable(::press)

    /** Wall-clock times for the settings screen; 0 is never. */
    var lastVoice = 0L
        private set
    var lastResume = 0L
        private set

    private inner class Player(val controller: MediaController) : MediaController.Callback() {
        var playing = controller.isPlaying

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            val now = controller.isPlaying
            if (now == playing) return
            playing = now
            if (now) {
                stopped.clear()
                rule.cancel()
            } else {
                stopped += controller.sessionToken
                rule.paused(SystemClock.elapsedRealtime())
            }
            look()
        }
    }

    private val onSessions = MediaSessionManager.OnActiveSessionsChangedListener { watch(it.orEmpty()) }
    private val onAudio = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) = look(configs)
    }

    fun start() {
        // refused when access was taken away at this very moment
        runCatching {
            sessions.addOnActiveSessionsChangedListener(onSessions, component)
            watch(sessions.getActiveSessions(component))
        }
        audio.registerAudioPlaybackCallback(onAudio, handler)
        look()
    }

    fun stop() {
        sessions.removeOnActiveSessionsChangedListener(onSessions)
        audio.unregisterAudioPlaybackCallback(onAudio)
        handler.removeCallbacks(pressSoon)
        watch(emptyList())
    }

    fun wanted() = rule.wanted(SystemClock.elapsedRealtime())

    private fun watch(list: List<MediaController>) {
        val old = players
        players = list.associate { it.sessionToken to (old[it.sessionToken] ?: Player(it).also { p -> it.registerCallback(p, handler) }) }
        for ((token, p) in old) if (token !in players) p.controller.unregisterCallback(p)
    }

    private fun look(configs: List<AudioPlaybackConfiguration> = audio.activePlaybackConfigurations) {
        val usages = configs.map { it.audioAttributes.usage }
        if (rule.voices(usages.count { it == AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE }, SystemClock.elapsedRealtime())) {
            lastVoice = System.currentTimeMillis()
        }
        // the phone brings the music back by itself after a call or Siri
        val talking = AudioAttributes.USAGE_VOICE_COMMUNICATION in usages || AudioAttributes.USAGE_ASSISTANT in usages
        if (talking || audio.mode != AudioManager.MODE_NORMAL) rule.cancel()
        handler.removeCallbacks(pressSoon)
        rule.due()?.let { handler.postDelayed(pressSoon, maxOf(0, it - SystemClock.elapsedRealtime())) }
    }

    private fun press() {
        // the system reports nothing when a player is killed, so ask once more
        look()
        val now = SystemClock.elapsedRealtime()
        if (now < (rule.due() ?: return)) return
        val ready = stopped.mapNotNull(players::get).map { it.controller }.filter {
            (it.playbackState?.actions ?: 0) and (PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PLAY_PAUSE) != 0L
        }
        // the car's own Bluetooth shows the same iPhone, but would take the sound away from CarPlay
        val player = ready.firstOrNull { !isBluetooth(it.packageName) } ?: ready.firstOrNull() ?: return rule.cancel()
        player.transportControls.play()
        lastResume = System.currentTimeMillis()
        rule.pressed(now)
        look()
    }
}
