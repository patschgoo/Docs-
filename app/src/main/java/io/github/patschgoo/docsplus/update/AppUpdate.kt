package io.github.patschgoo.docsplus.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.patschgoo.docsplus.BuildConfig
import io.github.patschgoo.docsplus.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/** Updates from GitHub releases, installed through PackageInstaller so Android 12+ needs no confirm tap. */
object AppUpdate {
    data class Release(val version: String, val apkUrl: String, val notes: String)

    private const val WORK = "app-update-check"

    fun currentVersion(): String = BuildConfig.VERSION_NAME

    /** Compares dotted versions like 1.2.10 and 1.10.0. */
    fun isNewer(remote: String, local: String): Boolean {
        val a = remote.trimStart('v', 'V').split('.', '-').map { it.toIntOrNull() ?: 0 }
        val b = local.trimStart('v', 'V').split('.', '-').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        val c = URL("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest").openConnection() as HttpURLConnection
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.connectTimeout = 15000; c.readTimeout = 15000
        try {
            if (c.responseCode != 200) return@withContext null
            val o = JSONObject(c.inputStream.bufferedReader().readText())
            val assets = o.getJSONArray("assets")
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .firstOrNull { it.getString("name").endsWith(".apk") } ?: return@withContext null
            Release(o.getString("tag_name").trimStart('v', 'V'), apk.getString("browser_download_url"), o.optString("body"))
        } finally {
            c.disconnect()
        }
    }

    suspend fun download(context: Context, r: Release): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, "docsplus-${r.version}.apk")
        var url = URL(r.apkUrl)
        var c = url.openConnection() as HttpURLConnection
        // GitHub redirects release downloads to its file host.
        repeat(5) {
            c.instanceFollowRedirects = true
            if (c.responseCode in 300..399) {
                url = URL(c.getHeaderField("Location")); c.disconnect(); c = url.openConnection() as HttpURLConnection
            }
        }
        c.inputStream.use { input -> f.outputStream().use { input.copyTo(it) } }
        c.disconnect()
        f
    }

    fun canInstall(context: Context) = context.packageManager.canRequestPackageInstalls()

    fun askInstallPermission(context: Context) {
        context.startActivity(
            Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("update.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val status = PendingIntent.getBroadcast(
                    context, id,
                    Intent(context, UpdateReceiver::class.java).setAction("${context.packageName}.UPDATE_STATUS"), flags
                )
                session.commit(status.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }

    /** Checks, downloads and installs. Returns a short status for the Settings screen. */
    suspend fun checkAndInstall(context: Context): String {
        val r = runCatching { latest() }.getOrNull() ?: return "Couldn't reach GitHub"
        if (!isNewer(r.version, currentVersion())) return "Docs+ ${currentVersion()} is up to date"
        if (!canInstall(context)) { askInstallPermission(context); return "Allow installs from Docs+, then check again" }
        val apk = download(context, r)
        install(context, apk)
        return "Installing ${r.version}…"
    }

    fun schedule(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) { wm.cancelUniqueWork(WORK); return }
        wm.enqueueUniquePeriodicWork(
            WORK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<UpdateWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
                .setInitialDelay(10, TimeUnit.MINUTES)
                .build()
        )
    }

    fun notify(context: Context, title: String, text: String, intent: Intent?) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("updates", "App updates", NotificationManager.IMPORTANCE_DEFAULT))
        val b = NotificationCompat.Builder(context, "updates")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title).setContentText(text).setAutoCancel(true)
        if (intent != null) b.setContentIntent(PendingIntent.getActivity(context, 7, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        runCatching { nm.notify(7, b.build()) }
    }
}

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val r = runCatching { AppUpdate.latest() }.getOrNull() ?: return Result.success()
        if (!AppUpdate.isNewer(r.version, AppUpdate.currentVersion())) return Result.success()
        if (!AppUpdate.canInstall(applicationContext)) return Result.success()
        return runCatching {
            AppUpdate.install(applicationContext, AppUpdate.download(applicationContext, r))
            Result.success()
        }.getOrElse { Result.retry() }
    }
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // First update after switching, or Android < 12: show Android's confirm box.
                @Suppress("DEPRECATION")
                val confirm = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(confirm)
                } catch (e: Exception) {
                    // In the background Android blocks this: post a notification instead.
                    AppUpdate.notify(context, "Docs+ update ready", "Tap to install", confirm)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            else -> AppUpdate.notify(
                context, "Docs+ update failed",
                intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Unknown error", null
            )
        }
    }
}
