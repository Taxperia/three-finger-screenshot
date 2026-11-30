package com.taxperia.ucparmakss

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast
import com.taxperia.ucparmakss.touch.TouchServiceClient
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Hareket (veya kutucuk/bildirim) sonrası: ekran görüntüsü al, kırpma ekranını aç. */
object CaptureFlow {
    private val busy = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())

    fun start(context: Context, fromGesture: Boolean) {
        val app = context.applicationContext
        if (!busy.compareAndSet(false, true)) return
        thread(name = "capture") {
            try {
                run(app, fromGesture)
            } catch (e: Throwable) {
                toast(app, "Ekran görüntüsü alınamadı: ${e.message}")
            } finally {
                busy.set(false)
            }
        }
    }

    private fun run(app: Context, fromGesture: Boolean) {
        val client = TouchBridge.client
        if (client == null) {
            toast(app, "Shizuku bağlı değil. 3 Parmak SS uygulamasını açıp kontrol et.")
            return
        }
        if (fromGesture) {
            val fg = try { client.foregroundPackage() } catch (_: Exception) { null }
            if (fg == app.packageName) return
            if (fg != null && Prefs.isBlockedApp(app, fg)) {
                TouchBridge.publishStatus("Atlandı: $fg hariç tutulan uygulamalarda")
                return
            }
            if (Prefs.vibrate(app)) vibrate(app)
        } else {
            // Bildirim paneli/hızlı ayarlar açıksa kapat, kapanmasını bekle.
            try { client.shell("cmd statusbar collapse") } catch (_: Exception) { }
            Thread.sleep(550)
        }

        val bmp = grab(client, png = false) ?: grab(client, png = true)
            ?: throw IllegalStateException("screencap görüntü döndürmedi")
        ScreenshotHolder.bitmap = bmp

        val component = "${app.packageName}/${CropActivity::class.java.name}"
        // NEW_TASK | EXCLUDE_FROM_RECENTS | NO_ANIMATION
        val code = try { client.shell("am start --user current -n $component -f 0x10810000") } catch (_: Exception) { -1 }
        if (code != 0) {
            main.post {
                try {
                    app.startActivity(Intent(app, CropActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {
                    toast(app, "Kırpma ekranı açılamadı: ${e.message}")
                }
            }
        }
    }

    private fun grab(client: TouchServiceClient, png: Boolean): Bitmap? {
        val pfd = try { client.capture(png) } catch (_: Exception) { null } ?: return null
        val bytes = ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
        if (bytes.isEmpty()) return null
        if (png) return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)

        if (bytes.size < 16) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val w = bb.getInt(0)
        val h = bb.getInt(4)
        val format = bb.getInt(8)
        if (w <= 0 || h <= 0 || format != 1 /* RGBA_8888 */) return null
        val pixelBytes = w.toLong() * h * 4
        val header = bytes.size - pixelBytes
        if (header != 12L && header != 16L) return null
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.copyPixelsFromBuffer(ByteBuffer.wrap(bytes, header.toInt(), pixelBytes.toInt()))
        bmp.setHasAlpha(false)
        return bmp
    }

    private fun vibrate(app: Context) {
        try {
            val vib: Vibrator = if (android.os.Build.VERSION.SDK_INT >= 31) {
                app.getSystemService(VibratorManager::class.java)!!.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                app.getSystemService(Vibrator::class.java)!!
            }
            vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
        } catch (_: Exception) {
        }
    }

    fun toast(app: Context, text: String) {
        main.post { Toast.makeText(app, text, Toast.LENGTH_LONG).show() }
    }
}
