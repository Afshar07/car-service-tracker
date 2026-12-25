package com.afshar.carservicetracker

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
                val hasAmount = state.amount != "—"
                setViewVisibility(R.id.compact_amount, if (hasAmount) View.GONE else View.VISIBLE)
                setViewVisibility(R.id.compact_amount_dots, if (hasAmount) View.VISIBLE else View.GONE)
                if (hasAmount) {
                    setImageViewBitmap(R.id.compact_amount_dots, renderAmountMask(state.amount))
                }
                val caption = if (hasAmount) state.caption.removePrefix("km ") else "Service"
                setDotLabel(R.id.compact_caption, R.id.compact_caption_dots, caption)
                setDotLabel(R.id.compact_detail, R.id.compact_detail_dots, state.detail)
                val ringVisibility = if (state.remainingDots == null) View.INVISIBLE else View.VISIBLE
                setViewVisibility(R.id.compact_ring_track, ringVisibility)
                setViewVisibility(R.id.compact_ring_active, ringVisibility)
                // White alpha masks are tinted by the launcher's resource context;
                // theme changes do not bake obsolete colors into the bitmap.
                setImageViewBitmap(R.id.compact_ring_track, renderDotMask(CompactServiceState.DOT_COUNT))
                setImageViewBitmap(R.id.compact_ring_active, renderDotMask(state.remainingDots ?: 0))
                setContentDescription(android.R.id.background, listOfNotNull(
                    state.amount, state.caption, state.detail,
                    state.remainingDots?.let { "Approximately $it of ${CompactServiceState.DOT_COUNT} service interval dots remaining" },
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

        private fun RemoteViews.setDotLabel(textId: Int, imageId: Int, label: String) {
            val dots = ServiceDialTypography.labelLayout(label)
            setTextViewText(textId, label)
            setViewVisibility(textId, if (dots == null) View.VISIBLE else View.GONE)
            setViewVisibility(imageId, if (dots == null) View.GONE else View.VISIBLE)
            if (dots != null) {
                setImageViewBitmap(imageId, renderTypographyMask(dots, ServiceDialTypography.LABEL_HEIGHT))
            }
        }

        private fun renderAmountMask(amount: String): Bitmap =
            renderTypographyMask(ServiceDialTypography.layout(amount), ServiceDialTypography.HEIGHT)

        private fun renderTypographyMask(dots: List<ServiceDialTypography.Dot>, height: Int): Bitmap {
            val bitmap = Bitmap.createBitmap(ServiceDialTypography.WIDTH, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            dots.forEach { dot -> canvas.drawCircle(dot.x, dot.y, dot.radius, paint) }
            return bitmap
        }

        // One square mask geometry for both layers. FIT_CENTER in XML keeps all
        // circles round, even when a launcher allocates a rectangular cell.
        private fun renderDotMask(count: Int): Bitmap {
            val size = 256
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            repeat(count.coerceIn(0, CompactServiceState.DOT_COUNT)) { index ->
                val (x, y) = ServiceDialGeometry.position(index)
                canvas.drawCircle(x * size, y * size, ServiceDialGeometry.DOT_RADIUS * size, paint)
            }
            return bitmap
        }
    }
}
