package io.github.kimzam30.nhakobeam.platform

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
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
        val file = File(apkPath)
        check(file.isFile && file.canRead()) { "Installer file is missing." }
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(file.length())
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("nhako-update.apk", 0, file.length()).use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(context, MainActivity::class.java).apply {
                action = "io.github.kimzam30.nhakobeam.UPDATE_RESULT"
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pending = PendingIntent.getActivity(context, sessionId, intent, flags)
            session.commit(pending.intentSender)
        }
    }
}
