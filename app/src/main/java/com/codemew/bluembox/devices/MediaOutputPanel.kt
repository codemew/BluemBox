package com.codemew.bluembox.devices

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRouter2
import android.os.Build
import android.provider.Settings

/** An activity of Samsung's "Media and devices" app, as the phone itself describes it. */
data class PanelActivity(val name: String, val exported: Boolean, val permission: String?, val enabled: Boolean = true) {
    /** Other apps may start it: Samsung exports it and asks for no permission. */
    val launchable: Boolean get() = exported && enabled && permission == null
}

/**
 * Opens the panel where Bluetooth speakers are picked.
 *
 * Samsung Dual audio is switched on in Samsung's own Media output panel, which belongs to the
 * "Media and devices" system app. Android's generic switcher ([MediaRouter2.showSystemOutputSwitcher])
 * can only move audio from one speaker to another: in AOSP, adding a second Bluetooth route is a no-op
 * (SystemMediaRoute2Provider.selectRoute). So Samsung's panel is tried first, the generic one after.
 *
 * Samsung doesn't document the activity, so it's looked up on the phone rather than assumed.
 */
class MediaOutputPanel(private val context: Context) {
    enum class Opened { SAMSUNG, SYSTEM_SWITCHER, BLUETOOTH_SETTINGS }

    /** Every activity of Samsung's panel app; empty when it isn't installed. Shown in diagnostics. */
    fun samsungActivities(): List<PanelActivity> = try {
        context.packageManager
            .getPackageInfo(SAMSUNG_PANEL, PackageManager.PackageInfoFlags.of(PackageManager.GET_ACTIVITIES.toLong()))
            .activities.orEmpty()
            .map { PanelActivity(it.name, it.exported, it.permission, it.enabled) }
    } catch (_: PackageManager.NameNotFoundException) { emptyList() }

    val samsungPanel: PanelActivity? by lazy { pick(samsungActivities()) }

    fun open(): Opened {
        samsungPanel?.let { panel ->
            val intent = Intent().setComponent(ComponentName(SAMSUNG_PANEL, panel.name)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            // ActivityNotFoundException or SecurityException: fall through to the generic switcher.
            if (runCatching { context.startActivity(intent) }.isSuccess) return Opened.SAMSUNG
        }
        val shown = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            runCatching { MediaRouter2.getInstance(context).showSystemOutputSwitcher() }.getOrDefault(false)
        if (shown) return Opened.SYSTEM_SWITCHER
        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return Opened.BLUETOOTH_SETTINGS
    }

    companion object {
        const val SAMSUNG_PANEL = "com.samsung.android.mdx.quickboard"

        /** Best first. Anything else in the package (settings, device control, ...) is never opened. */
        private val NAMES = listOf("MediaActivity", "MediaOutputActivity", "AudioOutputActivity")

        fun pick(activities: List<PanelActivity>): PanelActivity? = activities
            .filter { it.launchable && it.name.substringAfterLast('.') in NAMES }
            .minByOrNull { NAMES.indexOf(it.name.substringAfterLast('.')) }
    }
}
