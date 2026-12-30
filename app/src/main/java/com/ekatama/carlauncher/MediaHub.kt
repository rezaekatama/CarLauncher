package com.ekatama.carlauncher

import android.annotation.TargetApi
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.KeyEvent
import java.net.URL
import java.util.concurrent.Executors

/** The key to the active media sessions. Of the notifications only those of Google Maps are read. Android keeps it alive behind other apps. */
class MediaAccessService : NotificationListenerService() {
    private var connected = false
    private var resume: AutoResume? = null
    private var sound: SoundOut? = null
    private var log: SoundLog? = null
    private var mapsOn = false

    override fun onListenerConnected() {
        onMain {
            connected = true
            running = this
            apply()
        }
    }

    override fun onListenerDisconnected() = end()

    override fun onDestroy() {
        end()
        super.onDestroy()
    }

    override fun onNotificationPosted(n: StatusBarNotification?) {
        if (n != null) onMain { if (mapsOn) MapsNav.posted(this, n) }
    }

    override fun onNotificationRemoved(n: StatusBarNotification?) {
        if (n != null) onMain { MapsNav.removed(n) }
    }

    /** Android 6 calls from another thread. */
    private fun onMain(run: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) run() else Handler(Looper.getMainLooper()).post(run)
    }

    private fun end() {
        connected = false
        if (running === this) running = null
        apply()
    }

    private fun apply() {
        mapsOn = connected && getSharedPreferences("launcher", MODE_PRIVATE).getBoolean(MapsNav.ON, true)
        // looked at anew each time, in case Android has missed to tell of one
        if (mapsOn) runCatching { MapsNav.start(this, activeNotifications.orEmpty().toList()) } else MapsNav.stop()
        if (Build.VERSION.SDK_INT < 26) return
        val prefs = getSharedPreferences("launcher", MODE_PRIVATE)
        val on = connected && prefs.getBoolean(RESUME, false)
        if (on != (resume != null)) {
            resume?.stop()
            resume = if (on) AutoResume(this).also { it.start() } else null
        }
        if (connected != (log != null)) {
            log?.stop()
            log = if (connected) SoundLog(this).also { it.start() } else null
        }
        val here = prefs.getString(SoundOut.HERE, null) != null
        val after = when (prefs.getString(SoundOut.AFTER, null)) {
            "volume" -> SoundOut.After.VOLUME
            "replay" -> SoundOut.After.REPLAY
            else -> SoundOut.After.NOTHING
        }
        val music = prefs.getString(SoundOut.MUSIC, null)?.toIntOrNull()
        val voice = prefs.getString(SoundOut.VOICE, null)?.toIntOrNull()
        val wanted = connected && (here || after != SoundOut.After.NOTHING || music != null || voice != null)
        if (wanted != (sound != null)) {
            sound?.stop()
            sound = if (wanted) SoundOut(this).also { it.start() } else null
        }
        sound?.set(here, after, music, voice)
    }

    companion object {
        const val RESUME = "auto_resume"
        private var running: MediaAccessService? = null
        private var waiting = false
        val autoResume get() = running?.resume
        val soundOut get() = running?.sound
        val soundLog get() = running?.log

        /** The setting has changed, or the launcher has just started. */
        fun refresh(context: Context) {
            running?.apply()
            // Android can forget to bring the service back after an update of the app
            if (running == null && Build.VERSION.SDK_INT >= 26) runCatching { requestRebind(name(context)) }
            if (running == null && !waiting) {
                waiting = true
                val app = context.applicationContext
                Handler(Looper.getMainLooper()).postDelayed({ if (running == null && isAllowed(app)) revive(app) }, REVIVE_MS)
            }
        }

        private fun name(context: Context) = ComponentName(context, MediaAccessService::class.java)

        fun isAllowed(context: Context) = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == name(context) }

        /**
         * When the app is stopped by force while Android is connecting the service, as just after an update, Android leaves the
         * service alone and does not listen to requestRebind() either. It does look again at a service that is new to it.
         * Once in the life of the app.
         */
        private fun revive(context: Context) = runCatching {
            for (state in intArrayOf(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)) {
                context.packageManager.setComponentEnabledSetting(name(context), state, PackageManager.DONT_KILL_APP)
            }
        }

        private const val REVIVE_MS = 15_000L
    }
}

internal val MediaController.isPlaying
    get() = when (playbackState?.state) {
        PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_FAST_FORWARDING, PlaybackState.STATE_REWINDING,
        PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS, PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> true
        else -> false
    }

/** The head unit's own Bluetooth player. */
internal fun isBluetooth(pkg: String) = "bluetooth" in pkg || pkg.endsWith(".bt")

