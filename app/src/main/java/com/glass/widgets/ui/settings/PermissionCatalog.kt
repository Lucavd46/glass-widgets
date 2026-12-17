package com.glass.widgets.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** Statut réel d'une autorisation. */
enum class PermissionState {
    GRANTED,
    DENIED,
    /** Aucune fonctionnalité installée n'en a besoin dans cette version (non déclarée au manifeste). */
    NOT_USED,
}

sealed interface PermissionKind {
    /** Autorisation demandée par la fenêtre système standard. */
    data class Runtime(val permission: String) : PermissionKind
    /** Accès spécial : se règle dans les paramètres Android (pas de fenêtre de demande). */
    data class Special(val settingsAction: String, val withPackageUri: Boolean) : PermissionKind
}

data class PermissionItem(
    val id: String,
    val title: String,
    val why: String,
    val ifDenied: String,
    val kind: PermissionKind,
    val usedBy: String,
)

/** Liste des autorisations utiles, avec explication en français et vérification du statut réel. */
object PermissionCatalog {
    const val BATTERY = "battery"
    const val NOTIF_LISTENER = "notif_listener"

    val items: List<PermissionItem> = listOf(
        PermissionItem(
            "location", "Localisation approximative",
            "Affiche la météo de l'endroit où vous êtes, sans saisir de ville. Seule une position approximative (quartier) est lue.",
            "La météo utilise la ville choisie dans « Météo », ou reste à configurer.",
            PermissionKind.Runtime(Manifest.permission.ACCESS_COARSE_LOCATION), "Smart Clock, JARVIS, DRIPR, Night Mode",
        ),
        PermissionItem(
            "calendar", "Calendrier",
            "Lit vos événements à venir pour les afficher dans les widgets (lecture seule, rien n'est envoyé).",
            "Les widgets n'affichent pas vos événements ; le reste fonctionne normalement.",
            PermissionKind.Runtime(Manifest.permission.READ_CALENDAR), "JARVIS, Smart Campus, Night Mode",
        ),
        PermissionItem(
            "notifications", "Notifications",
            "Permet les rappels (cours, colis, sorties, Focus) et l'affichage d'une activité en cours.",
            "Aucun rappel ne sera affiché ; les widgets restent à jour.",
            PermissionKind.Runtime(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else ""), "Parcel Tracker, Focus, Drop Radar",
        ),
        PermissionItem(
            NOTIF_LISTENER, "Accès aux notifications",
            "Permet à Music Glass de lire le titre en cours et de piloter le lecteur, et à Dynamic Activity de montrer vos activités (minuteur, trajet…).",
            "Music Glass et Dynamic Activity n'affichent rien de ce qui est en cours de lecture.",
            PermissionKind.Special(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, false), "Music Glass, Dynamic Activity",
        ),
        PermissionItem(
            "overlay", "Affichage par-dessus les autres applis",
            "Nécessaire pour afficher une capsule flottante d'activité en cours.",
            "La capsule flottante n'est pas disponible ; le widget fonctionne sur l'écran d'accueil.",
            PermissionKind.Special(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, true), "Dynamic Activity",
        ),
        PermissionItem(
            "bluetooth", "Appareils Bluetooth à proximité",
            "Lit le niveau de batterie de vos écouteurs, montre ou manette connectés.",
            "Battery Hub n'affiche que la batterie du téléphone.",
            PermissionKind.Runtime(Manifest.permission.BLUETOOTH_CONNECT), "Battery Hub",
        ),
        PermissionItem(
            "write_settings", "Modifier les paramètres système",
            "Permet à Quick Control et Night Mode de régler la luminosité de l'écran en un geste.",
            "Le bouton luminosité ouvre les réglages Android à la place.",
            PermissionKind.Special(Settings.ACTION_MANAGE_WRITE_SETTINGS, true), "Quick Control, Night Mode",
        ),
        PermissionItem(
            BATTERY, "Optimisation de la batterie",
            "One UI peut mettre l'application en veille et retarder la mise à jour des widgets. Pour des widgets toujours à jour : Paramètres › Batterie › Limites d'utilisation en arrière-plan › « Applis jamais en veille » › ajoutez GLASS Widgets.",
            "Les widgets peuvent se mettre à jour avec du retard quand le téléphone est inactif.",
            PermissionKind.Special(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, false), "Tous les widgets",
        ),
    )

    private fun declared(context: Context): Set<String> = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        info.requestedPermissions?.toSet() ?: emptySet()
    }.getOrDefault(emptySet())

    private fun hasNotificationListenerService(context: Context): Boolean = runCatching {
        context.packageManager.queryIntentServices(
            Intent("android.service.notification.NotificationListenerService").setPackage(context.packageName), 0,
        ).isNotEmpty()
    }.getOrDefault(false)

    fun state(context: Context, item: PermissionItem): PermissionState {
        val pkg = context.packageName
        val decl = declared(context)
        return when (item.id) {
            NOTIF_LISTENER -> when {
                !hasNotificationListenerService(context) -> PermissionState.NOT_USED
                pkg in NotificationManagerCompat.getEnabledListenerPackages(context) -> PermissionState.GRANTED
                else -> PermissionState.DENIED
            }
            "overlay" -> when {
                Manifest.permission.SYSTEM_ALERT_WINDOW !in decl -> PermissionState.NOT_USED
                Settings.canDrawOverlays(context) -> PermissionState.GRANTED
                else -> PermissionState.DENIED
            }
            "write_settings" -> when {
                Manifest.permission.WRITE_SETTINGS !in decl -> PermissionState.NOT_USED
                Settings.System.canWrite(context) -> PermissionState.GRANTED
                else -> PermissionState.DENIED
            }
            BATTERY -> {
                val pm = context.getSystemService(PowerManager::class.java)
                if (pm?.isIgnoringBatteryOptimizations(pkg) == true) PermissionState.GRANTED else PermissionState.DENIED
            }
            else -> {
                val perm = (item.kind as PermissionKind.Runtime).permission
                when {
                    perm.isEmpty() -> PermissionState.GRANTED // Notifications avant Android 13 : accordées d'office.
                    perm !in decl -> PermissionState.NOT_USED
                    ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED -> PermissionState.GRANTED
                    else -> PermissionState.DENIED
                }
            }
        }
    }

    fun states(context: Context): Map<String, PermissionState> = items.associate { it.id to state(context, it) }

    /** Nombre d'autorisations utiles (utilisées par une fonctionnalité) encore refusées, hors optimisation batterie. */
    fun missingCount(states: Map<String, PermissionState>): Int = states.count { (id, s) -> id != BATTERY && s == PermissionState.DENIED }

    fun settingsIntent(context: Context, kind: PermissionKind.Special): Intent =
        Intent(kind.settingsAction).apply {
            if (kind.withPackageUri) data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun appDetailsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun hasLocation(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
}
