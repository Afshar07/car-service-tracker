package com.afshar.carservicetracker

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import kotlin.math.roundToLong

@CapacitorPlugin(name = "CarWidget")
class CarWidgetPlugin : Plugin() {
    @PluginMethod
    fun update(call: PluginCall) {
        // JavaScript numbers arrive as Integer or Double. PluginCall.getLong()
        // accepts only an actual Long, so it silently returned the fallback.
        val estimatedMileage = call.getDouble("estimatedMileageKm")?.roundToLong() ?: -1L
        val remainingKm = call.getDouble("remainingKm")?.roundToLong() ?: Long.MIN_VALUE
        val fraction = call.getDouble("remainingFraction")?.takeIf { it.isFinite() && it in 0.0..1.0 }?.toFloat() ?: -1f
        val estimatedServiceDate = call.getString("estimatedServiceDateLabel", "") ?: ""
        val status = call.getString("status", "not-configured") ?: "not-configured"
        val updatedAt = call.getString("updatedAt", "") ?: ""

        val preferences = context.getSharedPreferences(
            CarServiceWidgetProvider.PREFERENCES_NAME,
            android.content.Context.MODE_PRIVATE,
        )

        val persisted = preferences.edit()
            .putLong(CarServiceWidgetProvider.KEY_ESTIMATED_MILEAGE, estimatedMileage)
            .putLong(CarServiceWidgetProvider.KEY_REMAINING_KM, remainingKm)
            .putFloat(CarServiceWidgetProvider.KEY_REMAINING_FRACTION, fraction)
            .putString(CarServiceWidgetProvider.KEY_ESTIMATED_SERVICE_DATE, estimatedServiceDate)
            .putString(CarServiceWidgetProvider.KEY_STATUS, status)
            .putString(CarServiceWidgetProvider.KEY_UPDATED_AT, updatedAt)
            .commit()

        if (!persisted) {
            call.reject("Could not persist widget state")
            return
        }

        CarServiceWidgetProvider.updateAll(context)
        call.resolve(
            JSObject()
                .put("estimatedMileageKm", estimatedMileage)
                .put("remainingKm", remainingKm)
                .put("status", status)
                .put("updatedAt", updatedAt),
        )
    }

    @PluginMethod
    fun getStatus(call: PluginCall) {
        val manager = AppWidgetManager.getInstance(context)
        val provider = ComponentName(context, CarServiceWidgetProvider::class.java)
        val overviewCount = manager.getAppWidgetIds(provider).size
        val compactCount = manager.getAppWidgetIds(ComponentName(context, CompactServiceWidgetProvider::class.java)).size
        val widgetCount = overviewCount + compactCount

        call.resolve(
            JSObject()
                .put("isAdded", widgetCount > 0)
                .put("widgetCount", widgetCount)
                .put("overviewCount", overviewCount)
                .put("compactCount", compactCount),
        )
    }

    @PluginMethod
    fun requestPin(call: PluginCall) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            call.resolve(JSObject().put("supported", false).put("requested", false))
            return
        }

        val manager = AppWidgetManager.getInstance(context)
        val providerClass = if (call.getString("variant") == "compact") {
            CompactServiceWidgetProvider::class.java
        } else {
            CarServiceWidgetProvider::class.java
        }
        val provider = ComponentName(context, providerClass)
        if (!manager.isRequestPinAppWidgetSupported) {
            call.resolve(JSObject().put("supported", false).put("requested", false))
            return
        }

        val callbackIntent = Intent(context, providerClass).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
        }
        val callback = PendingIntent.getBroadcast(
            context,
            0,
            callbackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val requested = manager.requestPinAppWidget(provider, null, callback)
        call.resolve(JSObject().put("supported", true).put("requested", requested))
    }
}
