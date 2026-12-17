package com.glass.widgets.feature.battery

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Lecture des batteries : téléphone (intent collant) et accessoires Bluetooth connectés. */
object BatteryReader {
    /** Extras cachés mais présents sur AOSP / One UI (utilisés par l'écran Batterie des Réglages). */
    private const val EXTRA_MAX_CHARGING_CURRENT = "max_charging_current"
    private const val EXTRA_MAX_CHARGING_VOLTAGE = "max_charging_voltage"

    /** Lit l'intent collant ACTION_BATTERY_CHANGED (aucun récepteur enregistré, aucun coût). */
    fun phone(context: Context): PhoneBattery? {
        val i: Intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        return fromIntent(i)
    }

    fun fromIntent(i: Intent): PhoneBattery = BatteryLogic.parse(
        level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
        scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100),
        status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1),
        plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0),
        temperatureTenths = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE),
        maxCurrentUa = i.getIntExtra(EXTRA_MAX_CHARGING_CURRENT, -1),
        maxVoltageUv = i.getIntExtra(EXTRA_MAX_CHARGING_VOLTAGE, -1),
    )

    fun hasBluetoothPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /**
     * Accessoires connectés et leur niveau.
     *
     * Le niveau vient de `BluetoothDevice.getBatteryLevel()` — API **cachée**, appelée par réflexion :
     * elle peut disparaître ou être bloquée, et de nombreux appareils (dont certains Galaxy Buds, qui transmettent
     * leur batterie via le protocole propriétaire de Galaxy Wearable) ne l'exposent pas → « niveau non exposé ».
     */
    @SuppressLint("MissingPermission")
    suspend fun accessories(context: Context): AccessoriesState = withContext(Dispatchers.IO) {
        if (!hasBluetoothPermission(context)) return@withContext AccessoriesState.NoPermission
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return@withContext AccessoriesState.Unsupported
        try {
            if (!adapter.isEnabled) return@withContext AccessoriesState.BluetoothOff
            val bonded = adapter.bondedDevices.orEmpty()
            val viaProfiles = connectedViaProfiles(context, adapter)
            val connected = bonded.filter { d -> d.address in viaProfiles || reflectIsConnected(d) == true }
            AccessoriesState.Ready(
                connected.map { d ->
                    Accessory(
                        name = runCatching { d.alias ?: d.name }.getOrNull() ?: "Appareil Bluetooth",
                        address = d.address,
                        level = BatteryLogic.normalizeBluetoothLevel(reflectBatteryLevel(d)),
                    )
                }.sortedBy { it.name.lowercase() }
            )
        } catch (e: SecurityException) {
            AccessoriesState.NoPermission
        }
    }

    private fun reflectIsConnected(d: BluetoothDevice): Boolean? =
        runCatching { d.javaClass.getMethod("isConnected").invoke(d) as? Boolean }.getOrNull()

    private fun reflectBatteryLevel(d: BluetoothDevice): Int? =
        runCatching { d.javaClass.getMethod("getBatteryLevel").invoke(d) as? Int }.getOrNull()

    /** Appareils connectés via les profils publics audio (A2DP, mains libres) : repli si la réflexion échoue. */
    @SuppressLint("MissingPermission")
    private suspend fun connectedViaProfiles(context: Context, adapter: BluetoothAdapter): Set<String> {
        val result = mutableSetOf<String>()
        for (profile in listOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET)) {
            val addresses = withTimeoutOrNull(1500) {
                suspendCancellableCoroutine<List<String>> { cont ->
                    val ok = adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                        override fun onServiceConnected(p: Int, proxy: BluetoothProfile) {
                            val list = runCatching { proxy.connectedDevices.map { it.address } }.getOrDefault(emptyList())
                            runCatching { adapter.closeProfileProxy(p, proxy) }
                            if (cont.isActive) cont.resume(list)
                        }
                        override fun onServiceDisconnected(p: Int) { if (cont.isActive) cont.resume(emptyList()) }
                    }, profile)
                    if (!ok && cont.isActive) cont.resume(emptyList())
                }
            }
            if (addresses != null) result += addresses
        }
        return result
    }
}
