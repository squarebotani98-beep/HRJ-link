package id.hrj.dashlink

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.location.Location
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.tan

/** Menggambar peta OpenStreetMap di HP lalu mengirimnya ke dashboard (RGB565). */
object MapSender {
    private const val W = 320
    private const val H = 190
    private val h = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val tiles = LruCache<String, Bitmap>(24)
    private var app: Context? = null
    private var lastKey = ""
    private var lastSent = 0L
    private var navDist = ""
    private var navText = ""

    fun nav(dist: String, text: String) { navDist = dist; navText = text }

    private fun meters(): Double {
        val v = navDist.takeWhile { it.isDigit() || it == '.' || it == ',' }.replace(',', '.').toDoubleOrNull()
            ?: return -1.0
        return if (navDist.trim().endsWith("km")) v * 1000 else v
    }

    fun want(c: Context, on: Boolean) {
        h.removeCallbacks(tick)
        app = if (on) c.applicationContext else null
        lastKey = ""
        if (on) h.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            val c = app ?: return
            val l = Extras.location
            if (l != null && WifiLink.connected) {
                val z = if (meters() in 0.0..200.0) 18 else 16   // perbesar saat dekat belokan
                val key = "%d %.4f %.4f %s".format(z, l.latitude, l.longitude, navDist + navText)
                // kirim ulang tiap 10 dtk walau diam, jaga-jaga frame hilang
                if (key != lastKey || System.currentTimeMillis() - lastSent > 10000) {
                    lastKey = key
                    lastSent = System.currentTimeMillis()
                    val d = navDist
                    val t = navText
                    worker.execute { render(c, l, z, d, t) }
                }
            }
            h.postDelayed(this, 2000)
        }
    }

    private fun tile(c: Context, z: Int, x: Int, y: Int): Bitmap? {
        val name = "$z-$x-$y.png"
        tiles.get(name)?.let { return it }
        val file = File(c.cacheDir, name)
        try {
            if (!file.exists()) {
                val con = URL("https://tile.openstreetmap.org/$z/$x/$y.png").openConnection() as HttpURLConnection
                con.setRequestProperty("User-Agent", "HRJ-link/1.4 (github.com/squarebotani98-beep/HRJ-link)")
                con.connectTimeout = 8000
                con.readTimeout = 8000
                val data = con.inputStream.use { it.readBytes() }
                file.writeBytes(data)
            }
            return BitmapFactory.decodeFile(file.path)?.also { tiles.put(name, it) }
        } catch (e: Exception) {
            BleLink.log("Peta gagal: ${e.message}")
            return null
        }
    }

    private fun render(c: Context, l: Location, z: Int, dist: String, text: String) {
        val n = (1 shl z) * 256.0
        val px = (l.longitude + 180) / 360 * n
        val py = (1 - asinh(tan(l.latitude * PI / 180)) / PI) / 2 * n
        val left = px - W / 2
        val top = py - H / 2
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.RGB_565)
        val g = Canvas(bmp)
        g.drawColor(Color.LTGRAY)
        for (tx in floor(left / 256).toInt()..floor((left + W) / 256).toInt()) {
            for (ty in floor(top / 256).toInt()..floor((top + H) / 256).toInt()) {
                val t = tile(c, z, tx, ty) ?: continue
                g.drawBitmap(t, (tx * 256 - left).toFloat(), (ty * 256 - top).toFloat(), null)
            }
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        g.save()
        g.translate(W / 2f, H / 2f)
        if (l.hasBearing()) g.rotate(l.bearing)
        p.color = Color.rgb(20, 90, 230)
        g.drawPath(Path().apply { moveTo(0f, -12f); lineTo(9f, 10f); lineTo(0f, 5f); lineTo(-9f, 10f); close() }, p)
        g.restore()
        if (dist.isNotEmpty() || text.isNotEmpty()) {
            p.color = Color.rgb(18, 96, 58)
            g.drawRect(0f, 0f, W.toFloat(), 36f, p)
            p.color = Color.WHITE
            p.isFakeBoldText = true
            p.textSize = 18f
            g.drawText(dist, 6f, 24f, p)
            val x = 14f + p.measureText(dist)
            p.textSize = 13f
            g.drawText(text, 0, p.breakText(text, true, W - x - 4, null), x, 23f, p)
        }
        p.color = Color.DKGRAY
        p.isFakeBoldText = false
        p.textSize = 9f
        g.drawText("(c) OpenStreetMap", W - 90f, H - 4f, p)
        val buf = ByteBuffer.allocate(W * H * 2)
        bmp.copyPixelsToBuffer(buf)
        WifiLink.sendFrame(W, H, buf.array())
    }
}
