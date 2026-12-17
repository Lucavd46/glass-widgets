package com.glass.widgets.ui

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.glance.WidgetIntents
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.ui.shell.DeepLink
import com.glass.widgets.ui.shell.Routes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeepLinkTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test fun featureIntentFromWidget() {
        val link = DeepLink.from(WidgetIntents.openFeature(ctx, WidgetType.PARCEL_TRACKER, 42))
        assertEquals(DeepLink.Feature(WidgetType.PARCEL_TRACKER, 42), link)
        assertEquals("feature/parcel_tracker/42", link!!.route)
        assertEquals(Routes.feature(WidgetType.JARVIS, null), DeepLink.Feature(WidgetType.JARVIS, null).route)
    }

    @Test fun studioIntentFromWidget() {
        val link = DeepLink.from(WidgetIntents.openStudio(ctx, 7))
        assertEquals(DeepLink.Studio(7), link)
        assertEquals("studio/instance/7", link!!.route)
    }

    @Test fun ordinaryOrInvalidIntentsAreIgnored() {
        assertNull(DeepLink.from(null))
        assertNull(DeepLink.from(Intent(Intent.ACTION_MAIN)))
        assertNull(DeepLink.from(Intent().putExtra(WidgetIntents.EXTRA_OPEN_FEATURE, "inconnu")))
        assertNull(DeepLink.from(Intent().putExtra(WidgetIntents.EXTRA_OPEN_STUDIO, true))) // sans id d'instance
    }
}
