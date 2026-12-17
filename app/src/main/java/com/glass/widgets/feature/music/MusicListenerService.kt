package com.glass.widgets.feature.music

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.glass.widgets.feature.activity.NotificationFeed
import com.glass.widgets.feature.battery.BatteryEvents

/**
 * Service d'écoute des notifications (autorisé par l'utilisateur dans « Accès aux notifications »).
 *
 * Usages, et uniquement ceux-ci :
 * - lire les sessions multimédias actives (Music Glass, Dynamic Activity) via MediaSessionManager ;
 * - afficher la dernière notification des applications **explicitement choisies** dans Dynamic Activity.
 * Le contenu des notifications reste en mémoire (jamais écrit sur disque ni envoyé sur le réseau).
 */
class MusicListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        MediaSessionRepository.refresh(this)
        MediaSessionRepository.scheduleWidgetUpdate(applicationContext)
        runCatching { NotificationFeed.rebuild(this, activeNotifications ?: emptyArray()) }
        // Le processus vit tant que l'écoute est active : on en profite pour suivre branchement/débranchement.
        BatteryEvents.registerRuntime(applicationContext)
    }

    override fun onListenerDisconnected() {
        MediaSessionRepository.stopTracking(this)
        NotificationFeed.clear(applicationContext)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        NotificationFeed.onPosted(applicationContext, sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        NotificationFeed.onRemoved(applicationContext, sbn)
    }
}
