package com.taxperia.ucparmakss

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Ekran görüntüsünü gösterir ve dikdörtgen bir alan seçtirir (sürükle, köşelerden boyutlandır, taşı). */
class CropView(context: Context, private val bitmap: Bitmap) : View(context) {

    private val dp = resources.displayMetrics.density
    private val bw = bitmap.width.toFloat()
    private val bh = bitmap.height.toFloat()

    /** Seçim, bitmap koordinatlarında. */
    private val sel = RectF()
    private val previous = RectF()
    private var scale = 1f
    private var offX = 0f
    private var offY = 0f
    private var initialized = false

    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dimPaint = Paint().apply { color = 0xA0000000.toInt() }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.5f * dp; color = Color.WHITE
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1f * dp; color = 0x66FFFFFF
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 4f * dp; color = Color.WHITE; strokeCap = Paint.Cap.ROUND
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 12f * dp; setShadowLayer(3f * dp, 0f, 0f, Color.BLACK)
    }

    private enum class Mode { NONE, NEW, MOVE, RESIZE }

    private var mode = Mode.NONE
    private var dragL = false
    private var dragT = false
    private var dragR = false
    private var dragB = false
    private var anchorX = 0f
    private var anchorY = 0f
    private var lastX = 0f
    private var lastY = 0f

    var onSelectionChanged: (() -> Unit)? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        scale = min(w / bw, h / bh)
        offX = (w - bw * scale) / 2f
        offY = (h - bh * scale) / 2f
        if (!initialized) {
            sel.set(bw * 0.1f, bh * 0.25f, bw * 0.9f, bh * 0.6f)
            initialized = true
        }
        updateGestureExclusion()
    }

    fun selectAll() {
        sel.set(0f, 0f, bw, bh)
        invalidate()
        onSelectionChanged?.invoke()
    }

    /** Seçilen alan, bitmap pikselleri cinsinden. */
    fun selection(): Rect {
        val l = sel.left.roundToInt().coerceIn(0, bitmap.width - 1)
        val t = sel.top.roundToInt().coerceIn(0, bitmap.height - 1)
        val r = sel.right.roundToInt().coerceIn(l + 1, bitmap.width)
        val b = sel.bottom.roundToInt().coerceIn(t + 1, bitmap.height)
        return Rect(l, t, r, b)
    }

    private fun toViewX(x: Float) = offX + x * scale
    private fun toViewY(y: Float) = offY + y * scale
    private fun toBitmapX(x: Float) = ((x - offX) / scale).coerceIn(0f, bw)
    private fun toBitmapY(y: Float) = ((y - offY) / scale).coerceIn(0f, bh)

    private fun viewSel() = RectF(toViewX(sel.left), toViewY(sel.top), toViewX(sel.right), toViewY(sel.bottom))

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        canvas.save()
        canvas.translate(offX, offY)
        canvas.scale(scale, scale)
        canvas.drawBitmap(bitmap, 0f, 0f, bitmapPaint)
        canvas.restore()

        val v = viewSel()
        canvas.save()
        canvas.clipOutRect(v)
        canvas.drawRect(offX, offY, offX + bw * scale, offY + bh * scale, dimPaint)
        canvas.restore()

        // Üçte bir ızgarası
        for (i in 1..2) {
            val x = v.left + v.width() * i / 3f
            val y = v.top + v.height() * i / 3f
            canvas.drawLine(x, v.top, x, v.bottom, gridPaint)
            canvas.drawLine(v.left, y, v.right, y, gridPaint)
        }
        canvas.drawRect(v, borderPaint)

        val len = min(22f * dp, min(v.width(), v.height()) / 2f)
        val i = handlePaint.strokeWidth / 2f
        // köşeler
        canvas.drawLine(v.left - i, v.top - i, v.left + len, v.top - i, handlePaint)
        canvas.drawLine(v.left - i, v.top - i, v.left - i, v.top + len, handlePaint)
        canvas.drawLine(v.right + i, v.top - i, v.right - len, v.top - i, handlePaint)
        canvas.drawLine(v.right + i, v.top - i, v.right + i, v.top + len, handlePaint)
        canvas.drawLine(v.left - i, v.bottom + i, v.left + len, v.bottom + i, handlePaint)
        canvas.drawLine(v.left - i, v.bottom + i, v.left - i, v.bottom - len, handlePaint)
        canvas.drawLine(v.right + i, v.bottom + i, v.right - len, v.bottom + i, handlePaint)
        canvas.drawLine(v.right + i, v.bottom + i, v.right + i, v.bottom - len, handlePaint)
        // kenar ortaları
        val half = min(12f * dp, len / 2f)
        canvas.drawLine(v.centerX() - half, v.top - i, v.centerX() + half, v.top - i, handlePaint)
        canvas.drawLine(v.centerX() - half, v.bottom + i, v.centerX() + half, v.bottom + i, handlePaint)
        canvas.drawLine(v.left - i, v.centerY() - half, v.left - i, v.centerY() + half, handlePaint)
        canvas.drawLine(v.right + i, v.centerY() - half, v.right + i, v.centerY() + half, handlePaint)

        val r = selection()
        val label = "${r.width()} × ${r.height()}"
        val ly = if (v.top > 24f * dp) v.top - 8f * dp else v.top + 18f * dp
        canvas.drawText(label, v.left + 4f * dp, ly, labelPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x
        val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                previous.set(sel)
                val v = viewSel()
                val hit = 28f * dp
                val inY = y > v.top - hit && y < v.bottom + hit
                val inX = x > v.left - hit && x < v.right + hit
                dragL = inY && abs(x - v.left) < hit
                dragR = inY && abs(x - v.right) < hit && !dragL
                dragT = inX && abs(y - v.top) < hit
                dragB = inX && abs(y - v.bottom) < hit && !dragT
                // Küçük seçimlerde karşı kenarı yanlışlıkla tutmamak için en yakını seç
                if (dragL && abs(x - v.right) < abs(x - v.left)) { dragL = false; dragR = true }
                if (dragT && abs(y - v.bottom) < abs(y - v.top)) { dragT = false; dragB = true }
                mode = when {
                    dragL || dragR || dragT || dragB -> Mode.RESIZE
                    v.contains(x, y) -> Mode.MOVE
                    else -> {
                        anchorX = toBitmapX(x); anchorY = toBitmapY(y)
                        sel.set(anchorX, anchorY, anchorX, anchorY)
                        Mode.NEW
                    }
                }
                lastX = x; lastY = y
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val minSize = 32f * dp / scale
                val bx = toBitmapX(x)
                val by = toBitmapY(y)
                when (mode) {
                    Mode.NEW -> sel.set(min(anchorX, bx), min(anchorY, by), max(anchorX, bx), max(anchorY, by))
                    Mode.MOVE -> {
                        var dx = (x - lastX) / scale
                        var dy = (y - lastY) / scale
                        dx = dx.coerceIn(-sel.left, bw - sel.right)
                        dy = dy.coerceIn(-sel.top, bh - sel.bottom)
                        sel.offset(dx, dy)
                    }
                    Mode.RESIZE -> {
                        if (dragL) sel.left = min(bx, sel.right - minSize).coerceAtLeast(0f)
                        if (dragR) sel.right = max(bx, sel.left + minSize).coerceAtMost(bw)
                        if (dragT) sel.top = min(by, sel.bottom - minSize).coerceAtLeast(0f)
                        if (dragB) sel.bottom = max(by, sel.top + minSize).coerceAtMost(bh)
                    }
                    Mode.NONE -> Unit
                }
                lastX = x; lastY = y
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val minSize = 24f * dp / scale
                if (mode == Mode.NEW && (sel.width() < minSize || sel.height() < minSize)) sel.set(previous)
                mode = Mode.NONE
                updateGestureExclusion()
                invalidate()
                onSelectionChanged?.invoke()
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    /** Kenarlardan "geri" hareketinin seçimle çakışmasını azalt. */
    private fun updateGestureExclusion() {
        if (width == 0) return
        val v = viewSel()
        val band = (40 * dp).toInt()
        val halfH = (100 * dp).toInt()
        val cy = v.centerY().toInt()
        systemGestureExclusionRects = listOf(
            Rect(0, cy - halfH, band, cy + halfH),
            Rect(width - band, cy - halfH, width, cy + halfH),
        )
    }
}
