package com.taxperia.ucparmakss

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/** Alınan ekran görüntüsünden alan seçip kaydetme / paylaşma / kopyalama ekranı. */
class CropActivity : Activity() {

    private var bitmap: Bitmap? = null
    private lateinit var cropView: CropView
    private var working = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bmp = ScreenshotHolder.bitmap
        if (bmp == null) {
            finish()
            return
        }
        bitmap = bmp
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        setContentView(buildUi(bmp))
        hideSystemBars()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val nb = ScreenshotHolder.bitmap
        if (nb != null && nb !== bitmap) recreate()
    }

    override fun onDestroy() {
        if (isFinishing && ScreenshotHolder.bitmap === bitmap) ScreenshotHolder.bitmap = null
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi(bmp: Bitmap): View {
        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        cropView = CropView(this, bmp)
        root.addView(cropView, FrameLayout.LayoutParams(-1, -1))

        val hint = TextView(this).apply {
            text = "Kaydetmek istediğin alanı seç"
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable().apply { setColor(0xCC000000.toInt()); cornerRadius = dp(18).toFloat() }
        }
        root.addView(hint, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(40) })
        hint.postDelayed({ hint.animate().alpha(0f).setDuration(400).start() }, 2500)

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(4), dp(6), dp(4))
            background = GradientDrawable().apply { setColor(0xE0202124.toInt()); cornerRadius = dp(26).toFloat() }
        }
        fun button(label: String, action: () -> Unit) {
            val b = Button(this, null, 0, android.R.style.Widget_DeviceDefault_Button_Borderless).apply {
                text = label
                isAllCaps = false
                setTextColor(Color.WHITE)
                textSize = 14f
                minWidth = 0
                minimumWidth = 0
                setPadding(dp(10), 0, dp(10), 0)
                setOnClickListener { if (!working) action() }
            }
            bar.addView(b, LinearLayout.LayoutParams(-2, dp(48)))
        }
        button("İptal") { finish() }
        button("Tümü") { cropView.selectAll() }
        button("Kopyala") { copy() }
        button("Paylaş") { share() }
        button("Kaydet") { save() }

        val barParams = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        barParams.bottomMargin = dp(28)
        root.addView(bar, barParams)
        root.setOnApplyWindowInsetsListener { _, insets ->
            val bottom = insets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()).bottom
            barParams.bottomMargin = dp(16) + bottom
            bar.layoutParams = barParams
            insets
        }
        return root
    }

    private fun hideSystemBars() {
        window.setDecorFitsSystemWindows(false)
        window.insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun cropped(): Bitmap {
        val src = bitmap!!
        val r = cropView.selection()
        return Bitmap.createBitmap(src, r.left, r.top, r.width(), r.height())
    }

    private fun timestamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    private fun background(task: () -> Unit) {
        working = true
        thread {
            try {
                task()
            } catch (e: Exception) {
                runOnUiThread {
                    working = false
                    Toast.makeText(this, "Hata: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun save() = background {
        val out = cropped()
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Screenshot_${timestamp()}_3P.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/Screenshots")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Galeriye yazılamadı")
        resolver.openOutputStream(uri).use { os ->
            if (os == null || !out.compress(Bitmap.CompressFormat.PNG, 100, os)) throw IllegalStateException("PNG yazılamadı")
        }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        runOnUiThread {
            Toast.makeText(this, "Galeriye kaydedildi (DCIM/Screenshots)", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun writeShared(): File {
        val dir = SharedImageProvider.dir(this)
        dir.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 60 * 60 * 1000L) it.delete() }
        val f = File(dir, "Screenshot_${timestamp()}_3P.png")
        f.outputStream().use { cropped().compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    private fun share() = background {
        val uri = SharedImageProvider.uriFor(this, writeShared())
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runOnUiThread {
            startActivity(Intent.createChooser(send, "Paylaş"))
            finish()
        }
    }

    private fun copy() = background {
        val uri = SharedImageProvider.uriFor(this, writeShared())
        runOnUiThread {
            val cm = getSystemService(ClipboardManager::class.java)!!
            cm.setPrimaryClip(ClipData.newUri(contentResolver, "Ekran görüntüsü", uri))
            Toast.makeText(this, "Panoya kopyalandı", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
