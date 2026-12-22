package com.example.core.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R

/**
 * Home Screen Android Widget ("Backpack Next Up") showing the next live event
 * or upcoming scheduled class with one-tap launch into the Backpack app.
 */
class BackpackNextUpWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        private const val PREFS_NAME = "backpack_widget_prefs"
        private const val KEY_BADGE = "badge"
        private const val KEY_STATUS = "status"
        private const val KEY_TITLE = "title"
        private const val KEY_SUBTITLE = "subtitle"

        fun syncNextUp(
            context: Context,
            badge: String,
            status: String,
            title: String,
            subtitle: String
        ) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .putString(KEY_BADGE, badge)
                .putString(KEY_STATUS, status)
                .putString(KEY_TITLE, title)
                .putString(KEY_SUBTITLE, subtitle)
                .apply()

            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, BackpackNextUpWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isNotEmpty()) {
                ids.forEach { id -> updateWidget(context, manager, id) }
            }
        }

        private fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val badge = prefs.getString(KEY_BADGE, "BACKPACK NEXT UP") ?: "BACKPACK NEXT UP"
            val status = prefs.getString(KEY_STATUS, "TAP TO OPEN") ?: "TAP TO OPEN"
            val title = prefs.getString(KEY_TITLE, "Ready to learn on Backpack") ?: "Ready to learn on Backpack"
            val subtitle = prefs.getString(KEY_SUBTITLE, "Tap to view live events, classes & polls")
                ?: "Tap to view live events, classes & polls"

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val views = RemoteViews(context.packageName, R.layout.widget_backpack_next_up).apply {
                setTextViewText(R.id.widget_badge, badge)
                setTextViewText(R.id.widget_status_pill, status)
                setTextViewText(R.id.widget_title, title)
                setTextViewText(R.id.widget_subtitle, subtitle)
                setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
