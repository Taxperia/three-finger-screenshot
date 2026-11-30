package com.taxperia.ucparmakss.touch

import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Dokunmatik ekranın /dev/input aygıtını bulur ve ham olayları algılayıcıya aktarır. Shell yetkisi gerekir. */
class TouchReader(
    private val detector: ThreeFingerDetector,
    private val status: (String) -> Unit,
) {
    data class Device(
        val path: String,
        val name: String,
        val minX: Int, val maxX: Int,
        val minY: Int, val maxY: Int,
        val direct: Boolean,
    )

    @Volatile
    private var running = true
    private var thread: Thread? = null

    @Volatile
    var device: Device? = null
        private set

    fun start() {
        thread = Thread({ loop() }, "touch-reader").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running = false
        thread?.interrupt()
    }

    private fun loop() {
        while (running) {
            val dev = try {
                findTouchscreen()
            } catch (e: Exception) {
                status("Dokunmatik aygıt aranırken hata: ${e.message}")
                null
            }
            if (dev == null) {
                status("Dokunmatik ekran aygıtı bulunamadı, tekrar denenecek")
                sleep(5000)
                continue
            }
            device = dev
            detector.setRange(dev.minX, dev.maxX, dev.minY, dev.maxY)
            status("Dinleniyor: ${dev.name} (${dev.path})")
            try {
                read(dev)
            } catch (e: Exception) {
                status("Dokunma okuma hatası: ${e.message}")
            }
            detector.reset()
            sleep(1000)
        }
    }

    private fun sleep(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
        }
    }

    private fun read(dev: Device) {
        // struct input_event: timeval (2 x long) + u16 type + u16 code + s32 value
        val size = if (android.os.Process.is64Bit()) 24 else 16
        val buf = ByteArray(size * 64)
        val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
        FileInputStream(dev.path).use { input ->
            var filled = 0
            while (running) {
                val n = input.read(buf, filled, buf.size - filled)
                if (n < 0) break
                filled += n
                var off = 0
                while (filled - off >= size) {
                    val base = off + size - 8
                    val type = bb.getShort(base).toInt() and 0xffff
                    val code = bb.getShort(base + 2).toInt() and 0xffff
                    val value = bb.getInt(base + 4)
                    detector.onEvent(type, code, value)
                    off += size
                }
                if (off in 1 until filled) System.arraycopy(buf, off, buf, 0, filled - off)
                filled -= off
            }
        }
    }

    companion object {
        private val ABS_RE = Regex("""(ABS_MT_POSITION_[XY])\s*:\s*value\s*-?\d+\s*,\s*min\s*(-?\d+)\s*,\s*max\s*(-?\d+)""")

        fun findTouchscreen(): Device? {
            val text = Shell.output(listOf("getevent", "-lp"))
            val found = mutableListOf<Device>()
            var path: String? = null
            var name = ""
            var direct = false
            var minX: Int? = null; var maxX: Int? = null
            var minY: Int? = null; var maxY: Int? = null

            fun flush() {
                val p = path
                if (p != null && minX != null && maxX != null && minY != null && maxY != null) {
                    found += Device(p, name, minX!!, maxX!!, minY!!, maxY!!, direct)
                }
            }

            for (raw in text.lineSequence()) {
                val line = raw.trim()
                when {
                    line.startsWith("add device") -> {
                        flush()
                        path = line.substringAfter(": ", "").trim().ifEmpty { null }
                        name = ""; direct = false
                        minX = null; maxX = null; minY = null; maxY = null
                    }
                    line.startsWith("name:") -> name = line.substringAfter("name:").trim().trim('"')
                    line.contains("INPUT_PROP_DIRECT") -> direct = true
                }
                ABS_RE.find(line)?.let { m ->
                    val lo = m.groupValues[2].toInt()
                    val hi = m.groupValues[3].toInt()
                    if (m.groupValues[1].endsWith("X")) { minX = lo; maxX = hi } else { minY = lo; maxY = hi }
                }
            }
            flush()
            return found.maxByOrNull {
                (if (it.direct) 4 else 0) +
                    (if (it.name.contains("touch", ignoreCase = true)) 2 else 0) +
                    (if (it.name.contains("pen", ignoreCase = true) || it.name.contains("wacom", ignoreCase = true)) -3 else 0)
            }
        }
    }
}
