package com.taxperia.ucparmakss.touch

import android.content.Context
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Parcelable
import kotlin.system.exitProcess

/**
 * Shizuku tarafından shell (ADB) yetkisiyle ayrı bir süreçte başlatılan servis.
 * Dokunmatik ekranı yalnızca okur; dokunuşları engellemez veya değiştirmez.
 */
class TouchUserService() : Binder() {

    @Suppress("unused", "UNUSED_PARAMETER")
    constructor(context: Context) : this()

    @Volatile
    private var callback: IBinder? = null

    @Volatile
    private var lastStatus: String = ""

    private val detector = ThreeFingerDetector(
        onFire = { send(TouchProtocol.CB_GESTURE, null) },
        onStatus = { status(it) },
    )
    private var reader: TouchReader? = null

    private fun status(text: String) {
        lastStatus = text
        send(TouchProtocol.CB_STATUS, text)
    }

    private fun send(code: Int, text: String?) {
        val cb = callback ?: return
        val data = Parcel.obtain()
        try {
            data.writeInterfaceToken(TouchProtocol.CB_DESCRIPTOR)
            data.writeString(text)
            cb.transact(code, data, null, IBinder.FLAG_ONEWAY)
        } catch (_: Exception) {
            // Uygulama kapandıysa sorun değil; Shizuku bu süreci de kapatır.
        } finally {
            data.recycle()
        }
    }

    @Synchronized
    private fun ensureReader() {
        if (reader == null) {
            reader = TouchReader(detector) { status(it) }.also { it.start() }
        }
    }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        when (code) {
            TouchProtocol.TX_SHIZUKU_DESTROY -> {
                reader?.stop()
                exitProcess(0)
            }
            TouchProtocol.TX_CONFIGURE -> {
                data.enforceInterface(TouchProtocol.DESCRIPTOR)
                detector.config = DetectorConfig.readFrom(data)
                ensureReader()
                reply?.writeNoException()
                return true
            }
            TouchProtocol.TX_SET_CALLBACK -> {
                data.enforceInterface(TouchProtocol.DESCRIPTOR)
                callback = data.readStrongBinder()
                reply?.writeNoException()
                ensureReader()
                if (lastStatus.isNotEmpty()) send(TouchProtocol.CB_STATUS, lastStatus)
                return true
            }
            TouchProtocol.TX_CAPTURE -> {
                data.enforceInterface(TouchProtocol.DESCRIPTOR)
                val png = data.readInt() != 0
                val pfd = Shell.capture(png)
                if (reply != null) {
                    reply.writeNoException()
                    reply.writeInt(1)
                    pfd.writeToParcel(reply, Parcelable.PARCELABLE_WRITE_RETURN_VALUE)
                } else {
                    pfd.close()
                }
                return true
            }
            TouchProtocol.TX_FOREGROUND -> {
                data.enforceInterface(TouchProtocol.DESCRIPTOR)
                val pkg = try { Shell.foregroundPackage() } catch (_: Exception) { null }
                reply?.writeNoException()
                reply?.writeString(pkg)
                return true
            }
            TouchProtocol.TX_SHELL -> {
                data.enforceInterface(TouchProtocol.DESCRIPTOR)
                val cmd = data.readString() ?: ""
                val result = try { Shell.run(cmd) } catch (_: Exception) { -1 }
                reply?.writeNoException()
                reply?.writeInt(result)
                return true
            }
        }
        return super.onTransact(code, data, reply, flags)
    }
}
