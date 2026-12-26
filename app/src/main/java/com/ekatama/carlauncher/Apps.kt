package com.ekatama.carlauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.drawable.Drawable
import android.net.Uri

class AppEntry(val label: String, val component: ComponentName, val icon: Drawable)

/** Dock shortcuts that work out of the box; [packages] are tried in order. */
enum class Preset(val label: Int, val icon: Int, val packages: List<String>) {
    MAPS(R.string.maps, R.drawable.ic_app_maps, listOf("com.google.android.apps.maps", "com.waze", "com.google.android.apps.mapslite")),
    YOUTUBE(
        R.string.youtube, R.drawable.ic_app_youtube,
        listOf("com.google.android.youtube", "app.revanced.android.youtube", "com.google.android.apps.youtube.mango"),
    ),

    /** Any music app will do: the tile takes the look of the one that is installed. */
    MUSIC(
        R.string.music, R.drawable.ic_app_music,
        listOf(
            "com.spotify.music", "com.spotify.lite", "com.google.android.apps.youtube.music", "app.revanced.android.apps.youtube.music",
            "com.syu.music", "com.microntek.music", "com.tw.music",
        ),
    ),

    /** Bluetooth phone apps of the common head-unit platforms (FYT, MTCD, TopWay). */
    PHONE(R.string.phone, R.drawable.ic_app_phone, listOf("com.syu.bt", "com.microntek.bluetooth", "com.tw.bt")),

    /** On a head unit Android Auto arrives through a receiver app. */
    AUTO(
        R.string.android_auto, R.drawable.ic_app_auto,
        listOf(
            "com.zjinnova.zlink", "com.syu.carlink", "cn.manstep.phonemirrorBox", "com.suding.speedplay",
            "gb.xxy.hr", "com.google.android.projection.gearhead",
        ),
    ),
    APPS(R.string.apps, R.drawable.ic_app_apps, emptyList()),
}

class AppCatalog(private val context: Context, private val prefs: SharedPreferences) {
    private val pm = context.packageManager

    /** Slow on first use (loads every icon): call off the main thread. */
    fun load(): List<AppEntry> = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .filter { it.activityInfo.packageName != context.packageName }
        .map { AppEntry(it.loadLabel(pm).toString(), ComponentName(it.activityInfo.packageName, it.activityInfo.name), it.loadIcon(pm)) }
        .sortedBy { it.label.lowercase() }

    fun preset(slot: Int): Preset? = if (custom(slot) == null) Preset.entries.getOrNull(slot) else null

    fun custom(slot: Int): ComponentName? = prefs.getString("slot_$slot", null)?.let(ComponentName::unflattenFromString)

    fun assign(slot: Int, app: ComponentName?) =
        prefs.edit().apply { if (app == null) remove("slot_$slot") else putString("slot_$slot", app.flattenToString()) }.apply()

    /** Label and icon of a customised slot, or null when that app has been uninstalled. */
    fun describe(c: ComponentName): Pair<CharSequence, Drawable>? = runCatching {
        val info = pm.getActivityInfo(c, 0)
        info.loadLabel(pm) to info.loadIcon(pm)
    }.getOrNull()

    /** The music app that is actually there, for the tile's own label and icon. */
    fun describe(p: Preset): Pair<CharSequence, Drawable>? =
        if (p == Preset.MUSIC) p.packages.firstNotNullOfOrNull(pm::getLaunchIntentForPackage)?.component?.let(::describe) else null

    fun launch(c: ComponentName): Boolean = start(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(c))

    fun launch(p: Preset): Boolean {
        p.packages.firstNotNullOfOrNull(pm::getLaunchIntentForPackage)?.let { if (start(it)) return true }
        return when (p) {
            Preset.PHONE -> start(Intent(Intent.ACTION_DIAL, Uri.parse("tel:")))
            Preset.MUSIC -> start(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC))
            else -> false
        }
    }

    fun start(i: Intent): Boolean = runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        .also { ok -> if (ok) i.component?.let { AutoReturn.opening(context, it) } }
}
