package dev.popcat19.thorutil.trackpad

import dev.popcat19.thorutil.ThemePalette
import android.app.Activity
import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import dev.popcat19.thorutil.R
import dev.popcat19.thorutil.ayn.AynActions

// Purpose: Capture the top display with Android consent for the Absolute aim preview.
class TrackpadMirrorConsent : ComponentActivity() {
    private val consent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            runCatching { startForegroundService(Intent(this, TrackpadMirrorService::class.java).putExtra(CONSENT, data)) }
                .onFailure { TrackpadSession.reportError(this, "Could not start the Absolute aim mirror.") }
        } else {
            TrackpadSession.reportError(this, "Screen capture permission was declined.")
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        val manager = getSystemService(MediaProjectionManager::class.java)
        val request = if (Build.VERSION.SDK_INT >= 34) {
            manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            manager.createScreenCaptureIntent()
        }
        request.putExtra(ActivityResultContracts.StartActivityForResult.EXTRA_ACTIVITY_OPTIONS_BUNDLE, topDisplayOptions())
        consent.launch(request)
    }

    companion object {
        internal const val CONSENT = "projection_consent"
    }
}

class TrackpadMirrorService : Service() {
    private var mirror: TrackpadMirror? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (mirror != null) return START_NOT_STICKY
        val data = intent?.getParcelableExtra(TrackpadMirrorConsent.CONSENT, Intent::class.java)
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val channel = "trackpad-mirror"
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, getString(R.string.trackpad_mirror_title), NotificationManager.IMPORTANCE_LOW),
        )
        startForeground(
            4108,
            Notification.Builder(this, channel)
                .setSmallIcon(R.drawable.ic_mouse)
                .setContentTitle(getString(R.string.trackpad_mirror_title))
                .setContentText(getString(R.string.trackpad_mirror_active))
                .setOngoing(true)
                .build(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
        )
        runCatching {
            val projection = checkNotNull(getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(Activity.RESULT_OK, data))
            val capture = TrackpadMirror(projection, ::stopSelf)
            mirror = capture
            TrackpadSession.startMirrored(this, ThemePalette.resolve(this), capture)
        }.onFailure {
            TrackpadSession.reportError(this, "Could not start the Absolute aim mirror.")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        mirror?.serviceStopped()
        mirror = null
        super.onDestroy()
    }
}

internal class TrackpadMirror(private val projection: MediaProjection, private val stopService: () -> Unit) {
    private var closed = false
    private var display: VirtualDisplay? = null
    private val callback = object : MediaProjection.Callback() {
        override fun onStop() = serviceStopped()
    }

    init {
        projection.registerCallback(callback, Handler(Looper.getMainLooper()))
    }

    fun attach(surface: Surface, width: Int, height: Int, densityDpi: Int) {
        check(!closed)
        val current = display
        if (current != null) {
            current.surface = surface
        } else {
            display = checkNotNull(projection.createVirtualDisplay(
                "ThorUtil Absolute aim", width, height, densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, null,
            ))
        }
    }

    fun detach() {
        display?.surface = null
    }

    fun close() {
        if (closed) return
        closed = true
        display?.release()
        display = null
        projection.unregisterCallback(callback)
        projection.stop()
        stopService()
    }

    fun serviceStopped() {
        if (closed) return
        TrackpadSession.mirrorStopped(this)
        close()
    }
}

internal fun requestTrackpadMirror(ctx: Context) {
    runCatching {
        ctx.startActivity(
            Intent(ctx, TrackpadMirrorConsent::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            topDisplayOptions(),
        )
    }.onFailure { TrackpadSession.reportError(ctx, "Could not open Android’s screen capture prompt.") }
}

private fun topDisplayOptions(): Bundle = ActivityOptions.makeBasic().setLaunchDisplayId(AynActions.TOP).toBundle()