/** [sourceIcon] is null when the sound comes from somewhere that does not say who it is. */
data class NowPlaying(val title: String, val artist: String, val art: Bitmap?, val playing: Boolean, val sourceIcon: Drawable?)

/**
 * Which player the card shows. The one that was [started] last wins, then the one already on the card, then the
 * system's own order (most recent first). A paused player only counts when it can say what it was playing.
 */
internal fun <T> choosePlayer(all: List<T>, current: T?, started: T?, playing: (T) -> Boolean, titled: (T) -> Boolean): T? =
    started?.takeIf(playing)
        ?: current?.takeIf { it in all && playing(it) }
        ?: all.firstOrNull { playing(it) && titled(it) }
        ?: all.firstOrNull(playing)
        ?: current?.takeIf { it in all && titled(it) }
        ?: all.firstOrNull(titled)

/** Follows whichever app is playing (Bluetooth, YouTube, YouTube Music, Spotify, radio ...) and controls it. */
class MediaHub(private val context: Context, private val onChange: (NowPlaying?) -> Unit) {
    private val sessions = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val component = ComponentName(context, MediaAccessService::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var all: List<Player> = emptyList()
    private var current: Player? = null
    private var listening = false
    private var artUri: Uri? = null
    private var artBitmap: Bitmap? = null
    private var audible = false

    /**
     * With its sound sent over the car's Bluetooth, CarLink up to 1.0.18 is no player for Android, though its widget still
     * names the song. Counts only while no player is playing.
     */
    var carPlay: CarPlaySong? = null
        set(value) {
            if (field == value) return
            field = value
            pick()
        }
    /** The card shows [carPlay]. */
    var fromCarPlay = false
        private set

    val allowed: Boolean
        get() = MediaAccessService.isAllowed(context)

    /** One media session. Equal to every other object for the same session, as the system hands out new ones each time. */
    private inner class Player(val controller: MediaController) : MediaController.Callback() {
        val source by lazy { source(controller.packageName) }
        private var was = playing

        val playing get() = controller.isPlaying
        val title get() = controller.metadata?.text(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, MediaMetadata.METADATA_KEY_TITLE)

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            val started = playing && !was
            was = playing
            pick(if (started) this else null)
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) = pick()
        override fun onSessionDestroyed() = reload()
        override fun equals(other: Any?) = other is Player && other.controller.sessionToken == controller.sessionToken
        override fun hashCode() = controller.sessionToken.hashCode()
    }

    private val onSessions = MediaSessionManager.OnActiveSessionsChangedListener { watch(it.orEmpty()) }

    /** Head-unit players without a media session can still be heard. Checked with a delay, as sound fades out after a pause. */
    private val checkAudible = object : Runnable {
        override fun run() {
            // plain MediaPlayer apps do not state a usage
            val now = Build.VERSION.SDK_INT >= 26 && audio.activePlaybackConfigurations.others().any {
                it.usage == AudioAttributes.USAGE_MEDIA || it.usage == AudioAttributes.USAGE_UNKNOWN
            }
            if (now != audible) {
                audible = now
                pick()
            }
            // the system reports nothing when a player is killed
            if (now) handler.postDelayed(this, 3000)
        }
    }
    private val onAudio by lazy { AudioWatch() }

