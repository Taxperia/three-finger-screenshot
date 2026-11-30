package com.taxperia.ucparmakss.touch

import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor

/**
 * Uygulama ile Shizuku altında (shell yetkisiyle) çalışan TouchUserService arasındaki
 * Binder protokolü. AIDL yerine elle yazıldı.
 */
object TouchProtocol {
    const val DESCRIPTOR = "com.taxperia.ucparmakss.ITouchService"
    const val CB_DESCRIPTOR = "com.taxperia.ucparmakss.ITouchCallback"

    const val TX_CONFIGURE = IBinder.FIRST_CALL_TRANSACTION
    const val TX_SET_CALLBACK = IBinder.FIRST_CALL_TRANSACTION + 1
    const val TX_CAPTURE = IBinder.FIRST_CALL_TRANSACTION + 2
    const val TX_FOREGROUND = IBinder.FIRST_CALL_TRANSACTION + 3
    const val TX_SHELL = IBinder.FIRST_CALL_TRANSACTION + 4

    /** Shizuku sunucusunun kullanıcı servisini kapatırken gönderdiği kod. */
    const val TX_SHIZUKU_DESTROY = 16777115

    const val CB_GESTURE = IBinder.FIRST_CALL_TRANSACTION
    const val CB_STATUS = IBinder.FIRST_CALL_TRANSACTION + 1
}

/** Algılayıcı ayarları. Uygulama tarafında hesaplanır, servise gönderilir. */
data class DetectorConfig(
    val enabled: Boolean = false,
    val holdMs: Int = 800,
    val simultaneityMs: Int = 250,
    val naturalWidth: Int = 0,
    val naturalHeight: Int = 0,
    val pxPerMm: Float = 0f,
    val rotation: Int = 0,
) {
    fun writeTo(p: Parcel) {
        p.writeInt(if (enabled) 1 else 0)
        p.writeInt(holdMs)
        p.writeInt(simultaneityMs)
        p.writeInt(naturalWidth)
        p.writeInt(naturalHeight)
        p.writeFloat(pxPerMm)
        p.writeInt(rotation)
    }

    val usable: Boolean get() = enabled && naturalWidth > 0 && naturalHeight > 0 && pxPerMm > 0f

    companion object {
        fun readFrom(p: Parcel) = DetectorConfig(
            enabled = p.readInt() != 0,
            holdMs = p.readInt(),
            simultaneityMs = p.readInt(),
            naturalWidth = p.readInt(),
            naturalHeight = p.readInt(),
            pxPerMm = p.readFloat(),
            rotation = p.readInt(),
        )
    }
}

/** Uygulama tarafındaki istemci (proxy). Bütün çağrılar senkron; ana iş parçacığında çağırma. */
class TouchServiceClient(val binder: IBinder) {

    private inline fun <T> call(code: Int, write: (Parcel) -> Unit, read: (Parcel) -> T): T {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(TouchProtocol.DESCRIPTOR)
            write(data)
            binder.transact(code, data, reply, 0)
            reply.readException()
            return read(reply)
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun configure(cfg: DetectorConfig) = call(TouchProtocol.TX_CONFIGURE, { cfg.writeTo(it) }) { }

    fun setCallback(cb: IBinder) = call(TouchProtocol.TX_SET_CALLBACK, { it.writeStrongBinder(cb) }) { }

    fun capture(png: Boolean): ParcelFileDescriptor? =
        call(TouchProtocol.TX_CAPTURE, { it.writeInt(if (png) 1 else 0) }) {
            if (it.readInt() != 0) ParcelFileDescriptor.CREATOR.createFromParcel(it) else null
        }

    fun foregroundPackage(): String? = call(TouchProtocol.TX_FOREGROUND, { }) { it.readString() }

    fun shell(command: String): Int = call(TouchProtocol.TX_SHELL, { it.writeString(command) }) { it.readInt() }
}
