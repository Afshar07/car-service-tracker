package com.afshar.carservicetracker

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews

/** Separate 2×2 widget; shares only the existing private forecast snapshot. */
class CompactServiceWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, buildViews(context)) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle,
    ) {
        appWidgetManager.updateAppWidget(appWidgetId, buildViews(context))
    }

    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, CompactServiceWidgetProvider::class.java)
            if (manager.getAppWidgetIds(component).isNotEmpty()) {
                manager.updateAppWidget(component, buildViews(context))
            }
        }

        private fun buildViews(context: Context): RemoteViews {
            val preferences = context.getSharedPreferences(CarServiceWidgetProvider.PREFERENCES_NAME, Context.MODE_PRIVATE)
            val state = CompactServiceState.from(
                preferences.getLong(CarServiceWidgetProvider.KEY_REMAINING_KM, Long.MIN_VALUE),
                preferences.getString(CarServiceWidgetProvider.KEY_STATUS, "not-configured"),
                preferences.getFloat(CarServiceWidgetProvider.KEY_REMAINING_FRACTION, -1f),
                preferences.getString(CarServiceWidgetProvider.KEY_ESTIMATED_SERVICE_DATE, null),
            )
            val updatedAt = preferences.getString(CarServiceWidgetProvider.KEY_UPDATED_AT, null)

            return RemoteViews(context.packageName, R.layout.compact_service_widget).apply {
                setTextViewText(R.id.compact_amount, state.amount)
                setTextViewText(R.id.compact_caption, state.caption)
                setTextViewText(R.id.compact_detail, state.detail)
                setProgressBar(R.id.compact_dots, CompactServiceState.DOT_COUNT, state.remainingDots ?: 0, false)
                setViewVisibility(R.id.compact_dots, if (state.remainingDots == null) View.INVISIBLE else View.VISIBLE)
                setContentDescription(R.id.compact_dots, state.remainingDots?.let {
                    "Approximate remaining service interval: $it out of 10 segments"
                } ?: "Service interval progress unavailable")
                setContentDescription(android.R.id.background, listOfNotNull(
                    state.amount, state.caption, state.detail,
                    updatedAt?.takeIf { it.isNotBlank() }?.let { "Snapshot updated $it" },
                ).joinToString(". "))
                val openApp = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(
                    context, 1, openApp, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ))
            }
        }

    }
}
