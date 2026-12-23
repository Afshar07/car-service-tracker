package com.afshar.carservicetracker

import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@CapacitorPlugin(name = "AppUpdate")
class AppUpdatePlugin : Plugin() {
    private val worker = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean(false)
    private data class Release(val tag: String, val size: Long)
    private data class Progress(val bytes: Long = 0, val total: Long = 0)
    @Volatile private var selected: Release? = null
    @Volatile private var ready: File? = null
    @Volatile private var progress = Progress()
    private val repository = "Afshar07/car-service-tracker"
    private val maxApkSize = 250L * 1024 * 1024

    private fun connect(url: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        connection.setRequestProperty("User-Agent", "CarServiceTracker-Android")
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        if (connection.responseCode != 200) {
            val status = connection.responseCode
            connection.disconnect()
            error("GitHub returned HTTP $status. Please retry.")
        }
        // Redirected release assets are still HTTPS and will be checked against the APK signature.
        if (connection.url.protocol != "https") {
            connection.disconnect()
            error("Insecure download redirect.")
        }
        return connection
    }

    private fun readText(url: String, limit: Int): String {
        val connection = connect(url)
        try {
            return connection.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    check(!Thread.currentThread().isInterrupted) { "Update canceled." }
                    val count = input.read(buffer)
                    if (count < 0) break
                    check(out.size() + count <= limit) { "Update response too large." }
                    out.write(buffer, 0, count)
                }
                out.toString("UTF-8")
            }
        } finally { connection.disconnect() }
    }

    private fun apkName(tag: String) = "car-service-tracker-$tag.apk"
    private fun assetUrl(release: Release, name: String) =
        "https://github.com/$repository/releases/download/${release.tag}/$name"

    override fun handleOnDestroy() {
        worker.shutdownNow()
        super.handleOnDestroy()
    }

    @PluginMethod
    fun check(call: PluginCall) {
        if (!busy.compareAndSet(false, true)) { call.reject("An update operation is already running."); return }
        worker.execute {
            try {
                selected = null
                ready?.delete()
                ready = null
                val installed = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: error("No installed version.")
                val json = JSONObject(readText("https://api.github.com/repos/$repository/releases/latest", 1024 * 1024))
                val tag = json.getString("tag_name")
                val result = JSObject().put("installedVersion", installed)
                if (json.optBoolean("draft") || json.optBoolean("prerelease") || !AppUpdateChecks.isNewer(tag, installed)) {
                    result.put("status", "current")
                } else {
                    val assets = json.getJSONArray("assets")
                    val name = apkName(tag)
                    val entries = (0 until assets.length()).map { assets.getJSONObject(it) }
                    val apk = entries.firstOrNull { it.optString("name") == name && it.optString("state") == "uploaded" }
                    val checksum = entries.any { it.optString("name") == "$name.sha256" && it.optString("state") == "uploaded" }
                    val size = apk?.optLong("size") ?: 0
                    result.put("version", tag.removePrefix("v"))
                    result.put("notes", json.optString("body").take(15000))
                    if (size in 1..maxApkSize && checksum) {
                        selected = Release(tag, size)
                        result.put("status", "available").put("size", size)
                    } else {
                        result.put("status", "pending")
                    }
                }
                call.resolve(result)
            } catch (error: Exception) {
                call.reject(error.message ?: "Could not check for updates.", error)
            } finally { busy.set(false) }
        }
    }

    @Suppress("DEPRECATION")
    private fun signingFlags(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
        PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    @Suppress("DEPRECATION")
    private fun signatures(info: PackageInfo): Set<String> =
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.signingInfo?.apkContentsSigners else info.signatures)
            ?.map { it.toCharsString() }?.toSet().orEmpty()

    @Suppress("DEPRECATION")
    private fun versionCode(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()

    private fun verifyPackage(file: File, release: Release) {
        val manager = context.packageManager
        val installed = manager.getPackageInfo(context.packageName, signingFlags())
        val candidate = manager.getPackageArchiveInfo(file.absolutePath, signingFlags()) ?: error("Invalid APK.")
        val actualSigners = signatures(installed)
        check(candidate.packageName == installed.packageName && actualSigners.isNotEmpty()
            && signatures(candidate) == actualSigners && versionCode(candidate) > versionCode(installed)
            && candidate.versionName?.let { AppUpdateChecks.version(it) == AppUpdateChecks.version(release.tag) } == true) {
            "The update does not match the installed app's identity, version or signing key."
        }
    }

    @PluginMethod
    fun getProgress(call: PluginCall) {
        val snapshot = progress
        call.resolve(JSObject().put("bytes", snapshot.bytes).put("total", snapshot.total))
    }

    @PluginMethod
    fun download(call: PluginCall) {
        val release = selected ?: run { call.reject("Check for updates first."); return }
        if (!busy.compareAndSet(false, true)) { call.reject("An update operation is already running."); return }
        progress = Progress(0, release.size)
        worker.execute {
            var partial: File? = null
            try {
                ready?.delete()
                ready = null
                val name = apkName(release.tag)
                val checksum = AppUpdateChecks.parseChecksum(
                    readText(assetUrl(release, "$name.sha256"), 4096), name
                )
                val directory = File(context.cacheDir, "app-updates").apply { mkdirs() }
                val file = File(directory, "$name.part")
                partial = file
                val digest = MessageDigest.getInstance("SHA-256")
                val connection = connect(assetUrl(release, name))
                try {
                    connection.inputStream.use { input ->
                        file.outputStream().use { output ->
                            val buffer = ByteArray(65536)
                            var bytes = 0L
                            while (true) {
                                check(!Thread.currentThread().isInterrupted) { "Update canceled." }
                                val count = input.read(buffer)
                                if (count < 0) break
                                bytes += count
                                check(bytes <= release.size && bytes <= maxApkSize) { "Unexpected APK size." }
                                output.write(buffer, 0, count)
                                digest.update(buffer, 0, count)
                                progress = Progress(bytes, release.size)
                            }
                            check(bytes == release.size) { "Incomplete download." }
                        }
                    }
                } finally { connection.disconnect() }
                val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                check(actual.equals(checksum, ignoreCase = true)) { "Update checksum mismatch." }
                val apk = File(directory, name)
                apk.delete()
                check(file.renameTo(apk)) { "Could not finalize download." }
                partial = apk
                verifyPackage(apk, release)
                ready = apk
                partial = null
                call.resolve()
            } catch (error: Exception) {
                partial?.delete()
                call.reject(error.message ?: "Update download failed.", error)
            } finally { busy.set(false) }
        }
    }

    @PluginMethod
    fun install(call: PluginCall) {
        val apk = ready ?: run { call.reject("Download and verify the update first."); return }
        val release = selected ?: run { call.reject("Check for updates first."); return }
        try {
            verifyPackage(apk, release)
            activity.runOnUiThread {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                        activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                        call.resolve(JSObject().put("status", "permission"))
                    } else {
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
                        activity.startActivity(Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "application/vnd.android.package-archive")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        })
                        call.resolve(JSObject().put("status", "installer"))
                    }
                } catch (error: Exception) { call.reject("Could not open the system installer.", error) }
            }
        } catch (error: Exception) { call.reject(error.message ?: "Update verification failed.", error) }
    }
}
