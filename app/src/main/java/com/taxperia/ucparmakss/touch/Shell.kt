package com.taxperia.ucparmakss.touch

import android.os.ParcelFileDescriptor

/** Shizuku kullanıcı servisi içinde (shell kullanıcısı olarak) komut çalıştırma yardımcıları. */
object Shell {

    fun output(command: List<String>): String {
        val p = ProcessBuilder(command).redirectErrorStream(true).start()
        val text = p.inputStream.bufferedReader().use { it.readText() }
        p.waitFor()
        return text
    }

    fun run(command: String): Int {
        val p = ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
        p.inputStream.use { it.readBytes() }
        return p.waitFor()
    }

    /** screencap çıktısını bir boru üzerinden akıtır (ham RGBA ya da PNG). */
    fun capture(png: Boolean): ParcelFileDescriptor {
        val pipe = ParcelFileDescriptor.createPipe()
        Thread({
            val out = ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])
            try {
                val cmd = if (png) listOf("screencap", "-p") else listOf("screencap")
                val p = ProcessBuilder(cmd).start()
                Thread({ try { p.errorStream.use { it.readBytes() } } catch (_: Exception) { } }, "screencap-err").start()
                out.use { o -> p.inputStream.use { it.copyTo(o, 1 shl 16) } }
                p.waitFor()
            } catch (_: Exception) {
                try { out.close() } catch (_: Exception) { }
            }
        }, "screencap").start()
        return pipe[0]
    }

    private val RESUMED_RE =
        Regex("""(?:topResumedActivity|mResumedActivity|ResumedActivity)\s*[:=]\s*ActivityRecord\{\S+\s+u\d+\s+([A-Za-z0-9_.]+)/""")

    fun foregroundPackage(): String? {
        val p = ProcessBuilder("dumpsys", "activity", "activities").redirectErrorStream(true).start()
        var result: String? = null
        try {
            p.inputStream.bufferedReader().useLines { lines ->
                for (l in lines) {
                    val m = RESUMED_RE.find(l)
                    if (m != null) {
                        result = m.groupValues[1]
                        break
                    }
                }
            }
        } finally {
            p.destroy()
        }
        return result
    }
}
