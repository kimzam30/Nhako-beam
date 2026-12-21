package io.github.kimzam30.nhakobeam.platform

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import io.github.kimzam30.nhakobeam.BuildConfig
import io.github.kimzam30.nhakobeam.MainActivity
import java.io.File

/**
 * Installs a verified APK update via Android's [PackageInstaller] session, showing the system
 * install prompt. Always disabled in store builds ([BuildConfig.FROM_STORE]).
 */
object UpdateInstaller {
    fun install(context: Context, apkPath: String): Result<Unit> = runCatching {
        check(!BuildConfig.FROM_STORE) { "Updates are managed by your store." }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val perm = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(perm) }
            error("Allow Beam to install updates in Settings, then tap Install again.")
        }
        val file = File(apkPath)
        check(file.isFile && file.canRead()) { "Installer file is missing." }
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(file.length())
        }
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                session.openWrite("nhako-update.apk", 0, file.length()).use { out ->
                    file.inputStream().use { input -> input.copyTo(out) }
                    session.fsync(out)
                }
                val intent = Intent(context, ActionReceiver::class.java).apply {
                    action = ActionReceiver.UPDATE_RESULT
                }
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pending = PendingIntent.getBroadcast(context, sessionId, intent, flags)
                session.commit(pending.intentSender)
            }
        } catch (t: Throwable) {
            runCatching { installer.abandonSession(sessionId) }
            throw t
        }
    }
}
