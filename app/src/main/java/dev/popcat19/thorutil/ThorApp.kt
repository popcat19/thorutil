package dev.popcat19.thorutil

import android.app.Application
import android.content.pm.PackageManager
import android.util.Log
import dev.popcat19.thorutil.features.FeatureEvent
import dev.popcat19.thorutil.features.assembly
import rikka.shizuku.Shizuku

// Starts daemons whenever Shizuku becomes usable: at boot once Shizuku's own
// start-on-boot finishes, after a Shizuku restart, or right after permission is granted.
// ShizukuProvider wakes this process when the server comes up.
class ThorApp : Application() {
    private val onBinder = Shizuku.OnBinderReceivedListener { kick("binder") }
    private val onBinderDead = Shizuku.OnBinderDeadListener {
        Priv.onShizukuDead()
        assembly.lifecycle.send(this, FeatureEvent.BinderLost)
    }
    private val onPermission = Shizuku.OnRequestPermissionResultListener { _, result ->
        if (result == PackageManager.PERMISSION_GRANTED) kick("granted")
    }

    override fun onCreate() {
        super.onCreate()
        Prefs.prefs(this)
        dev.popcat19.thorutil.pmd.PmdFieldHost.current = ThorFieldHost
        dev.popcat19.thorutil.diag.DiagLog.init(this)
        Shizuku.addBinderReceivedListenerSticky(onBinder)
        Shizuku.addBinderDeadListener(onBinderDead)
        Shizuku.addRequestPermissionResultListener(onPermission)
        assembly.lifecycle.send(this, FeatureEvent.AppStarted)
    }

    private fun kick(why: String) {
        if (!assembly.daemons.requested(this) && !assembly.lifecycle.privileged(this)) return
        Bg.post {
            if (!Priv.shizukuReady()) {
                Log.i(TAG, "$why: shizuku not ready")
                return@post
            }
            assembly.lifecycle.send(this, FeatureEvent.PrivilegeReady)
            for (worker in assembly.daemons.missing(this, boot = false)) {
                Log.i(TAG, "$why: start ${worker.id} -> ${worker.start(this)}")
            }
        }
    }

    companion object {
        private const val TAG = "ThorUtil/App"
    }
}
