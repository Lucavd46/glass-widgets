package com.glass.widgets.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidgetManager
import com.glass.widgets.core.model.WidgetType

/** Point unique pour rafraîchir les widgets (évite les rafraîchissements inutiles). */
object WidgetUpdater {
    /** Rafraîchit toutes les instances d'un type, s'il en existe. */
    suspend fun updateType(context: Context, type: WidgetType) {
        if (instanceIds(context, type).isEmpty()) return
        com.glass.widgets.core.glance.GlassRefresh.refreshAll(context, WidgetRegistry.widget(type))
    }

    suspend fun updateTypes(context: Context, vararg types: WidgetType) = types.forEach { updateType(context, it) }

    /** Rafraîchit une instance précise (après modification dans le Studio). */
    suspend fun updateInstance(context: Context, appWidgetId: Int) {
        val type = AppContainer.get(context).widgetConfigs.get(appWidgetId)?.type ?: return
        val glanceId = runCatching { GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId) }.getOrNull() ?: return
        com.glass.widgets.core.glance.GlassRefresh.refresh(context, WidgetRegistry.widget(type), glanceId)
    }

    suspend fun updateEverything(context: Context) = WidgetType.entries.forEach { updateType(context, it) }

    fun instanceIds(context: Context, type: WidgetType): IntArray =
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, WidgetRegistry.receiverClass(type)))

    fun isPinSupported(context: Context): Boolean = AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

    /**
     * Demande au launcher (One UI le supporte) d'ajouter le widget à l'écran d'accueil.
     * [extras] est transmis au callback (ex. id d'une configuration enregistrée à appliquer).
     */
    fun requestPin(context: Context, type: WidgetType, savedConfigId: Long? = null, builderLayoutId: Long? = null): Boolean {
        val mgr = AppWidgetManager.getInstance(context)
        if (!mgr.isRequestPinAppWidgetSupported) return false
        val callbackIntent = Intent(context, PinCallbackReceiver::class.java).apply {
            putExtra(PinCallbackReceiver.EXTRA_TYPE, type.id)
            savedConfigId?.let { putExtra(PinCallbackReceiver.EXTRA_SAVED_ID, it) }
            builderLayoutId?.let { putExtra(PinCallbackReceiver.EXTRA_LAYOUT_ID, it) }
        }
        val pi = PendingIntent.getBroadcast(
            context, (type.id.hashCode() * 31 + (savedConfigId ?: 0L).hashCode() + (builderLayoutId ?: 0L).hashCode()),
            callbackIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        return mgr.requestPinAppWidget(ComponentName(context, WidgetRegistry.receiverClass(type)), null, pi)
    }
}
