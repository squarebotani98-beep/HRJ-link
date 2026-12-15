package id.hrj.dashlink

import android.app.Application
import android.content.Context

/** Menyimpan error fatal terakhir supaya bisa ditampilkan saat aplikasi dibuka lagi. */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                getSharedPreferences("crash", Context.MODE_PRIVATE).edit()
                    .putString("last", "Thread " + t.name + "\n" + e.stackTraceToString().take(3000))
                    .commit()
            } catch (x: Throwable) { }
            prev?.uncaughtException(t, e)
        }
    }
}
