package id.hrj.dashlink

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telecom.TelecomManager

/** Perintah dari layar dashboard: tombol musik dan terima/tolak telepon. */
object Actions {
    fun handle(ctx: Context, line: String) {
        val p = line.split("|")
        when (p.getOrNull(0)) {
            "MEDIA" -> NotifListener.mediaCommand(p.getOrNull(1) ?: "")
            "CALL" -> call(ctx, p.getOrNull(1) ?: "")
            "RIDE" -> Extras.ride(p.getOrNull(1) == "1")
            "AR" -> Extras.toggleReply(ctx)
            "MAP" -> MapSender.want(ctx, p.getOrNull(1) == "1")
            "BT" -> Extras.toggleBt(ctx)
        }
    }

    @SuppressLint("MissingPermission")
    private fun call(ctx: Context, a: String) {
        try {
            val tm = ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            if (a == "ACCEPT") {
                tm.acceptRingingCall()
            } else if (a == "REJECT" && Build.VERSION.SDK_INT >= 28) {
                tm.endCall()
            }
        } catch (e: Exception) {
            BleLink.log("Aksi telepon gagal: ${e.message}")
        }
    }
}

/** Status telepon yang dikirim ke dashboard (CALL|IN|nama, CALL|ACTIVE|nama, CALL|END). */
object CallInfo {
    var state = "END"
    var name = ""
    private val h = Handler(Looper.getMainLooper())

    fun set(s: String) {
        state = s
        if (s == "END") name = ""
        // nama penelepon datang dari notifikasi dialer, tunggu sebentar
        h.postDelayed({ push() }, if (s == "IN") 700L else 0L)
    }

    fun refresh() { if (state != "END") push() }

    fun push() {
        BleLink.send(
            if (state == "END") "CALL|END"
            else "CALL|$state|${ascii(name.ifEmpty { "Panggilan" }, 24)}"
        )
    }
}
