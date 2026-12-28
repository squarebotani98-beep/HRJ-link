package id.hrj.dashlink

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.RemoteInput
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Balas otomatis, peringatan hujan, dan lokasi parkir terakhir. */
object Extras {
    private const val REPLY = "Sedang berkendara, nanti saya balas."
    private val h = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var riding = false
    private var rode = false
    private var lastBeat = 0L
    private var loc: Location? = null
    val location: Location? get() = loc
    private var lastWx = 0L
    private val replied = HashMap<String, Long>()
    private var testUntil = 0L

    fun testMode() {
        testUntil = System.currentTimeMillis() + 2 * 60000
        replied.clear()
        BleLink.log("Mode tes 2 menit: kirim chat pribadi ke HP ini")
    }

    fun parkNow(c: Context) { savePark(c); push(c) }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun toggleBt(c: Context) {
        val a = c.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        if (!WifiLink.connected) { BleLink.log("Intercom BT butuh sambungan WiFi"); return }
        try {
            if (a.isEnabled) {
                BleLink.stop()
                h.postDelayed({ a.disable() }, 500)
            } else {
                a.enable()
                h.postDelayed({ BleLink.start(c.applicationContext) }, 4000)
            }
        } catch (e: SecurityException) {
            BleLink.log("Izin Bluetooth belum diberikan")
        }
        h.postDelayed({ BleLink.send("BTS|${if (a.isEnabled) 1 else 0}") }, 2500)
    }

    private fun prefs(c: Context) = c.getSharedPreferences("extras", Context.MODE_PRIVATE)

    private val locListener = object : LocationListener {
        override fun onLocationChanged(location: Location) { loc = location }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    private val tick = object : Runnable {
        override fun run() {
            val c = app ?: return
            val now = System.currentTimeMillis()
            // dashboard diam 15 dtk setelah jalan = kontak dimatikan
            if (rode && now - lastBeat > 15000) { savePark(c); rode = false; riding = false }
            if (now - lastBeat < 15000 && now - lastWx > 15 * 60000) weather()
            h.postDelayed(this, 5000)
        }
    }

    @SuppressLint("MissingPermission")
    fun start(c: Context) {
        stop()
        app = c.applicationContext
        if (c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            val lm = c.getSystemService(LocationManager::class.java)
            for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                try { lm.requestLocationUpdates(p, 2000L, 3f, locListener, Looper.getMainLooper()) }
                catch (e: Exception) { BleLink.log("Lokasi $p tidak tersedia") }
            }
        }
        h.post(tick)
    }

    fun stop() {
        h.removeCallbacks(tick)
        app?.getSystemService(LocationManager::class.java)?.removeUpdates(locListener)
        app = null
    }

    fun ride(moving: Boolean) {
        lastBeat = System.currentTimeMillis()
        riding = moving
        if (moving) rode = true
    }

    fun toggleReply(c: Context) {
        val on = !prefs(c).getBoolean("reply", false)
        prefs(c).edit().putBoolean("reply", on).apply()
        BleLink.send("ARS|${if (on) 1 else 0}")
    }

    fun push(c: Context) {
        BleLink.send("ARS|${if (prefs(c).getBoolean("reply", false)) 1 else 0}")
        val t = prefs(c).getString("parkTime", null)
        if (t != null) BleLink.send("PARK|$t|${prefs(c).getString("parkPos", "")}")
        lastWx = 0L
        val on = c.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
        BleLink.send("BTS|${if (on) 1 else 0}")
    }

    private fun savePark(c: Context) {
        val l = loc ?: return
        val pos = String.format(Locale.US, "%.5f,%.5f", l.latitude, l.longitude)
        val time = SimpleDateFormat("dd/MM HH:mm", Locale.US).format(Date(l.time))
        prefs(c).edit().putString("parkPos", pos).putString("parkTime", time).apply()
        BleLink.log("Lokasi parkir disimpan $pos")
    }

    fun openPark(c: Context) {
        val pos = prefs(c).getString("parkPos", null)
        if (pos == null) { BleLink.log("Belum ada lokasi parkir"); return }
        c.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:$pos?q=$pos(Parkir)")))
    }

    private fun weather() {
        val l = loc ?: return
        lastWx = System.currentTimeMillis()
        Thread {
            try {
                val u = URL("https://api.open-meteo.com/v1/forecast?latitude=${l.latitude}&longitude=${l.longitude}" +
                    "&hourly=precipitation_probability&forecast_hours=3")
                val con = u.openConnection() as HttpURLConnection
                con.connectTimeout = 8000
                con.readTimeout = 8000
                val body = con.inputStream.bufferedReader().use { it.readText() }
                val a = JSONObject(body).getJSONObject("hourly").getJSONArray("precipitation_probability")
                var max = 0
                for (i in 0 until a.length()) max = maxOf(max, a.optInt(i))
                BleLink.send("WX|$max")
            } catch (e: Exception) {
                BleLink.log("Cuaca gagal: ${e.message}")
            }
        }.start()
    }

    fun autoReply(c: Context, sbn: StatusBarNotification) {
        val n = sbn.notification
        val t = System.currentTimeMillis()
        if (t > testUntil && (!riding || t - lastBeat > 15000)) return
        if (!prefs(c).getBoolean("reply", false) || n.category != Notification.CATEGORY_MESSAGE) return
        if (n.extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return
        val key = sbn.packageName + "|" + n.extras.getCharSequence(Notification.EXTRA_TITLE)
        val now = System.currentTimeMillis()
        if (now - (replied[key] ?: 0L) < 10 * 60000) return
        for (action in n.actions ?: return) {
            val inputs = action.remoteInputs ?: continue
            if (inputs.none { it.allowFreeFormInput }) continue
            val data = Bundle()
            for (r in inputs) data.putCharSequence(r.resultKey, REPLY)
            val intent = Intent()
            RemoteInput.addResultsToIntent(inputs, intent, data)
            try {
                action.actionIntent.send(c, 0, intent)
                replied[key] = now
            } catch (e: Exception) {
                BleLink.log("Balas otomatis gagal: ${e.message}")
            }
            return
        }
    }
}
