package com.helone.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.helone.R
import com.helone.core.HeloneServiceActions
import com.helone.core.HeloneStateStore
import com.helone.service.VoiceAgentForegroundService

/**
 * 4x1 wide translucent home screen bar widget for Helone's [VoiceAgentForegroundService].
 */
class HeloneWideWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val isRunning = HeloneStateStore.uiState.value.isServiceRunning
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId, isRunning)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE_RIDE) {
            val isRunning = HeloneStateStore.uiState.value.isServiceRunning
            val serviceIntent = Intent(context, VoiceAgentForegroundService::class.java).apply {
                action = if (isRunning) {
                    HeloneServiceActions.ACTION_STOP_RIDE
                } else {
                    HeloneServiceActions.ACTION_START_RIDE
                }
            }
            if (isRunning) {
                context.startService(serviceIntent)
            } else {
                ContextCompat.startForegroundService(context, serviceIntent)
            }

            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, HeloneWideWidget::class.java))
            val nextState = !isRunning
            for (id in ids) {
                updateAppWidget(context, manager, id, nextState)
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE_RIDE = "com.helone.widget.ACTION_TOGGLE_RIDE_WIDE"

        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            isRunning: Boolean
        ) {
            val toggleIntent = Intent(context, HeloneWideWidget::class.java).apply {
                action = ACTION_TOGGLE_RIDE
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                1,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val uiState = HeloneStateStore.uiState.value
            val accentColor = HeloneWidgetUtils.accentColorInt(context)
            val listenPendingIntent = HeloneWidgetUtils.createListenPendingIntent(context, 101)

            val views = RemoteViews(context.packageName, R.layout.widget_helone_wide).apply {
                setTextViewText(R.id.widget_title, "Helone")
                setTextViewText(
                    R.id.widget_status,
                    HeloneWidgetUtils.formatStatusText(uiState, isRunning)
                )
                setTextViewText(R.id.widget_action, if (isRunning) "Stop" else "Start")
                setTextViewText(R.id.widget_listen, "Listen")
                HeloneWidgetUtils.applyAccentTint(
                    views = this,
                    accentColor = accentColor,
                    isRunning = isRunning,
                    statusViewId = R.id.widget_status,
                    actionViewId = R.id.widget_action,
                    listenViewId = R.id.widget_listen
                )
                setOnClickPendingIntent(R.id.widget_root, pendingIntent)
                setOnClickPendingIntent(R.id.widget_action, pendingIntent)
                setOnClickPendingIntent(R.id.widget_listen, listenPendingIntent)
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
