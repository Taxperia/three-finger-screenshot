package com.taxperia.ucparmakss

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.util.DisplayMetrics
import android.view.Display
import com.taxperia.ucparmakss.touch.DetectorConfig
import com.taxperia.ucparmakss.touch.TouchProtocol
import com.taxperia.ucparmakss.touch.TouchServiceClient
import com.taxperia.ucparmakss.touch.TouchUserService
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors

/** Ön plan servisi: Shizuku kullanıcı servisine bağlanır, ayarları iletir, hareket gelince akışı başlatır. */
class GestureService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var bound = false

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(packageName, TouchUserService::class.java.name))
            .daemon(false)
            .processNameSuffix("touch")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val callback = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            when (code) {
                TouchProtocol.CB_GESTURE -> {
                    data.enforceInterface(TouchProtocol.CB_DESCRIPTOR)
                    CaptureFlow.start(applicationContext, fromGesture = true)
                    return true
                }
                TouchProtocol.CB_STATUS -> {
                    data.enforceInterface(TouchProtocol.CB_DESCRIPTOR)
                    TouchBridge.publishStatus(data.readString() ?: "")
                    return true
                }
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder == null || !binder.pingBinder()) return
            val c = TouchServiceClient(binder)
            TouchBridge.client = c
            io.execute {
                try {
                    c.setCallback(callback)
                    pushConfigNow()
                } catch (e: Exception) {
                    TouchBridge.publishStatus("Servis hatası: ${e.message}")
                }
            }
            updateNotification()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            TouchBridge.client = null
            bound = false
            updateNotification()
            main.postDelayed({ tryBind() }, 2000)
        }
    }

    private val binderReceived = Shizuku.OnBinderReceivedListener { tryBind() }
    private val binderDead = Shizuku.OnBinderDeadListener {
        TouchBridge.client = null
        bound = false
        updateNotification()
    }
    private val permissionResult = Shizuku.OnRequestPermissionResultListener { _, result ->
        if (result == PackageManager.PERMISSION_GRANTED) tryBind()
        updateNotification()
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) pushConfig()
        }
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> pushConfig() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        Shizuku.addBinderReceivedListenerSticky(binderReceived)
        Shizuku.addBinderDeadListener(binderDead)
        Shizuku.addRequestPermissionResultListener(permissionResult)
        getSystemService(DisplayManager::class.java)!!.registerDisplayListener(displayListener, main)
        Prefs.get(this).registerOnSharedPreferenceChangeListener(prefListener)
        running = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CAPTURE -> CaptureFlow.start(this, fromGesture = false)
            else -> tryBind()
        }
        updateNotification()
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        Shizuku.removeBinderReceivedListener(binderReceived)
        Shizuku.removeBinderDeadListener(binderDead)
        Shizuku.removeRequestPermissionResultListener(permissionResult)
        getSystemService(DisplayManager::class.java)!!.unregisterDisplayListener(displayListener)
        Prefs.get(this).unregisterOnSharedPreferenceChangeListener(prefListener)
        if (bound) {
            try {
                Shizuku.unbindUserService(userServiceArgs, connection, true)
            } catch (_: Exception) {
            }
        }
        bound = false
        TouchBridge.client = null
        io.shutdown()
        super.onDestroy()
    }

    private fun tryBind() {
        if (bound) return
        if (!ShizukuState.ready()) {
            updateNotification()
            return
        }
        try {
            Shizuku.bindUserService(userServiceArgs, connection)
            bound = true
        } catch (e: Exception) {
            TouchBridge.publishStatus("Shizuku servisine bağlanılamadı: ${e.message}")
        }
        updateNotification()
    }

    private fun pushConfig() {
        io.execute {
            try {
                pushConfigNow()
            } catch (_: Exception) {
            }
        }
    }

    private fun pushConfigNow() {
        val c = TouchBridge.client ?: return
        c.configure(currentConfig())
    }

    private fun currentConfig(): DetectorConfig {
        val display = getSystemService(DisplayManager::class.java)!!.getDisplay(Display.DEFAULT_DISPLAY)
        val m = DisplayMetrics()
        @Suppress("DEPRECATION")
        display.getRealMetrics(m)
        val rotation = display.rotation
        val odd = rotation % 2 == 1
        val naturalW = if (odd) m.heightPixels else m.widthPixels
        val naturalH = if (odd) m.widthPixels else m.heightPixels
        var dpi = (m.xdpi + m.ydpi) / 2f
        if (dpi < 100f || dpi > 1000f) dpi = m.densityDpi.toFloat()
        return DetectorConfig(
            enabled = Prefs.enabled(this),
            holdMs = Prefs.holdMs(this),
            simultaneityMs = 250,
            naturalWidth = naturalW,
            naturalHeight = naturalH,
            pxPerMm = dpi / 25.4f,
            rotation = rotation,
        )
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)!!
        val ch = NotificationChannel(CHANNEL_ID, "Arka plan servisi", NotificationManager.IMPORTANCE_LOW)
        ch.setShowBadge(false)
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(): Notification {
        val text = when {
            TouchBridge.client != null && Prefs.enabled(this) -> "Hazır: 3 parmağını yan yana koyup basılı tut"
            TouchBridge.client != null -> "Hareket kapalı. \"Şimdi çek\" ile kullanabilirsin"
            !ShizukuState.running() -> "Shizuku çalışmıyor. Başlatmak için dokun"
            !ShizukuState.granted() -> "Shizuku izni gerekli. Dokun"
            else -> "Bağlanıyor…"
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val capture = PendingIntent.getService(
            this, 1, Intent(this, GestureService::class.java).setAction(ACTION_CAPTURE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("3 Parmak SS")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .addAction(Notification.Action.Builder(null, "Şimdi çek", capture).build())
            .build()
    }

    private fun updateNotification() {
        main.post {
            if (running) getSystemService(NotificationManager::class.java)!!.notify(NOTIFICATION_ID, buildNotification())
        }
    }

    companion object {
        const val CHANNEL_ID = "service"
        const val NOTIFICATION_ID = 1
        const val ACTION_CAPTURE = "com.taxperia.ucparmakss.CAPTURE"

        @Volatile
        var running = false
            private set

        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, GestureService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}

object ShizukuState {
    const val PACKAGE = "moe.shizuku.privileged.api"

    fun running(): Boolean = try { Shizuku.pingBinder() } catch (_: Exception) { false }

    fun granted(): Boolean = try {
        running() && !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Exception) {
        false
    }

    fun ready() = granted()

    fun installed(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PACKAGE, 0)
        true
    } catch (_: Exception) {
        false
    }
}
