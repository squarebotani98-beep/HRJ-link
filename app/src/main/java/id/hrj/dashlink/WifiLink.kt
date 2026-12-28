package id.hrj.dashlink

import android.os.Handler
import android.os.Looper
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/** Sambungan WiFi: HP jadi server (port 3333), dashboard menyambung lewat hotspot HP. */
object WifiLink {
    private val main = Handler(Looper.getMainLooper())
    private val writer = Executors.newSingleThreadExecutor()
    private var server: ServerSocket? = null
    @Volatile private var client: Socket? = null
    @Volatile private var out: OutputStream? = null

    val connected: Boolean get() = out != null

    fun start() {
        if (server != null) return
        val s = try { ServerSocket(3333) } catch (e: Exception) {
            BleLink.log("WiFi gagal: ${e.message}")
            return
        }
        server = s
        thread {
            while (!s.isClosed) {
                try {
                    val c = s.accept()
                    client?.close()
                    client = c
                    out = c.getOutputStream()
                    main.post {
                        BleLink.log("Dashboard tersambung lewat WiFi")
                        send("TIME|${System.currentTimeMillis() / 1000}")
                        BleLink.onReady?.invoke()
                    }
                    thread { read(c) }
                } catch (e: Exception) { }
            }
        }
    }

    private fun read(c: Socket) {
        try {
            c.getInputStream().bufferedReader().forEachLine { raw ->
                val line = raw.trim()
                if (line.isNotEmpty() && !line.startsWith("{")) main.post { BleLink.onLine?.invoke(line) }
            }
        } catch (e: Exception) { }
        if (client === c) { out = null; client = null }
    }

    /** true kalau baris dikirim lewat WiFi */
    fun send(line: String): Boolean {
        val o = out ?: return false
        writer.execute {
            try {
                o.write((line.replace("\n", " ") + "\n").toByteArray(Charsets.UTF_8))
                o.flush()
            } catch (e: Exception) {
                if (out === o) out = null
            }
        }
        return true
    }

    fun sendFrame(w: Int, h: Int, data: ByteArray) {
        val o = out ?: return
        writer.execute {
            try {
                o.write("MAPF|$w|$h\n".toByteArray())
                o.write(data)
                o.flush()
            } catch (e: Exception) {
                if (out === o) out = null
            }
        }
    }

    fun stop() {
        try { client?.close(); server?.close() } catch (e: Exception) { }
        client = null; out = null; server = null
    }
}
