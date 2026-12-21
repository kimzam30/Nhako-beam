package io.github.kimzam30.nhakobeam.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import io.github.kimzam30.nhakobeam.NhakoApplication
import io.github.kimzam30.nhakobeam.state.ToastTone

/** The buttons on our notifications: accept or decline a request, pause, resume or cancel a transfer, let a browser in, and unexported PackageInstaller callbacks. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val nhako = context.applicationContext as NhakoApplication
        if (intent.action == UPDATE_RESULT) {
            handleUpdateResult(context, nhako, intent)
            return
        }
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        val app = nhako.app
        if (intent.action == STOP_READY) return nhako.background.stopReceiving()
        if (intent.action == PAUSE_ALWAYS) return nhako.background.pauseAlways()
        when (intent.action) {
            ACCEPT -> {
                nhako.background.markAcceptedFromNotification(id)
                app.accept(id)
                nhako.notifier.cancel(Notifier.requestId(id))
            }
            DECLINE -> {
                app.decline(id)
                nhako.notifier.cancel(Notifier.requestId(id))
            }
            PAUSE -> app.engine.pause(id)
            RESUME -> app.engine.resume(id)
            CANCEL -> app.engine.cancel(id)
            ALLOW_VISITOR, DENY_VISITOR -> {
                app.answerVisitor(id, intent.action == ALLOW_VISITOR)
                nhako.notifier.cancel(Notifier.visitorId(id))
            }
        }
    }

    private fun handleUpdateResult(context: Context, nhako: NhakoApplication, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirm) }.onFailure {
                        nhako.app.toast(it.message ?: "Couldn't open the installer", ToastTone.Danger)
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                nhako.app.toast(msg ?: "Couldn't install the update", ToastTone.Danger)
            }
        }
    }

    companion object {
        const val EXTRA_ID = "id"
        const val UPDATE_RESULT = "io.github.kimzam30.nhakobeam.UPDATE_RESULT"
        const val ACCEPT = "io.github.kimzam30.nhakobeam.ACCEPT"
        const val DECLINE = "io.github.kimzam30.nhakobeam.DECLINE"
        const val PAUSE = "io.github.kimzam30.nhakobeam.PAUSE"
        const val RESUME = "io.github.kimzam30.nhakobeam.RESUME"
        const val CANCEL = "io.github.kimzam30.nhakobeam.CANCEL"
        const val STOP_READY = "io.github.kimzam30.nhakobeam.STOP_READY"
        const val PAUSE_ALWAYS = "io.github.kimzam30.nhakobeam.PAUSE_ALWAYS"
        const val ALLOW_VISITOR = "io.github.kimzam30.nhakobeam.ALLOW_VISITOR"
        const val DENY_VISITOR = "io.github.kimzam30.nhakobeam.DENY_VISITOR"
    }
}
