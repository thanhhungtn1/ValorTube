package com.valortube.android.data.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.valortube.android.StreamTubeApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext as? StreamTubeApp ?: return
        val cacheDir = context.cacheDir
        val pending = goAsync()
        app.container.scope.launch(Dispatchers.IO) {
            try {
                if (app.container.settings.current.deleteApkAfterInstall) {
                    val dir = File(cacheDir, "updates")
                    if (dir.exists()) dir.deleteRecursively()
                }
            } finally {
                pending.finish()
            }
        }
    }
}
