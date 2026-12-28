package id.hrj.dashlink

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var info: TextView
    private lateinit var logView: TextView
    private val logLines = ArrayDeque<String>()
    private var uiOk = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            buildUi()
            uiOk = true
        } catch (t: Throwable) {
            showFatal(t)
        }
    }

    private fun buildUi() {
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(pad, pad, pad, pad)

        // error fatal dari pembukaan sebelumnya (jika ada)
        val prefs = getSharedPreferences("crash", Context.MODE_PRIVATE)
        val saved = prefs.getString("last", null)
        if (saved != null) {
            val tv = TextView(this)
            tv.textSize = 11f
            tv.text = "ERROR TERAKHIR (foto layar ini lalu kirim):\n\n" + saved
            root.addView(tv)
            root.addView(makeButton("Hapus catatan error") {
                prefs.edit().remove("last").apply()
                tv.text = "(dihapus)"
            })
        }

        status = TextView(this)
        status.textSize = 18f
        info = TextView(this)
        info.textSize = 14f
        logView = TextView(this)
        logView.textSize = 11f

        root.addView(status)
        root.addView(info)
        root.addView(makeButton("1. Beri izin (Bluetooth, telepon, notifikasi)") { askPermissions() })
        root.addView(makeButton("2. Izinkan akses notifikasi (musik, maps, notifikasi)") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        root.addView(makeButton("3. Mulai / sambungkan dashboard") {
            try {
                startForegroundService(Intent(this, LinkService::class.java))
            } catch (t: Throwable) {
                addLog("Gagal memulai layanan: " + t.message)
            }
        })
        root.addView(makeButton("Buka lokasi parkir terakhir") { Extras.openPark(this) })
        root.addView(makeButton("Tes balas otomatis (2 menit)") { Extras.testMode() })
        root.addView(makeButton("Simpan lokasi parkir sekarang") { Extras.parkNow(this) })
        root.addView(makeButton("Hentikan") { stopService(Intent(this, LinkService::class.java)) })
        root.addView(makeButton("Atur hemat baterai (pilih HRJ Link: tanpa pembatasan)") {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        })
        root.addView(logView)

        val sv = ScrollView(this)
        sv.addView(root)
        setContentView(sv)
    }

    private fun showFatal(t: Throwable) {
        val tv = TextView(this)
        tv.textSize = 12f
        tv.text = "HRJ Link gagal memulai (foto layar ini lalu kirim):\n\n" + t.stackTraceToString().take(2500)
        val sv = ScrollView(this)
        sv.addView(tv)
        setContentView(sv)
    }

    private fun makeButton(label: String, action: () -> Unit): Button {
        val b = Button(this)
        b.text = label
        b.setOnClickListener {
            try { action() } catch (t: Throwable) { addLog("Error: " + t.message) }
        }
        return b
    }

    override fun onResume() {
        super.onResume()
        if (!uiOk) return
        try {
            BleLink.onState = { s -> status.text = "Dashboard: $s"; refreshInfo() }
            BleLink.onLog = { s -> addLog(s) }
            status.text = "Dashboard: ${BleLink.state}"
            refreshInfo()
        } catch (t: Throwable) {
            showFatal(t)
        }
    }

    override fun onPause() {
        super.onPause()
        BleLink.onState = null
        BleLink.onLog = null
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (uiOk) refreshInfo()
    }

    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun listenerOn(): Boolean {
        val s = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        return s.contains(packageName)
    }

    private fun refreshInfo() {
        val bt = if (Build.VERSION.SDK_INT >= 31) has(Manifest.permission.BLUETOOTH_CONNECT) && has(Manifest.permission.BLUETOOTH_SCAN)
                 else has(Manifest.permission.ACCESS_FINE_LOCATION)
        info.text = "Izin Bluetooth: ${if (bt) "OK" else "belum"}\n" +
            "Izin telepon: ${if (has(Manifest.permission.READ_PHONE_STATE)) "OK" else "belum"}\n" +
            "Akses notifikasi: ${if (listenerOn()) "OK" else "belum"}"
    }

    private fun addLog(s: String) {
        logLines.addLast(s)
        while (logLines.size > 25) logLines.removeFirst()
        logView.text = logLines.joinToString("\n")
    }

    private fun askPermissions() {
        val list = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= 31) {
            list.add(Manifest.permission.BLUETOOTH_SCAN)
            list.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        list.add(Manifest.permission.ACCESS_FINE_LOCATION)
        list.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) list.add(Manifest.permission.POST_NOTIFICATIONS)
        list.add(Manifest.permission.READ_PHONE_STATE)
        list.add(Manifest.permission.ANSWER_PHONE_CALLS)
        requestPermissions(list.toTypedArray(), 1)
    }
}
