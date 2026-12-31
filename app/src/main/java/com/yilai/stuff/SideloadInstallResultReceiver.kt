package com.yilai.stuff

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.widget.Toast

/** Result of a [PackageInstaller] session started by StuffSideloadApkInstaller. */
class SideloadInstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // The system wants its own confirmation screen shown before anything installs.
            val confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { if (confirm != null) context.startActivity(confirm) }
            return
        }
        val text = when (status) {
            PackageInstaller.STATUS_SUCCESS -> "Installed"
            PackageInstaller.STATUS_FAILURE_ABORTED -> "Install cancelled"
            else -> "Install failed: ${message.ifBlank { "code $status" }}"
        }
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }
}
