package id.hrj.dashlink

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Menjalankan HRJ Link otomatis setelah HP menyala. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            try {
                context.startForegroundService(Intent(context, LinkService::class.java))
            } catch (e: Exception) { }
        }
    }
}
