package com.taxperia.ucparmakss

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import rikka.shizuku.Shizuku

class MainActivity : Activity() {

    private val main = Handler(Looper.getMainLooper())
    private lateinit var statusTitle: TextView
    private lateinit var statusBody: TextView
    private lateinit var statusButton: Button
    private lateinit var excludedButton: Button
    private lateinit var debugText: TextView

    private val statusListener: (String) -> Unit = { debugText.text = it }
    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            main.postDelayed(this, 1000)
        }
    }
    private val permissionListener = Shizuku.OnRequestPermissionResultListener { _, _ ->
        GestureService.start(this)
        main.post { refresh() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        Shizuku.addRequestPermissionResultListener(permissionListener)
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        }
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        GestureService.start(this)
        TouchBridge.addListener(statusListener)
        debugText.text = TouchBridge.lastStatus.ifEmpty { "Henüz hareket algılanmadı." }
        excludedButton.text = "Hariç tutulan uygulamalar (${Prefs.excluded(this).size})"
        main.post(ticker)
    }

    override fun onPause() {
        TouchBridge.removeListener(statusListener)
        main.removeCallbacks(ticker)
        super.onPause()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun card(parent: LinearLayout): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                val night = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                    android.content.res.Configuration.UI_MODE_NIGHT_YES
                setColor(if (night) 0xFF1F1F1F.toInt() else 0xFFFFFFFF.toInt())
            }
        }
        parent.addView(c, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
        return c
    }

    private fun text(parent: LinearLayout, s: String, size: Float = 15f, bold: Boolean = false): TextView {
        val t = TextView(this).apply {
            text = s
            textSize = size
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }
        parent.addView(t, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        return t
    }

    private fun switch(parent: LinearLayout, label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        val s = Switch(this).apply {
            text = label
            textSize = 15f
            isChecked = checked
            setPadding(0, dp(8), 0, dp(8))
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }
        parent.addView(s, LinearLayout.LayoutParams(-1, -2))
    }

    private fun button(parent: LinearLayout, label: String, onClick: () -> Unit): Button {
        val b = Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { onClick() }
        }
        parent.addView(b, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        return b
    }

    private fun buildUi(): View {
        val scroll = ScrollView(this)
        scroll.fitsSystemWindows = true
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(24))
        }
        scroll.addView(col)

        text(col, "3 Parmak SS", 28f, bold = true).gravity = Gravity.START
        text(col, "Üç parmağını ekrana yan yana koyup basılı tut. Ekran görüntüsü alınır ve istediğin alanı seçip kaydedebilirsin.", 14f)
            .apply { alpha = 0.75f; (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(18) }

        val status = card(col)
        statusTitle = text(status, "", 17f, bold = true)
        statusBody = text(status, "", 14f)
        statusButton = button(status, "") { }

        val gesture = card(col)
        text(gesture, "Hareket", 17f, bold = true)
        switch(gesture, "3 parmakla basılı tutma açık", Prefs.enabled(this)) {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_ENABLED, it).apply()
        }
        val holdLabel = text(gesture, "", 14f)
        fun holdText(ms: Int) = "Basılı tutma süresi: ${"%.1f".format(ms / 1000f)} sn"
        holdLabel.text = holdText(Prefs.holdMs(this))
        val steps = (Prefs.HOLD_MAX_MS - Prefs.HOLD_MIN_MS) / 100
        val seek = SeekBar(this).apply {
            max = steps
            progress = (Prefs.holdMs(this@MainActivity) - Prefs.HOLD_MIN_MS) / 100
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    holdLabel.text = holdText(Prefs.HOLD_MIN_MS + p * 100)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    Prefs.get(this@MainActivity).edit()
                        .putInt(Prefs.KEY_HOLD_MS, Prefs.HOLD_MIN_MS + (sb?.progress ?: 0) * 100).apply()
                }
            })
        }
        gesture.addView(seek, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        switch(gesture, "Tetiklenince titreşim", Prefs.vibrate(this)) {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_VIBRATE, it).apply()
        }

        val protect = card(col)
        text(protect, "Oyun koruması", 17f, bold = true)
        text(
            protect,
            "Hareket yalnızca 3 parmak aynı anda, yan yana ve aynı hizada basılıp kıpırdatılmadan tutulursa çalışır. " +
                "Oyunda dağınık basılan parmaklar ya da 4. parmak hareketi iptal eder. İstersen bazı uygulamalarda tamamen kapatabilirsin.",
            13f,
        ).alpha = 0.75f
        switch(protect, "Oyunlarda hiç çalışmasın", Prefs.skipGames(this)) {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_SKIP_GAMES, it).apply()
        }
        excludedButton = button(protect, "Hariç tutulan uygulamalar") {
            startActivity(Intent(this, ExcludedAppsActivity::class.java))
        }

        val test = card(col)
        text(test, "Dene ve sorun gider", 17f, bold = true)
        button(test, "Şimdi ekran görüntüsü al (hareketsiz)") { CaptureFlow.start(this, fromGesture = false) }
        text(test, "Son algılama:", 13f, bold = true).apply { (layoutParams as LinearLayout.LayoutParams).topMargin = dp(10) }
        debugText = text(test, "", 13f).apply { typeface = Typeface.MONOSPACE; alpha = 0.8f }

        val help = card(col)
        text(help, "Kurulum", 17f, bold = true)
        text(
            help,
            "1. Play Store'dan Shizuku uygulamasını yükle.\n" +
                "2. Ayarlar > Telefon hakkında > Yazılım bilgileri > Yapım numarası'na 7 kez dokunarak Geliştirici seçeneklerini aç.\n" +
                "3. Geliştirici seçenekleri > Kablosuz hata ayıklama'yı aç (Wi-Fi'a bağlı olmalısın).\n" +
                "4. Shizuku'yu aç > \"Kablosuz hata ayıklama ile başlat\" > Eşleştir. Bildirimden eşleştirme kodunu gir, sonra Başlat'a bas.\n" +
                "5. Buraya dön ve \"Shizuku izni ver\"e bas.\n\n" +
                "Telefon yeniden başlatılınca Shizuku'yu açıp tekrar \"Başlat\"a basman yeterli.\n\n" +
                "Yedek: Hızlı ayarlar paneline \"Bölgesel SS\" kutucuğunu ekleyebilir ya da bildirimdeki \"Şimdi çek\" düğmesini kullanabilirsin.",
            14f,
        )
        return scroll
    }

    private fun refresh() {
        val ready = TouchBridge.client != null
        when {
            !ShizukuState.installed(this) && !ShizukuState.running() -> {
                setStatus("Shizuku yüklü değil", "Dokunuşları oyunları bozmadan okuyabilmek için Shizuku gerekiyor.", "Shizuku'yu indir", false) {
                    openUrl("market://details?id=${ShizukuState.PACKAGE}", "https://shizuku.rikka.app/download/")
                }
            }
            !ShizukuState.running() -> {
                setStatus("Shizuku çalışmıyor", "Shizuku'yu açıp \"Kablosuz hata ayıklama ile başlat\" adımını yap. Telefon yeniden başlayınca bu gerekir.", "Shizuku'yu aç", false) {
                    packageManager.getLaunchIntentForPackage(ShizukuState.PACKAGE)?.let { startActivity(it) }
                }
            }
            !ShizukuState.granted() -> {
                setStatus("İzin gerekli", "3 Parmak SS'nin Shizuku'yu kullanmasına izin ver.", "Shizuku izni ver", false) {
                    try { Shizuku.requestPermission(1) } catch (_: Exception) { }
                }
            }
            !ready -> setStatus("Bağlanıyor…", "Shizuku servisi başlatılıyor.", null, false) { }
            !Prefs.enabled(this) -> setStatus("Hazır (hareket kapalı)", "Hareket kapalı. Bildirimdeki \"Şimdi çek\" ya da hızlı ayar kutucuğu çalışır.", null, true) { }
            else -> setStatus("Hazır ✓", "Herhangi bir uygulamada 3 parmağını yan yana koyup basılı tut.", null, true) { }
        }
    }

    private fun setStatus(title: String, body: String, buttonText: String?, ok: Boolean, action: () -> Unit) {
        statusTitle.text = title
        statusTitle.setTextColor(if (ok) Color.rgb(0x2E, 0xA0, 0x43) else Color.rgb(0xE0, 0x7B, 0x00))
        statusBody.text = body
        if (buttonText == null) {
            statusButton.visibility = View.GONE
        } else {
            statusButton.visibility = View.VISIBLE
            statusButton.text = buttonText
            statusButton.setOnClickListener { action() }
        }
    }

    private fun openUrl(primary: String, fallback: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(primary)))
        } catch (_: Exception) {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fallback))) } catch (_: Exception) { }
        }
    }
}