    @TargetApi(26)
    private inner class AudioWatch : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) = checkSoon()
    }

    private fun checkSoon() {
        handler.removeCallbacks(checkAudible)
        handler.postDelayed(checkAudible, 1200)
    }

    /** Until the system lets us in: right after access is granted, or while the head unit is still booting. */
    private val retry = Runnable(::start)

    fun start() {
        handler.removeCallbacks(retry)
        if (!listening) handler.postDelayed(retry, 3000)
        if (!allowed) return pick()
        if (!listening) {
            listening = runCatching { sessions.addOnActiveSessionsChangedListener(onSessions, component) }.isSuccess
            if (listening) handler.removeCallbacks(retry)
            if (listening && Build.VERSION.SDK_INT >= 26) {
                audio.registerAudioPlaybackCallback(onAudio, handler)
                checkSoon()
            }
        }
        reload()
    }

    fun stop() {
        if (listening) {
            sessions.removeOnActiveSessionsChangedListener(onSessions)
            if (Build.VERSION.SDK_INT >= 26) audio.unregisterAudioPlaybackCallback(onAudio)
        }
        listening = false
        handler.removeCallbacks(retry)
        handler.removeCallbacks(checkAudible)
        all.forEach { it.controller.unregisterCallback(it) }
        all = emptyList()
    }

    private fun reload() = watch(runCatching { sessions.getActiveSessions(component) }.getOrDefault(emptyList()))

    private fun watch(list: List<MediaController>) {
        all.forEach { it.controller.unregisterCallback(it) }
        all = list.map { Player(it) }
        all.forEach { it.controller.registerCallback(it) }
        // the list arrives most recent first, so it knows better than the card who started last
        pick(all.firstOrNull { it.playing && it.title != null })
    }

    private fun pick(started: Player? = null) {
        val p = choosePlayer(all, current, started, { it.playing }, { it.title != null })
        val song = carPlay?.takeIf { p?.playing != true && (it.playing || p == null) }
        fromCarPlay = song != null
        if (song != null) {
            current = null
            val (name, icon) = source(song.pkg)
            return onChange(NowPlaying(song.title, song.artist.ifEmpty { name }, null, song.playing, icon))
        }
        if (audible && p?.playing != true) {
            current = null
            return onChange(NowPlaying(context.getString(R.string.playing), context.getString(R.string.audio_untitled), null, true, null))
        }
        current = p ?: return onChange(null)
        val m = p.controller.metadata
        val (name, icon) = p.source
        val by = m?.text(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        val title = p.title
        onChange(NowPlaying(title ?: name, by ?: if (title != null) name else context.getString(R.string.playing), m?.let(::cover), p.playing, icon))
    }

    /** Name and icon of the app behind a session; Bluetooth runs in a system package nobody would recognise. */
    private fun source(pkg: String): Pair<String, Drawable?> {
        val pm = context.packageManager
        if (isBluetooth(pkg)) return context.getString(R.string.bluetooth) to context.getDrawable(R.drawable.ic_src_bluetooth)
        return runCatching { pm.getApplicationInfo(pkg, 0).let { it.loadLabel(pm).toString() to it.loadIcon(pm) } }
            .getOrDefault(context.getString(R.string.music) to null)
    }

    private fun cover(m: MediaMetadata): Bitmap? {
        listOf(MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            .firstNotNullOfOrNull(m::getBitmap)?.let { return it }
        val uri = m.text(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
            ?.let(Uri::parse) ?: return null
        if (uri != artUri) {
            artUri = uri
            artBitmap = null
            io.execute {
                val b = runCatching { load(uri) }.getOrNull() ?: return@execute
                handler.post {
                    if (uri == artUri) {
                        artBitmap = b
                        if (listening) pick()
                    }
                }
            }
        }
        return artBitmap
    }

    private fun load(uri: Uri): Bitmap? {
        val bytes = if (uri.scheme == "https" || uri.scheme == "http") {
            val c = URL(uri.toString()).openConnection().apply { connectTimeout = 8000; readTimeout = 8000 }
            c.getInputStream().use { it.readBytes() }
        } else {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        o.inJustDecodeBounds = false
        o.inSampleSize = maxOf(1, minOf(o.outWidth, o.outHeight) / 300)
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    }

    private fun MediaMetadata.text(vararg keys: String) = keys.firstNotNullOfOrNull { getString(it)?.takeIf(String::isNotBlank) }

    fun toggle() {
        // a pause pressed here is meant, also when a direction is being spoken
        MediaAccessService.autoResume?.wanted()
        if (fromCarPlay) return bluetooth?.let { if (carPlay?.playing == true) it.pause() else it.play() } ?: key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        current?.let { if (it.playing) it.controller.transportControls.pause() else it.controller.transportControls.play() }
            ?: key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    }

    /** Carries the buttons to the iPhone when its sound comes over the car's Bluetooth. */
    private val bluetooth get() = all.firstOrNull { isBluetooth(it.controller.packageName) }?.controller?.transportControls
    private val target get() = if (fromCarPlay) bluetooth else current?.controller?.transportControls

    fun next() = target?.skipToNext() ?: key(KeyEvent.KEYCODE_MEDIA_NEXT)
    fun previous() = target?.skipToPrevious() ?: key(KeyEvent.KEYCODE_MEDIA_PREVIOUS)

    /** The app that is playing, if it has a media session. */
    val packageName get() = current?.controller?.packageName

    /** Brings up the app that is playing. */
    fun open(): Boolean {
        val c = current?.controller ?: return false
        try {
            c.sessionActivity?.send() ?: context.packageManager.getLaunchIntentForPackage(c.packageName)
                ?.let(context::startActivity) ?: return false
        } catch (_: PendingIntent.CanceledException) {
            return false
        }
        return true
    }

    /** Without session access the media keys still reach the last player. */
    private fun key(code: Int) {
        val t = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
    }
}
