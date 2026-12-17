package com.glass.widgets.feature.quickcontrol

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.contracts.ContactSource
import com.glass.widgets.core.contracts.FavoriteContact
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.util.AppJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/**
 * Lampe torche via `CameraManager.setTorchMode` (aucune permission CAMERA nécessaire).
 * L'état réel est suivi par un `TorchCallback` (allumée/éteinte par nous, par le panneau rapide ou une autre appli).
 */
object TorchController {
    @Volatile private var cameraId: String? = null
    @Volatile private var resolved = false
    @Volatile private var registered = false
    @Volatile var status: TorchStatus? = null
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var updateJob: Job? = null

    private fun manager(context: Context) = context.getSystemService(CameraManager::class.java)

    fun flashCamera(context: Context): String? {
        if (resolved) return cameraId
        val cm = manager(context) ?: return null.also { resolved = true }
        cameraId = runCatching {
            cm.cameraIdList.firstOrNull { id ->
                val c = cm.getCameraCharacteristics(id)
                c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        }.getOrNull()
        resolved = true
        return cameraId
    }

    @Synchronized
    private fun ensureCallback(context: Context) {
        if (registered) return
        val app = context.applicationContext
        val id = flashCamera(app) ?: run { status = TorchStatus.NO_FLASH; return }
        val cb = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(camera: String, enabled: Boolean) {
                if (camera != id) return
                publish(app, if (enabled) TorchStatus.ON else TorchStatus.OFF)
            }
            override fun onTorchModeUnavailable(camera: String) {
                if (camera != id) return
                publish(app, TorchStatus.UNAVAILABLE)
            }
        }
        runCatching { manager(app)?.registerTorchCallback(cb, Handler(Looper.getMainLooper())) }
            .onSuccess { registered = true }
    }

    private fun publish(context: Context, s: TorchStatus) {
        val changed = status != null && status != s
        status = s
        if (!changed) return
        updateJob?.cancel()
        updateJob = scope.launch {
            delay(150)
            runCatching { WidgetUpdater.updateType(context, WidgetType.QUICK_CONTROL) }
        }
    }

    /** État actuel ; attend brièvement le premier rappel (le système le livre dès l'enregistrement). */
    suspend fun current(context: Context): TorchStatus {
        ensureCallback(context)
        status?.let { return it }
        return withTimeoutOrNull(400) {
            while (status == null) delay(20)
            status
        } ?: TorchStatus.OFF
    }

    /** Bascule la lampe. Retourne le nouvel état demandé, ou null si impossible. */
    suspend fun toggle(context: Context): TorchStatus? {
        val id = flashCamera(context) ?: return null
        val now = current(context)
        if (now == TorchStatus.UNAVAILABLE || now == TorchStatus.NO_FLASH) return null
        val target = now != TorchStatus.ON
        return runCatching { manager(context)?.setTorchMode(id, target) }
            .fold(onSuccess = { if (target) TorchStatus.ON else TorchStatus.OFF }, onFailure = { null })
            ?.also { status = it }
    }
}

/** Intents système utilisés par les tuiles (toujours des écrans publics documentés). */
object QuickIntents {
    fun wifiCandidates(): List<Intent> = listOf(
        Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY),
        Intent(Settings.ACTION_WIFI_SETTINGS),
    )

    fun bluetooth(): Intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)

    fun manageWriteSettings(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))

    fun dial(phone: String): Intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone, null))
    fun call(phone: String): Intent = Intent(Intent.ACTION_CALL, Uri.fromParts("tel", phone, null))

    /** Premier intent résolu par le système (repli si un écran n'existe pas sur cet appareil). */
    fun firstResolvable(context: Context, candidates: List<Intent>): Intent? =
        candidates.firstOrNull { it.resolveActivity(context.packageManager) != null }

    fun newTask(i: Intent): Intent = i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/** Volume et luminosité. */
object SystemControls {
    fun adjustVolume(context: Context, up: Boolean): Boolean = runCatching {
        val am = context.getSystemService(AudioManager::class.java) ?: return false
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
        true
    }.getOrDefault(false)

    fun canWriteSettings(context: Context): Boolean = Settings.System.canWrite(context)

    /** Luminosité actuelle en % (null si illisible). */
    fun brightnessPercent(context: Context): Int? = runCatching {
        QuickControlLogic.rawToPercent(Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS))
    }.getOrNull()

    fun isAutoBrightness(context: Context): Boolean = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
    }.getOrDefault(false)

    /** Passe au palier suivant (désactive la luminosité adaptative). Retourne le nouveau % ou null sans autorisation. */
    fun cycleBrightness(context: Context): Int? {
        if (!canWriteSettings(context)) return null
        val cur = brightnessPercent(context) ?: 0
        val next = QuickControlLogic.nextBrightnessPercent(if (isAutoBrightness(context)) -10 else cur)
        return runCatching {
            val cr = context.contentResolver
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, QuickControlLogic.percentToRaw(next))
            next
        }.getOrNull()
    }

    fun hasCallPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
}

/** Icône d'application réduite en bitmap (taille bornée pour RemoteViews). */
object AppIcons {
    fun bitmap(context: Context, packageName: String, sizePx: Int = 96): Bitmap? = runCatching {
        val d = context.packageManager.getApplicationIcon(packageName)
        val s = sizePx.coerceIn(24, 160)
        Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888).also { b ->
            val c = Canvas(b)
            d.setBounds(0, 0, s, s)
            d.draw(c)
        }
    }.getOrNull()
}

@Serializable
private data class StoredContact(val name: String, val phone: String)

/**
 * Contacts favoris choisis par l'utilisateur (ACTION_PICK : accès ponctuel au contact choisi, sans READ_CONTACTS).
 * Seuls le nom et le numéro sont conservés, dans le stockage privé de l'appli.
 */
class FavoriteContactsStore(context: Context) : ContactSource {
    private val prefs = context.applicationContext.getSharedPreferences("w1_quick_contacts", Context.MODE_PRIVATE)

    fun all(): List<FavoriteContact> = runCatching {
        AppJson.decodeFromString<List<StoredContact>>(prefs.getString(KEY, "[]") ?: "[]").map { FavoriteContact(it.name, it.phone) }
    }.getOrDefault(emptyList())

    /** Ajoute (ou met à jour le nom d'un numéro déjà présent). Retourne false si le numéro est invalide. */
    fun add(name: String, rawPhone: String): Boolean {
        val phone = QuickControlLogic.sanitizePhone(rawPhone) ?: return false
        val list = all().filter { it.phone != phone } + FavoriteContact(name.ifBlank { phone }, phone)
        save(list)
        return true
    }

    fun remove(phone: String) = save(all().filter { it.phone != phone })

    private fun save(list: List<FavoriteContact>) {
        prefs.edit().putString(KEY, AppJson.encodeToString(list.map { StoredContact(it.name, it.phone) })).apply()
    }

    override suspend fun favorites(): List<FavoriteContact> = all()

    private companion object { const val KEY = "favorites" }
}
