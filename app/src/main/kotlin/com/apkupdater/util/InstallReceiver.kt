package com.apkupdater.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.app.NotificationManagerCompat
import com.apkupdater.R
import com.apkupdater.data.ui.AppInstallStatus
import com.apkupdater.prefs.Prefs
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Receives PackageInstaller session results.
 *
 * This is a BroadcastReceiver (not an Activity) on purpose: results can arrive
 * while the app is in the background, and Android 10+ blocks background Activity
 * launches — the old Activity-based delivery lost the result there, leaving
 * installs stuck at 100%. A receiver always gets the result. If user
 * confirmation is required while the app is not visible, we post a notification
 * instead of trying to open the dialog from the background.
 */
class InstallReceiver : BroadcastReceiver(), KoinComponent {

    companion object {
        const val DISMISS_ACTION = "com.apkupdater.action.DISMISS_NOTIFICATION"
        const val EXTRA_NOTIFICATION_ID = "notificationId"
    }

    private val installLog: InstallLog by inject()
    private val notification: UpdatesNotification by inject()
    private val stringer: Stringer by inject()
    private val prefs: Prefs by inject()

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == DISMISS_ACTION) {
            val nid = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
            if (nid != -1) NotificationManagerCompat.from(context).cancel(nid)
            return
        }
        val id = intent.getAppId() ?: 0
        when (intent.extras?.getInt(PackageInstaller.EXTRA_STATUS)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = intent.getIntentExtra()
                if (confirm == null) {
                    // Used to `return` silently, leaving the card stuck on "installing" forever
                    // with no dialog and no error — report it instead.
                    AppJournal.add("InstallReceiver", "No confirmation intent in PENDING_USER_ACTION for #$id")
                    installLog.emitStatus(AppInstallStatus(false, id, reason = stringer.get(R.string.install_error_unknown)))
                    return
                }
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                AppJournal.add("InstallReceiver", "Confirmation asked for #$id: visible=${AppVisibility.foreground}, in front=${AppVisibility.resumed}" +
                    if (AppVisibility.foreground) " -> dialog" else " -> notification")
                if (AppVisibility.foreground) {
                    runCatching { context.startActivity(confirm) }
                        .onSuccess {
                            // Visible but not in front (build 185): an overlay, split screen, or
                            // the moment after Home before onStop arrives. Android may refuse the
                            // launch in that last case without an exception, which would leave
                            // the card on Cancel and the commit lock held — so the notification
                            // goes up too. The result cancels it either way. Not remembered for
                            // onResume: that would open the dialog a second time.
                            if (!AppVisibility.resumed) notification.showConfirmInstallNotification(confirm, id)
                        }
                        .onFailure {
                            AppJournal.add("InstallReceiver", "Dialog for #$id could not be opened (${it.javaClass.simpleName}) -> notification")
                            installLog.rememberConfirm(id, confirm)
                            notification.showConfirmInstallNotification(confirm, id)
                        }
                } else {
                    // Keep it as well as posting it. The notification is silently dropped when
                    // notifications are not permitted, and losing the confirmation strands the
                    // install AND the commit lock — see InstallLog.pendingConfirm.
                    installLog.rememberConfirm(id, confirm)
                    notification.showConfirmInstallNotification(confirm, id)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                AppJournal.add("InstallReceiver", "Installed #$id ${intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME).orEmpty()}")
                installLog.forgetConfirm(id)
                notification.cancelFailureFor(appLabel(context, intent))
                notification.cancelConfirmInstallNotification(id)
                installLog.emitStatus(AppInstallStatus(true, id))
                // If the app isn't in front, post a "installed — Open?" notification,
                // unless the user turned install notifications off in Settings.
                if (!AppVisibility.foreground && prefs.notifyOnInstall.get()) {
                    val pkg = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME)
                    if (!pkg.isNullOrBlank()) {
                        notification.showInstallSuccessNotification(pkg, appLabel(context, intent), id)
                    }
                }
            }
            else -> {
                val status = intent.extras?.getInt(PackageInstaller.EXTRA_STATUS) ?: -1
                val rawMessage = intent.extras?.getString(PackageInstaller.EXTRA_STATUS_MESSAGE)
                val errorResId = installErrorResId(status, rawMessage)
                val reason = stringer.get(errorResId)
                installLog.forgetConfirm(id)
                notification.cancelConfirmInstallNotification(id)
                installLog.emitStatus(
                    AppInstallStatus(
                        success = false,
                        id = id,
                        reason = reason,
                        isSignatureConflict = errorResId == R.string.install_error_signature
                    )
                )
                // Posted from HERE, not from the ViewModel collector that receives the status
                // above. That collector runs in viewModelScope and is cancelled the moment the
                // Activity is destroyed — precisely the case a notification exists for. This
                // receiver is process-scoped and always runs.
                // Only with a name to put in it: an empty title would read as a bug. The
                // system omits the package on some refusals, and the receiver has no other
                // way to learn it — the in-app message still covers that case.
                val label = appLabel(context, intent)
                if (!AppVisibility.foreground && label.isNotBlank()) {
                    notification.showInstallFailureNotification(label, reason, id)
                }
                AppJournal.add("InstallReceiver", "Install #$id failed (status $status): $rawMessage")
            }
        }
    }

    /** The app's own name where the system told us the package, its package name otherwise. */
    private fun appLabel(context: Context, intent: Intent): String {
        val pkg = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME)
        if (pkg.isNullOrBlank()) return ""
        return runCatching {
            context.packageManager.getApplicationLabel(
                context.packageManager.getApplicationInfo(pkg, 0)
            ).toString()
        }.getOrDefault(pkg)
    }

    private fun installErrorResId(status: Int, rawMessage: String?): Int {
        // The raw message carries the most specific INSTALL_FAILED_* code when
        // present, so scan it first, then fall back to the numeric status.
        val fromRaw = rawMessage?.let { installErrorResId(it) }
        return when {
            fromRaw != null && fromRaw != R.string.install_error_unknown -> fromRaw
            status == PackageInstaller.STATUS_FAILURE_ABORTED -> R.string.install_error_aborted
            status == PackageInstaller.STATUS_FAILURE_BLOCKED -> R.string.install_error_blocked
            status == PackageInstaller.STATUS_FAILURE_CONFLICT -> R.string.install_error_signature
            status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> R.string.install_error_incompatible
            status == PackageInstaller.STATUS_FAILURE_INVALID -> R.string.install_error_invalid
            status == PackageInstaller.STATUS_FAILURE_STORAGE -> R.string.install_error_storage
            else -> R.string.install_error_unknown
        }
    }

}
