package com.taxperia.ucparmakss

import android.os.Handler
import android.os.Looper
import com.taxperia.ucparmakss.touch.TouchServiceClient
import java.util.concurrent.CopyOnWriteArraySet

/** Uygulama süreci içinde Shizuku servisine bağlantıyı ve son durumu tutar. */
object TouchBridge {
    @Volatile
    var client: TouchServiceClient? = null

    @Volatile
    var lastStatus: String = ""
        private set

    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<(String) -> Unit>()

    fun addListener(l: (String) -> Unit) { listeners += l }
    fun removeListener(l: (String) -> Unit) { listeners -= l }

    fun publishStatus(text: String) {
        lastStatus = text
        main.post { listeners.forEach { it(text) } }
    }
}

object ScreenshotHolder {
    @Volatile
    var bitmap: android.graphics.Bitmap? = null
}
