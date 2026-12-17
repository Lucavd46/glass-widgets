package com.glass.widgets.core.glance

import android.content.Context
import android.content.Intent
import androidx.glance.action.Action
import androidx.glance.appwidget.action.actionStartActivity
import com.glass.widgets.core.model.WidgetType

object WidgetIntents {
    const val EXTRA_OPEN_FEATURE = "com.glass.widgets.OPEN_FEATURE"
    const val EXTRA_APP_WIDGET_ID = "com.glass.widgets.APP_WIDGET_ID"
    const val EXTRA_OPEN_STUDIO = "com.glass.widgets.OPEN_STUDIO"
    private const val MAIN_ACTIVITY = "com.glass.widgets.MainActivity"

    /** Intent ouvrant l'écran de gestion d'une fonctionnalité dans l'app. */
    fun openFeature(context: Context, type: WidgetType, appWidgetId: Int? = null): Intent =
        Intent().setClassName(context.packageName, MAIN_ACTIVITY)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_OPEN_FEATURE, type.id)
            .apply { if (appWidgetId != null) putExtra(EXTRA_APP_WIDGET_ID, appWidgetId) }
            // data unique pour que chaque instance ait son PendingIntent
            .setData(android.net.Uri.parse("glass://feature/${type.id}/${appWidgetId ?: 0}"))

    fun openFeatureAction(context: Context, type: WidgetType, appWidgetId: Int? = null): Action =
        actionStartActivity(openFeature(context, type, appWidgetId))

    /** Intent ouvrant le Widget Studio pour une instance. */
    fun openStudio(context: Context, appWidgetId: Int): Intent =
        Intent().setClassName(context.packageName, MAIN_ACTIVITY)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_OPEN_STUDIO, true)
            .putExtra(EXTRA_APP_WIDGET_ID, appWidgetId)
            .setData(android.net.Uri.parse("glass://studio/$appWidgetId"))
}
