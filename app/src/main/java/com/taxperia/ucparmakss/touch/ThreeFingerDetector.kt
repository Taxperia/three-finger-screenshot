package com.taxperia.ucparmakss.touch

import android.os.SystemClock
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Ham dokunma olaylarından (Linux multitouch protokol B) "yan yana 3 parmakla basılı tutma"
 * hareketini algılar.
 *
 * Oyun sırasında yanlışlıkla tetiklenmemesi için hepsi birden sağlanmalı:
 *  1. Tam olarak 3 parmak; 4. parmak gelirse iptal.
 *  2. Üç parmak da kısa süre içinde (varsayılan 250 ms) ekrana değmeli.
 *  3. Parmaklar ekranın o anki yatay ekseninde yan yana dizilmeli:
 *     komşu parmak aralıkları 7-32 mm, aralıklar birbirine yakın,
 *     dikey sapma en fazla 24 mm.
 *  4. Parmaklar basılı tutma süresince 6 mm'den fazla kaymamalı.
 * Tetiklendikten sonra yeniden algılama için bütün parmakların kalkması gerekir.
 */
class ThreeFingerDetector(
    private val onFire: () -> Unit,
    private val onStatus: (String) -> Unit,
) {
    @Volatile
    var config = DetectorConfig()

    private enum class State { IDLE, CANDIDATE, BLOCKED, FIRED }

    private val lock = Any()
    private val ids = IntArray(MAX_SLOTS) { -1 }
    private val xs = IntArray(MAX_SLOTS)
    private val ys = IntArray(MAX_SLOTS)
    private val downAt = LongArray(MAX_SLOTS)
    private var slot = 0
    private var state = State.IDLE

    private var minX = 0
    private var maxX = 4095
    private var minY = 0
    private var maxY = 4095

    private val candSlots = IntArray(3)
    private val candIds = IntArray(3)
    private val startX = FloatArray(3)
    private val startY = FloatArray(3)
    private var token = 0

    private val timer = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "hold-timer").apply { isDaemon = true }
    }

    fun setRange(minX: Int, maxX: Int, minY: Int, maxY: Int) = synchronized(lock) {
        this.minX = minX
        this.maxX = max(maxX, minX + 1)
        this.minY = minY
        this.maxY = max(maxY, minY + 1)
        resetLocked()
    }

    fun reset() = synchronized(lock) { resetLocked() }

    private fun resetLocked() {
        ids.fill(-1)
        slot = 0
        state = State.IDLE
        token++
    }

    fun onEvent(type: Int, code: Int, value: Int) = synchronized(lock) {
        when (type) {
            EV_ABS -> when (code) {
                ABS_MT_SLOT -> slot = value.coerceIn(0, MAX_SLOTS - 1)
                ABS_MT_TRACKING_ID -> {
                    if (value < 0) {
                        ids[slot] = -1
                    } else {
                        if (ids[slot] < 0) downAt[slot] = SystemClock.uptimeMillis()
                        ids[slot] = value
                    }
                }
                ABS_MT_POSITION_X -> xs[slot] = value
                ABS_MT_POSITION_Y -> ys[slot] = value
            }
            EV_SYN -> when (code) {
                SYN_REPORT -> onFrameLocked()
                SYN_DROPPED -> {
                    // Olay kaybı: durumu güvenli şekilde sıfırla.
                    ids.fill(-1)
                    token++
                    state = State.BLOCKED
                }
            }
        }
    }

    private fun onFrameLocked() {
        val now = SystemClock.uptimeMillis()
        var count = 0
        val active = IntArray(MAX_SLOTS)
        for (i in 0 until MAX_SLOTS) if (ids[i] >= 0) active[count++] = i

        when (state) {
            State.IDLE -> when {
                count == 0 -> Unit
                !config.usable -> state = State.BLOCKED
                count > 3 -> state = State.BLOCKED
                count == 3 -> evaluateLocked(active, now)
                else -> {
                    var oldest = Long.MAX_VALUE
                    for (k in 0 until count) oldest = min(oldest, downAt[active[k]])
                    if (now - oldest > config.simultaneityMs) state = State.BLOCKED
                }
            }
            State.CANDIDATE -> {
                val same = count == 3 && (0 until 3).all { ids[candSlots[it]] == candIds[it] }
                if (!same) {
                    token++
                    state = if (count == 0) State.IDLE else State.BLOCKED
                    onStatus("İptal: parmak sayısı değişti")
                } else if (movedLocked()) {
                    token++
                    state = State.BLOCKED
                    onStatus("İptal: parmaklar kaydı")
                }
            }
            State.BLOCKED, State.FIRED -> if (count == 0) state = State.IDLE
        }
    }

    private fun evaluateLocked(active: IntArray, now: Long) {
        val cfg = config
        var first = Long.MAX_VALUE
        var last = Long.MIN_VALUE
        for (k in 0 until 3) {
            first = min(first, downAt[active[k]])
            last = max(last, downAt[active[k]])
        }
        val spread = last - first
        if (spread > cfg.simultaneityMs) {
            state = State.BLOCKED
            onStatus("Reddedildi: 3 parmak aynı anda basılmadı ($spread ms)")
            return
        }

        val px = FloatArray(3)
        val py = FloatArray(3)
        for (k in 0 until 3) {
            val p = toScreenMm(xs[active[k]], ys[active[k]], cfg)
            px[k] = p.first
            py[k] = p.second
        }
        val order = (0 until 3).sortedBy { px[it] }
        val g1 = px[order[1]] - px[order[0]]
        val g2 = px[order[2]] - px[order[1]]
        val vertical = py.max() - py.min()

        val problem = when {
            min(g1, g2) < MIN_GAP_MM -> "parmaklar çok yakın veya üst üste"
            max(g1, g2) > MAX_GAP_MM -> "parmaklar yan yana değil"
            max(g1, g2) / min(g1, g2) > MAX_GAP_RATIO -> "parmak aralıkları düzensiz"
            vertical > MAX_VERTICAL_MM -> "parmaklar aynı hizada değil"
            else -> null
        }
        val detail = String.format(Locale.US, "aralık %.0f/%.0f mm, dikey sapma %.0f mm, %d ms", g1, g2, vertical, spread)
        if (problem != null) {
            state = State.BLOCKED
            onStatus("Reddedildi: $problem ($detail)")
            return
        }

        state = State.CANDIDATE
        for (k in 0 until 3) {
            candSlots[k] = active[k]
            candIds[k] = ids[active[k]]
            startX[k] = px[k]
            startY[k] = py[k]
        }
        val myToken = ++token
        onStatus("3 parmak algılandı ($detail), basılı tut…")
        timer.schedule({ onHoldTimeout(myToken) }, cfg.holdMs.toLong(), TimeUnit.MILLISECONDS)
    }

    private fun onHoldTimeout(myToken: Int) {
        var fire = false
        synchronized(lock) {
            if (state == State.CANDIDATE && token == myToken) {
                if (movedLocked()) {
                    state = State.BLOCKED
                    onStatus("İptal: parmaklar kaydı")
                } else {
                    state = State.FIRED
                    fire = true
                }
            }
        }
        if (fire) {
            onStatus("Tetiklendi: ekran görüntüsü alınıyor")
            onFire()
        }
    }

    private fun movedLocked(): Boolean {
        val cfg = config
        for (k in 0 until 3) {
            val s = candSlots[k]
            val p = toScreenMm(xs[s], ys[s], cfg)
            if (hypot(p.first - startX[k], p.second - startY[k]) > MOVE_TOLERANCE_MM) return true
        }
        return false
    }

    /** Panel koordinatını, ekranın o anki yönüne göre milimetre cinsinden (yatay, dikey) çevirir. */
    private fun toScreenMm(rx: Int, ry: Int, cfg: DetectorConfig): Pair<Float, Float> {
        val rangeX = (maxX - minX + 1).toFloat()
        val rangeY = (maxY - minY + 1).toFloat()
        var fx = (rx - minX) / rangeX
        var fy = (ry - minY) / rangeY
        // Panel ekseni ekranın doğal yönüyle ters ise (nadir) eksenleri değiştir.
        val panelLandscape = rangeX > rangeY
        val naturalLandscape = cfg.naturalWidth > cfg.naturalHeight
        if (panelLandscape != naturalLandscape && rangeX != rangeY) {
            val t = fx; fx = fy; fy = t
        }
        val mmX = fx * cfg.naturalWidth / cfg.pxPerMm
        val mmY = fy * cfg.naturalHeight / cfg.pxPerMm
        return if (cfg.rotation % 2 == 1) Pair(mmY, mmX) else Pair(mmX, mmY)
    }

    companion object {
        const val MAX_SLOTS = 20

        const val EV_SYN = 0x00
        const val EV_ABS = 0x03
        const val SYN_REPORT = 0
        const val SYN_DROPPED = 3
        const val ABS_MT_SLOT = 0x2f
        const val ABS_MT_POSITION_X = 0x35
        const val ABS_MT_POSITION_Y = 0x36
        const val ABS_MT_TRACKING_ID = 0x39

        const val MIN_GAP_MM = 7f
        const val MAX_GAP_MM = 32f
        const val MAX_GAP_RATIO = 2.6f
        const val MAX_VERTICAL_MM = 24f
        const val MOVE_TOLERANCE_MM = 6f
    }
}
