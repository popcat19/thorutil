package dev.popcat19.thorutil.audio

import android.media.AudioAttributes
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.util.Log
import dev.popcat19.thorutil.Priv
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper

data class PlayerEntry(
    val piid: Int,
    val deviceId: Int,
    val playerType: Int,
    val clientUid: Int,
    val clientPid: Int,
    val state: Int,
    val usage: Int,
    val sessionId: Int,
    val iPlayer: IBinder?,
) {
    val isStarted: Boolean get() = state == STATE_STARTED
    val isReleased: Boolean get() = state == STATE_RELEASED

    companion object {
        const val STATE_RELEASED = 0
        const val STATE_IDLE = 1
        const val STATE_STARTED = 2
        const val STATE_PAUSED = 3
        const val STATE_STOPPED = 4
    }
}

// Direct Binder IPC to IAudioService and per-player IPlayer via Shizuku (shell holds MODIFY_AUDIO_ROUTING).
// Parses AudioPlaybackConfiguration directly from the Parcel to avoid hidden-API reflection restrictions.
object AppVolumeBinder {
    private const val TAG = "ThorUtil/AppVolBinder"
    private const val AUDIO_DESC = "android.media.IAudioService"
    private const val PLAYER_DESC = "android.media.IPlayer"
    private const val DISPATCHER_DESC = "android.media.IPlaybackConfigDispatcher"

    // Verified against Android 13 (SDK 33) framework.jar on AYN Thor.
    private const val TX_REGISTER_PLAYBACK_CALLBACK = 99
    private const val TX_UNREGISTER_PLAYBACK_CALLBACK = 100
    private const val TX_GET_ACTIVE_PLAYBACK_CONFIGS = 101
    private const val TX_SET_MULTI_AUDIO_FOCUS = 128
    private const val TX_PLAYER_SET_VOLUME = 4
    private const val TX_DISPATCH_PLAYBACK_CHANGE = 1

    private val lock = Any()
    private var cachedAudio: Pair<IBinder, String>? = null

    fun invalidate() = synchronized(lock) {
        cachedAudio = null
    }

    fun canUseShizuku(): Boolean = Priv.shizukuReady()

    private fun audioService(): Pair<IBinder, String>? = synchronized(lock) {
        if (!Priv.shizukuReady()) {
            cachedAudio = null
            return null
        }
        cachedAudio?.let { if (it.first.isBinderAlive) return it else cachedAudio = null }
        return try {
            val raw = SystemServiceHelper.getSystemService("audio") ?: return null
            val desc = raw.interfaceDescriptor ?: AUDIO_DESC
            (ShizukuBinderWrapper(raw) to desc).also { cachedAudio = it }
        } catch (e: Throwable) {
            Log.w(TAG, "shizuku audio binder unavailable", e)
            cachedAudio = null
            null
        }
    }

    fun getActivePlaybacks(): List<PlayerEntry>? {
        val (binder, desc) = audioService() ?: return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(desc)
            if (!binder.transact(TX_GET_ACTIVE_PLAYBACK_CONFIGS, data, reply, 0)) {
                invalidate()
                return null
            }
            reply.readException()
            readPlayerList(reply)
        } catch (e: Throwable) {
            Log.w(TAG, "getActivePlaybackConfigurations failed", e)
            invalidate()
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun createDispatcher(onConfigs: (List<PlayerEntry>, Boolean) -> Unit): Binder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == TX_DISPATCH_PLAYBACK_CHANGE) {
                data.enforceInterface(DISPATCHER_DESC)
                val list = runCatching { readPlayerList(data) }.getOrElse { e ->
                    Log.w(TAG, "parse playback callback failed", e)
                    emptyList()
                }
                val flush = runCatching { data.readBoolean() }.getOrDefault(false)
                onConfigs(list, flush)
                return true
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    fun registerPlaybackCallback(dispatcher: IBinder): Boolean {
        val (binder, desc) = audioService() ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(desc)
            data.writeStrongBinder(dispatcher)
            if (!binder.transact(TX_REGISTER_PLAYBACK_CALLBACK, data, reply, 0)) {
                invalidate()
                return false
            }
            reply.readException()
            true
        } catch (e: Throwable) {
            Log.w(TAG, "registerPlaybackCallback failed", e)
            invalidate()
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun unregisterPlaybackCallback(dispatcher: IBinder): Boolean {
        val (binder, desc) = audioService() ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(desc)
            data.writeStrongBinder(dispatcher)
            binder.transact(TX_UNREGISTER_PLAYBACK_CALLBACK, data, reply, IBinder.FLAG_ONEWAY)
        } catch (e: Throwable) {
            Log.w(TAG, "unregisterPlaybackCallback failed", e)
            invalidate()
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun setPlayerVolume(iPlayer: IBinder, gain: Float): Boolean {
        if (!Priv.shizukuReady() || !iPlayer.isBinderAlive) return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            val wrapped = ShizukuBinderWrapper(iPlayer)
            data.writeInterfaceToken(PLAYER_DESC)
            data.writeFloat(gain.coerceIn(0f, 1f))
            wrapped.transact(TX_PLAYER_SET_VOLUME, data, reply, IBinder.FLAG_ONEWAY)
        } catch (e: Throwable) {
            Log.w(TAG, "setPlayerVolume($gain) failed: ${e.message}")
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun setMultiAudioFocus(enabled: Boolean): Boolean {
        val pair = audioService()
        if (pair != null) {
            val (binder, desc) = pair
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            val ok = try {
                data.writeInterfaceToken(desc)
                data.writeBoolean(enabled)
                binder.transact(TX_SET_MULTI_AUDIO_FOCUS, data, reply, IBinder.FLAG_ONEWAY)
            } catch (e: Throwable) {
                Log.w(TAG, "setMultiAudioFocus($enabled) failed", e)
                invalidate()
                false
            } finally {
                data.recycle()
                reply.recycle()
            }
            if (ok) return true
        }
        return Priv.sh("service call audio $TX_SET_MULTI_AUDIO_FOCUS i32 ${if (enabled) 1 else 0}").code == 0
    }

    private fun readPlayerList(p: Parcel): List<PlayerEntry> {
        val count = p.readInt()
        if (count <= 0) return emptyList()
        val out = ArrayList<PlayerEntry>(count.coerceAtMost(256))
        for (i in 0 until count) {
            if (p.readInt() == 0) continue
            val piid = p.readInt()
            val deviceId = p.readInt()
            val playerType = p.readInt()
            val clientUid = p.readInt()
            val clientPid = p.readInt()
            val state = p.readInt()
            val attrs = AudioAttributes.CREATOR.createFromParcel(p)
            val iPlayer = p.readStrongBinder()
            val sessionId = p.readInt()
            out.add(
                PlayerEntry(
                    piid = piid,
                    deviceId = deviceId,
                    playerType = playerType,
                    clientUid = clientUid,
                    clientPid = clientPid,
                    state = state,
                    usage = attrs.usage,
                    sessionId = sessionId,
                    iPlayer = iPlayer,
                ),
            )
        }
        return out
    }
}
