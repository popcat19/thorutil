package dev.popcat19.thorutil

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import dev.popcat19.thorutil.features.FeatureEvent
import dev.popcat19.thorutil.features.assembly

// Daemon start is handled by ThorApp once Shizuku is up. This receiver covers:
// 1. Boot with root but no Shizuku: start daemons via su.
// 2. Shizuku started after ThorUtil and sent no binder: restart the app so Shizuku sees it start.
// 3. Boot autolaunch & battery whitelisting for managed background apps.
// 4. App upgrade notification for unseen preference changelog entries.
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        KeeperService.sync(context)
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            assembly.lifecycle.send(context, FeatureEvent.PackageReplaced)
            return
        }
        val hasBoot = assembly.lifecycle.boot(context)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED &&
            (assembly.daemons.requested(context) || hasBoot)
        ) {
            val pending = goAsync()
            Thread {
                try {
                    val shizuku = shizukuInstalled(context) && waitForShizuku()
                    if (!shizuku) {
                        val missing = assembly.daemons.missing(context, boot = true)
                        if (missing.isNotEmpty()) {
                            if (Priv.rootReady()) {
                                missing.forEach { it.start(context) }
                            } else if (shizukuInstalled(context)) {
                                Log.i(TAG, "no shizuku binder after boot, restarting process")
                                android.os.Process.killProcess(android.os.Process.myPid())
                            }
                        }
                    }
                    if (hasBoot && (shizuku || Priv.rootReady())) assembly.lifecycle.send(context, FeatureEvent.Boot)
                } finally {
                    pending.finish()
                }
            }.start()
        }
    }

    private fun shizukuInstalled(ctx: Context) = try {
        ctx.packageManager.getPackageInfo(SHIZUKU, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun waitForShizuku(): Boolean {
        repeat(10) {
            if (Priv.shizukuReady()) return true
            Thread.sleep(3000)
        }
        return false
    }

    companion object {
        private const val TAG = "ThorUtil/Boot"
        private const val SHIZUKU = "moe.shizuku.privileged.api"
    }
}
