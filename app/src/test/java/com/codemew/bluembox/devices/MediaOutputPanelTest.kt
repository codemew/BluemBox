package com.codemew.bluembox.devices

import android.app.Application
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Runs the real lookup and launch code against a simulated phone. Android 13 has no public switcher, so Bluetooth settings is the last resort. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class MediaOutputPanelTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val pkg = MediaOutputPanel.SAMSUNG_PANEL

    private fun install(vararg activities: PanelActivity) = shadowOf(app.packageManager).installPackage(
        PackageInfo().apply {
            packageName = pkg
            applicationInfo = ApplicationInfo().apply { packageName = pkg }
            this.activities = activities.map { a ->
                ActivityInfo().apply { packageName = pkg; name = a.name; exported = a.exported; permission = a.permission; enabled = a.enabled }
            }.toTypedArray()
        },
    )

    @Test fun opensSamsungsPanelWhenThePhoneHasIt() {
        install(PanelActivity("$pkg.view.SettingsActivity", true, null), PanelActivity("$pkg.view.MediaActivity", true, null))
        assertEquals(MediaOutputPanel.Opened.SAMSUNG, MediaOutputPanel(app).open())
        val started = shadowOf(app).nextStartedActivity
        assertEquals(pkg, started.component?.packageName)
        assertEquals("$pkg.view.MediaActivity", started.component?.className)
    }

    @Test fun leavesAPanelAloneThatSamsungKeepsPrivate() {
        install(PanelActivity("$pkg.view.MediaActivity", false, null), PanelActivity("$pkg.MediaOutputActivity", true, "com.samsung.PRIVATE"))
        val panel = MediaOutputPanel(app)
        assertNull(panel.samsungPanel)
        assertEquals(MediaOutputPanel.Opened.BLUETOOTH_SETTINGS, panel.open())
        assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, shadowOf(app).nextStartedActivity.action)
    }

    @Test fun fallsBackOnPhonesWithoutSamsungsApp() {
        val panel = MediaOutputPanel(app)
        assertEquals(emptyList<PanelActivity>(), panel.samsungActivities())
        assertEquals(MediaOutputPanel.Opened.BLUETOOTH_SETTINGS, panel.open())
    }

    @Test fun neverOpensAnUnrelatedScreen() =
        assertNull(MediaOutputPanel.pick(listOf(PanelActivity("$pkg.view.DeviceActivity", true, null), PanelActivity("$pkg.MediaActivity", true, null, enabled = false))))
}
