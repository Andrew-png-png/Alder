package dev.alder

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import org.json.JSONObject
import java.net.URL

/** Updates only from this fork's signed GitHub Releases. */
internal object Updates {
    private const val LATEST = "https://api.github.com/repos/Andrew-png-png/Alder/releases/latest"
    private const val DOWNLOAD_PREFIX = "https://github.com/Andrew-png-png/Alder/releases/download/"
    class Release(val version: String, val apk: String, val buildCode: Long)

    fun mine(c: Context): String = c.packageManager.getPackageInfo(c.packageName, 0).versionName.orEmpty()

    private const val AUTO_EVERY_MS = 60 * 60 * 1000L

    /**
     * A cold start checks at most once an hour and hands a newer signed release to [onFound] on the main thread. The
     * caller decides how to install it; Settings › About still checks on demand.
     */
    fun auto(c: Context, onFound: (Release) -> Unit) {
        val prefs = c.getSharedPreferences("updates", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("checked", 0L) < AUTO_EVERY_MS) return
        prefs.edit().putLong("checked", now).apply()
        Thread {
            val release = latest(c)?.takeIf { it.buildCode > installedCode(c) } ?: return@Thread
            android.os.Handler(android.os.Looper.getMainLooper()).post { onFound(release) }
        }.apply { isDaemon = true; name = "update-check" }.start()
    }

    fun installedCode(c: Context): Long {
        val info = c.packageManager.getPackageInfo(c.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) return info.longVersionCode
        @Suppress("DEPRECATION")
        return info.versionCode.toLong()
    }

    /** Latest release or null. Run off the main thread. */
    fun latest(c: Context): Release? = runCatching {
        val connection = URL(LATEST).openConnection() as java.net.HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "Lobby-AndroidTV")
        val json = connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
        connection.disconnect()
        val tag = json.getString("tag_name")
        val buildCode = Regex("-build-(\\d+)$").find(tag)?.groupValues?.get(1)?.toLongOrNull() ?: return null
        val assets = json.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name") == "app-release.apk" }?.optString("browser_download_url")
            ?: return null
        Release(tag.removePrefix("v"), apk, buildCode)
    }.onFailure { android.util.Log.w("Alder", "update check failed: $it") }.getOrNull()

    fun canInstall(c: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 26) c.packageManager.canRequestPackageInstalls()
        else true

    fun askToInstall(c: Context): Boolean = try {
        if (Build.VERSION.SDK_INT >= 26) {
            c.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                android.net.Uri.parse("package:${c.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else {
            c.startActivity(Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        true
    } catch (e: RuntimeException) {
        android.util.Log.w("Alder", "no install permission page: $e")
        false
    }

    /** Streams the signed APK into Android's package installer. Run off the main thread. */
    fun install(c: Context, release: Release) {
        if (!release.apk.startsWith(DOWNLOAD_PREFIX)) throw java.io.IOException("Unexpected update download URL")
        val installer = c.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(c.packageName)
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            try {
                val connection = URL(release.apk).openConnection() as java.net.HttpURLConnection
                connection.connectTimeout = 15_000
                connection.readTimeout = 30_000
                connection.setRequestProperty("User-Agent", "Lobby-AndroidTV")
                if (connection.responseCode !in 200..299) throw java.io.IOException("HTTP ${connection.responseCode}")
                val expected = if (Build.VERSION.SDK_INT >= 24) connection.contentLengthLong else connection.contentLength.toLong()
                val written = connection.inputStream.use { input ->
                    session.openWrite("Lobby.apk", 0, -1).use { out -> input.copyTo(out).also { session.fsync(out) } }
                }
                connection.disconnect()
                if (expected > 0 && written != expected) throw java.io.IOException("Incomplete APK download")
            } catch (e: Exception) {
                session.abandon()
                throw e
            }
            val done = PendingIntent.getBroadcast(c, 0, Intent(c, Status::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            session.commit(done.intentSender)
        }
    }

    class Status : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let {
                        c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
                else -> {
                    android.util.Log.w("Alder", "update install failed: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                    Toast.makeText(c, "Couldn't install the update", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}

internal object AppVersion {
    fun name(c: Context): String = Updates.mine(c)
}
