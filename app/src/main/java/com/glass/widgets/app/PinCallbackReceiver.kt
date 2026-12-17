package com.glass.widgets.app

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.glass.widgets.core.model.WidgetType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Reçoit l'id du widget épinglé par le launcher et lui applique la configuration demandée. */
class PinCallbackReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val type = WidgetType.fromId(intent.getStringExtra(EXTRA_TYPE) ?: return) ?: return
        val savedId = intent.getLongExtra(EXTRA_SAVED_ID, -1L)
        val layoutId = intent.getLongExtra(EXTRA_LAYOUT_ID, -1L)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = AppContainer.get(context).widgetConfigs
                if (savedId > 0) repo.applySavedToInstance(savedId, appWidgetId)
                else {
                    val cfg = repo.getOrCreate(appWidgetId, type)
                    if (layoutId > 0) repo.save(cfg.copy(builderLayoutId = layoutId))
                }
                WidgetUpdater.updateInstance(context, appWidgetId)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_TYPE = "type"
        const val EXTRA_SAVED_ID = "saved_id"
        const val EXTRA_LAYOUT_ID = "layout_id"
    }
}
