package com.spamfilter.app.service
import com.spamfilter.app.R

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.domain.ScheduledProfile

/** Widget che mostra lo stato reale della protezione e consente pausa/riattiva. */
class StatusWidgetProvider : AppWidgetProvider() {
    companion object {
        const val ACTION_TOGGLE_PAUSE = "com.spamfilter.app.action.TOGGLE_PAUSE"

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, StatusWidgetProvider::class.java))
            for (id in ids) update(context, manager, id)
        }

        fun update(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val prefs = Prefs(context)
            val now = System.currentTimeMillis()
            val paused = prefs.pauseUntil > now
            val sched = ScheduledProfile.activeValues(prefs)
            val monitor = sched?.monitorOnly ?: prefs.monitorOnly
            val status = when {
                !prefs.protectionEnabled -> "Disattivato"
                paused -> "In pausa"
                monitor -> "Solo monitoraggio"
                else -> "Protezione attiva"
            }
            val views = RemoteViews(context.packageName, R.layout.widget_status)
            views.setTextViewText(R.id.widget_title, "SpamFilter")
            views.setTextViewText(R.id.widget_status, status)
            views.setTextViewText(
                R.id.widget_action,
                if (paused || !prefs.protectionEnabled) "Riattiva 1 ora" else "Pausa 1 ora"
            )
            val toggle = Intent(context, StatusWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_PAUSE
            }
            val togglePi = PendingIntent.getBroadcast(
                context, widgetId, toggle,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_action, togglePi)
            val open = PendingIntent.getActivity(
                context, 100, Intent(context, com.spamfilter.app.ui.MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_title, open)
            manager.updateAppWidget(widgetId, views)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) StatusWidgetProvider.update(context, appWidgetManager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE_PAUSE) {
            val prefs = Prefs(context)
            val now = System.currentTimeMillis()
            prefs.pauseUntil = if (prefs.pauseUntil > now) 0L else now + 3600_000L
            updateAll(context)
        }
    }
}
