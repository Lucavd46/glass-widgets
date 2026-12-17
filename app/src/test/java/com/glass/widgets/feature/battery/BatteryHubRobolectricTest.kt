package com.glass.widgets.feature.battery

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.data.CoreDatabase
import com.glass.widgets.core.data.WidgetConfigRepository
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.ProgressShape
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
// Application nue : évite les tâches WorkManager planifiées par GlassApp.onCreate, qui fuient entre les tests.
@Config(sdk = [34], application = Application::class)
class BatteryHubRobolectricTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: CoreDatabase
    private lateinit var configs: WidgetConfigRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, CoreDatabase::class.java).allowMainThreadQueries().build()
        configs = WidgetConfigRepository(db)
    }

    @After fun tearDown() = db.close()

    @Test fun bluetoothPermissionDeniedGivesDegradedState() = runTest {
        shadowOf(context as Application).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        assertEquals(AccessoriesState.NoPermission, BatteryReader.accessories(context))
        val data = BatteryHubWidget().loadData(context, configs.getOrCreate(31, WidgetType.BATTERY_HUB))
        assertEquals(AccessoriesState.NoPermission, data.accessories)
    }

    @Test fun permissionGrantedDoesNotReportNoPermission() = runTest {
        shadowOf(context as Application).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        val s = BatteryReader.accessories(context)
        assertNotEquals(AccessoriesState.NoPermission, s)
    }

    @Test fun phoneBatteryFromStickyIntent() {
        val i = Intent(Intent.ACTION_BATTERY_CHANGED)
            .putExtra(BatteryManager.EXTRA_LEVEL, 37).putExtra(BatteryManager.EXTRA_SCALE, 100)
            .putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
            .putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_USB)
            .putExtra(BatteryManager.EXTRA_TEMPERATURE, 285)
        val b = BatteryReader.fromIntent(i)
        assertEquals(37, b.level)
        assertTrue(b.charging)
        assertEquals(ChargeSource.USB, b.source)
        assertEquals(28.5f, b.temperatureC!!, 0.01f)
    }

    @Test fun instancesHaveDistinctSettings() = runTest {
        shadowOf(context as Application).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        configs.getOrCreate(41, WidgetType.BATTERY_HUB)
        configs.getOrCreate(42, WidgetType.BATTERY_HUB)
        configs.updateSettings(41, WidgetType.BATTERY_HUB, BatteryOptions(lowThreshold = 30, shapeOverride = ProgressShape.HORIZONTAL, showAccessories = false).toSettings())
        val w = BatteryHubWidget()
        val a = w.loadData(context, configs.get(41)!!)
        val b = w.loadData(context, configs.get(42)!!)
        assertEquals(30, a.options.lowThreshold)
        assertEquals(AccessoriesState.Ready(emptyList()), a.accessories) // accessoires masqués : aucune lecture Bluetooth
        assertEquals(20, b.options.lowThreshold)
        assertEquals(AccessoriesState.NoPermission, b.accessories)
    }
}
