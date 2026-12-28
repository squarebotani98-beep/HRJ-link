package id.hrj.dashlink

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager

/** Service latar depan: menjaga koneksi BLE ke dashboard dan memantau status telepon. */
class LinkService : Service() {
    private var registered = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("link", "HRJ Link", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = Notification.Builder(this, "link")
            .setContentTitle("HRJ Link aktif")
            .setContentText("Menghubungkan HP ke dashboard motor")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            }
            try {
                startForeground(1, n, type)
            } catch (e: SecurityException) {
                // dimulai dari boot: lokasi belum boleh, jalan tanpa lokasi
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            }
        } else {
            startForeground(1, n)
        }
        BleLink.onLine = { line -> Actions.handle(this, line) }
        BleLink.onReady = { NotifListener.resend(); CallInfo.push(); Extras.push(this) }
        BleLink.start(this)
        WifiLink.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        registerCall()
        Extras.start(this)
        return START_STICKY
    }

    override fun onDestroy() {
        BleLink.onLine = null
        BleLink.onReady = null
        MapSender.want(this, false)
        Extras.stop()
        WifiLink.stop()
        BleLink.stop()
        super.onDestroy()
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun registerCall() {
        if (registered) return
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return
        val t = getSystemService(TelephonyManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 31) {
            val c = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) { callState(state) }
            }
            t.registerTelephonyCallback(mainExecutor, c)
        } else {
            val l = object : PhoneStateListener() {
                override fun onCallStateChanged(state: Int, phoneNumber: String?) { callState(state) }
            }
            t.listen(l, PhoneStateListener.LISTEN_CALL_STATE)
        }
        registered = true
    }

    private fun callState(state: Int) {
        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> CallInfo.set("IN")
            TelephonyManager.CALL_STATE_OFFHOOK -> CallInfo.set("ACTIVE")
            else -> CallInfo.set("END")
        }
    }
}
