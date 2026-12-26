package dev.popcat19.thorutil.settings_actions

import android.os.Handler
import android.os.Looper
import dev.popcat19.thorutil.Bg

// Purpose: Run a setting's slow work in order, then report back on the main thread.
internal object Effects {
    private val main by lazy { Handler(Looper.getMainLooper()) }

    fun run(done: (() -> Unit)? = null, work: () -> Unit) = Bg.post {
        work()
        if (done != null) main.post { done() }
    }
}
