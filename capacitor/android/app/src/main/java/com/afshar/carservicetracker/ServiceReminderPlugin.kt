package com.afshar.carservicetracker

import android.Manifest
import android.os.Build
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import com.getcapacitor.annotation.Permission
import com.getcapacitor.annotation.PermissionCallback

@CapacitorPlugin(name = "ServiceReminder", permissions = [
    Permission(alias = "notifications", strings = [Manifest.permission.POST_NOTIFICATIONS])
])
class ServiceReminderPlugin : Plugin() {
    @PluginMethod
    fun getStatus(call: PluginCall) = resolveStatus(call)

    @PluginMethod
    fun setEnabled(call: PluginCall) {
        if (call.getBoolean("enabled", false) != true) {
            ServiceReminders.enable(context, false)
            resolveStatus(call)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissionForAlias("notifications", call, "permissionResult")
        } else permissionResult(call)
    }

    @PermissionCallback
    private fun permissionResult(call: PluginCall) {
        ServiceReminders.enable(context, ServiceReminders.permitted(context))
        resolveStatus(call)
    }

    @PluginMethod
    fun sync(call: PluginCall) {
        ServiceReminders.sync(context, call.getString("cycle") ?: "",
            call.getDouble("soonAt")?.toLong() ?: 0L,
            call.getDouble("dueAt")?.toLong() ?: 0L)
        call.resolve()
    }

    private fun resolveStatus(call: PluginCall) {
        call.resolve(JSObject().put("enabled", ServiceReminders.enabled(context))
            .put("permitted", ServiceReminders.permitted(context)))
    }
}
