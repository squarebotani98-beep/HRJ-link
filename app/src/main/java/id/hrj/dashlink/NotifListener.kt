package id.hrj.dashlink

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Membaca notifikasi HP (perlu izin "Akses notifikasi"):
 *  - Google Maps  -> NAV|arah|jarak|teks|ETA
 *  - sesi media   -> MUS|1/0|judul|artis
 *  - notifikasi lain -> NTF|aplikasi|judul|isi
 *  - notifikasi dialer/WhatsApp call -> CALL|IN|nama dan CALL|END|
 */
class NotifListener : NotificationListenerService() {

    companion object {
        private const val MAPS = "com.google.android.apps.maps"
        @Volatile private var inst: NotifListener? = null

        fun mediaCommand(cmd: String) { inst?.doMedia(cmd) }

        /** dipanggil saat BLE ke dashboard siap: kirim ulang kondisi terakhir */
        fun resend() {
            val s = inst ?: return
            s.lastMus = ""
            s.lastNav = ""
            s.pushMedia()
            s.scanActive()
        }
    }

    private var msm: MediaSessionManager? = null
    private var controllers: List<MediaController> = emptyList()
    private val cbs = HashMap<MediaController, MediaController.Callback>()
    private val recent = HashMap<String, Long>()
    var lastMus = ""
    var lastNav = ""
    var lastCall = ""

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { list -> setControllers(list ?: emptyList()) }

    override fun onListenerConnected() {
        inst = this
        msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        try {
            val cn = ComponentName(this, NotifListener::class.java)
            msm?.addOnActiveSessionsChangedListener(sessionsListener, cn)
            setControllers(msm?.getActiveSessions(cn) ?: emptyList())
        } catch (e: SecurityException) {
            BleLink.log("Akses sesi media ditolak")
        }
        scanActive()
    }

    override fun onListenerDisconnected() { inst = null }

    fun scanActive() {
        try {
            activeNotifications?.forEach { handle(it) }
        } catch (e: Exception) { }
    }

    // ---------------------------------------------------------------- musik
    private fun setControllers(list: List<MediaController>) {
        for ((c, cb) in cbs) c.unregisterCallback(cb)
        cbs.clear()
        controllers = list
        for (c in list) {
            val cb = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) { pushMedia() }
                override fun onPlaybackStateChanged(state: PlaybackState?) { pushMedia() }
            }
            c.registerCallback(cb)
            cbs[c] = cb
        }
        pushMedia()
    }

    private fun current(): MediaController? =
        controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: controllers.firstOrNull()

    fun pushMedia() {
        val c = current()
        val line = if (c == null) {
            "MUS|0||"
        } else {
            val m = c.metadata
            val title = ascii(m?.getString(MediaMetadata.METADATA_KEY_TITLE), 40)
            val artist = ascii(
                m?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: m?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST), 30
            )
            val play = c.playbackState?.state == PlaybackState.STATE_PLAYING
            "MUS|${if (play) 1 else 0}|$title|$artist"
        }
        if (line != lastMus) { lastMus = line; BleLink.send(line) }
    }

    fun doMedia(cmd: String) {
        val c = current() ?: return
        val t = c.transportControls
        val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
        when (cmd) {
            "PREV" -> t.skipToPrevious()
            "NEXT" -> t.skipToNext()
            "PLAY" -> if (playing) t.pause() else t.play()
        }
    }

    // ---------------------------------------------------------------- notifikasi
    override fun onNotificationPosted(sbn: StatusBarNotification) { handle(sbn) }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName == MAPS && (sbn.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) {
            lastNav = ""
            MapSender.nav("", "")
            BleLink.send("NAV|0|||")
        }
        if (sbn.notification.category == Notification.CATEGORY_CALL) {
            lastCall = ""
            BleLink.send("CALL|END|")
        }
    }

    private fun handle(sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        val pkg = sbn.packageName
        if (pkg == packageName) return
        val e = n.extras ?: return
        val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = e.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val ongoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0

        if (pkg == MAPS) {
            if (ongoing) maps(e, title, text)
            return
        }
        if (n.category == Notification.CATEGORY_CALL) {
            if (title.isNotBlank()) {
                CallInfo.name = title
                CallInfo.refresh()
                val line = "CALL|IN|${ascii(title, 20)}"
                if (line != lastCall) { lastCall = line; BleLink.send(line) }
            }
            return
        }
        if (ongoing || (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        val cat = n.category
        if (cat == Notification.CATEGORY_TRANSPORT || cat == Notification.CATEGORY_PROGRESS ||
            cat == Notification.CATEGORY_SERVICE || cat == Notification.CATEGORY_SYSTEM) return
        if (pkg == "android" || pkg == "com.android.systemui") return
        if (title.isBlank() && text.isBlank()) return

        Extras.autoReply(this, sbn)
        val key = "$pkg|$title|$text"
        val now = System.currentTimeMillis()
        val last = recent[key]
        if (last != null && now - last < 8000) return
        recent[key] = now
        if (recent.size > 60) recent.clear()

        val app = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (ex: Exception) { pkg }
        BleLink.send("NTF|${ascii(app, 14)}|${ascii(title, 20)}|${ascii(text, 56)}")
    }

    // ---------------------------------------------------------------- Google Maps
    private fun maps(e: Bundle, title: String, text: String) {
        val sub = e.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString() ?: ""
        val big = e.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() ?: ""
        BleLink.log("MAPS judul=[$title] teks=[$text] sub=[$sub] besar=[$big]")
        val all = "$title $text $big"
        val low = all.lowercase()
        val arrow = when {
            Regex("putar balik|u-turn|u turn").containsMatchIn(low) -> "U"
            Regex("kiri|left").containsMatchIn(low) -> "L"
            Regex("kanan|right").containsMatchIn(low) -> "R"
            else -> "S"
        }
        val dist = Regex("(\\d+(?:[.,]\\d+)?)\\s?(km|mi|ft|m)\\b").find(all)?.value ?: ""
        val onlyDist = Regex("^\\d[\\d.,]*\\s?(km|mi|ft|m)$")
        val instr = listOf(title, text, big).map { it.trim() }
            .firstOrNull { it.isNotEmpty() && !onlyDist.matches(it) } ?: title
        MapSender.nav(dist, instr)
        val line = "NAV|$arrow|${ascii(dist, 10)}|${ascii(instr, 40)}|${ascii(sub, 24)}"
        if (line != lastNav) { lastNav = line; BleLink.send(line) }
    }
}
