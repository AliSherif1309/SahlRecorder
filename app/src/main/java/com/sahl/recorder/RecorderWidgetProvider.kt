package com.sahl.recorder

import android.Manifest
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.RemoteViews

/**
 * Compact 1-tap Home Screen Record Widget styled in SahlOS emerald/gold.
 * Starts or stops recording immediately without opening the app.
 */
class RecorderWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            updateWidget(context, appWidgetManager, id)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE_RECORD) {
            val state = RecordingService.currentSnapshot.state
            if (state != RecordingService.State.IDLE) {
                RecordingService.stop(context)
            } else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                RecordingService.start(context, SahlUi.qualityPref(context))
            } else {
                context.startActivity(
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            refreshAll(context)
        }
    }

    companion object {
        const val ACTION_TOGGLE_RECORD = "com.sahl.recorder.action.WIDGET_TOGGLE_RECORD"

        fun refreshAll(context: Context) {
            runCatching {
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, RecorderWidgetProvider::class.java))
                for (id in ids) {
                    updateWidget(context, mgr, id)
                }
            }
        }

        private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val localized = SahlUi.localize(context)
            val snap = RecordingService.currentSnapshot
            val isActive = snap.state != RecordingService.State.IDLE
            val statusRes = when (snap.state) {
                RecordingService.State.IDLE -> R.string.widget_tap_record
                RecordingService.State.RECORDING -> R.string.widget_tap_stop
                RecordingService.State.PAUSED -> R.string.status_paused
            }

            val toggleIntent = Intent(context, RecorderWidgetProvider::class.java).setAction(ACTION_TOGGLE_RECORD)
            val togglePi = PendingIntent.getBroadcast(
                context,
                601,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val views = RemoteViews(context.packageName, R.layout.widget_recorder).apply {
                setImageViewResource(R.id.widget_icon, if (isActive) R.drawable.ic_stop else R.drawable.ic_mic)
                setImageViewResource(R.id.widget_dot, if (snap.state == RecordingService.State.RECORDING) R.drawable.dot_recording else R.drawable.dot_paused)
                setViewVisibility(R.id.widget_dot, if (isActive) android.view.View.VISIBLE else android.view.View.GONE)
                setTextViewText(R.id.widget_title, localized.getString(R.string.app_name))
                setTextViewText(R.id.widget_subtitle, localized.getString(statusRes))
                setOnClickPendingIntent(R.id.widget_root, togglePi)
            }
            manager.updateAppWidget(widgetId, views)
        }
    }
}
