package id.hrj.dashlink

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import java.util.UUID

/**
 * Koneksi BLE ke dashboard ("HRJ Dashboard", Nordic UART).
 * HP menulis baris teks ke RX, dashboard mengirim perintah (MEDIA|..., CALL|...) lewat notify TX.
 * Semua state diubah di main thread.
 */
@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
object BleLink {
    private val NUS = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
    private val RX_UUID = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
    private val TX_UUID = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")
    private val CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private const val CHUNK = 20

    private val main = Handler(Looper.getMainLooper())
    private var ctx: Context? = null
    private var gatt: BluetoothGatt? = null
    private var rx: BluetoothGattCharacteristic? = null
    private var scanning = false
    private var running = false
    private var writing = false
    private val queue = ArrayDeque<ByteArray>()
    private val inBuf = StringBuilder()

    @Volatile var state: String = "Berhenti"
    var onState: ((String) -> Unit)? = null
    var onLog: ((String) -> Unit)? = null
    var onLine: ((String) -> Unit)? = null
    var onReady: (() -> Unit)? = null

    fun log(s: String) { main.post { onLog?.invoke(s) } }
    private fun updateState(s: String) { state = s; onState?.invoke(s) }

    fun start(c: Context) {
        main.post {
            ctx = c.applicationContext
            if (!running) {
                running = true
                updateState("Mencari dashboard...")
                scan()
            }
        }
    }

    fun stop() {
        main.post {
            running = false
            stopScan()
            gatt?.let { it.disconnect(); it.close() }
            gatt = null; rx = null; queue.clear(); writing = false
            updateState("Berhenti")
        }
    }

    // ---------------------------------------------------------------- scan
    private fun scan() {
        if (!running || scanning || gatt != null) return
        val c = ctx ?: return
        val ad = (c.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        val sc = ad?.bluetoothLeScanner
        if (ad == null || !ad.isEnabled || sc == null) {
            updateState("Bluetooth HP mati / belum diizinkan")
            main.postDelayed({ scan() }, 4000)
            return
        }
        val filters = listOf(
            ScanFilter.Builder().setServiceUuid(ParcelUuid(NUS)).build(),
            ScanFilter.Builder().setDeviceName("HRJ Dashboard").build()
        )
        val st = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try {
            sc.startScan(filters, st, scanCb)
            scanning = true
         updateState("Mencari dashboard...")
        } catch (e: SecurityException) {
            updateState("Izin Bluetooth belum diberikan")
            main.postDelayed({ scan() }, 4000)
            return
        }
        main.postDelayed({
            if (scanning && gatt == null) { stopScan(); main.postDelayed({ scan() }, 1500) }
        }, 20000)
    }

    private fun stopScan() {
        if (!scanning) return
        scanning = false
        val c = ctx ?: return
        try {
            (c.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager)
                .adapter?.bluetoothLeScanner?.stopScan(scanCb)
        } catch (e: Exception) { }
    }

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            main.post {
                if (scanning && gatt == null) { stopScan(); connect(result.device) }
            }
        }
        override fun onScanFailed(errorCode: Int) {
            main.post {
                scanning = false
                updateState("Scan gagal (kode $errorCode)")
                main.postDelayed({ scan() }, 4000)
            }
        }
    }

    // ---------------------------------------------------------------- koneksi
    private fun connect(dev: BluetoothDevice) {
        val c = ctx ?: return
        updateState("Menyambung ke dashboard...")
        gatt = dev.connectGatt(c, false, gattCb, BluetoothDevice.TRANSPORT_LE)
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            main.post {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    updateState("Terhubung, membaca layanan...")
                    g.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    g.close()
                    if (gatt === g) { gatt = null; rx = null; queue.clear(); writing = false }
                    if (running) {
                        updateState("Terputus, mencari lagi...")
                        main.postDelayed({ scan() }, 2000)
                    } else {
                        updateState("Berhenti")
                    }
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            main.post {
                val s = g.getService(NUS)
                val r = s?.getCharacteristic(RX_UUID)
                val t = s?.getCharacteristic(TX_UUID)
                if (r == null || t == null) {
                    updateState("Layanan dashboard tidak ditemukan")
                    g.disconnect()
                    return@post
                }
                rx = r
                g.setCharacteristicNotification(t, true)
                val d = t.getDescriptor(CCCD)
                if (d == null) {
                    ready()
                    return@post
                }
                if (Build.VERSION.SDK_INT >= 33) {
                    g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    g.writeDescriptor(d)
                }
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            main.post { ready() }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            main.post {
                writing = false
                if (status == BluetoothGatt.GATT_SUCCESS) pump() else queue.clear()
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            feed(value)
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            c.value?.let { feed(it) }
        }
    }

    private fun ready() {
        updateState("Terhubung ke dashboard")
        send("TIME|${System.currentTimeMillis() / 1000}")
        onReady?.invoke()
    }

    // ---------------------------------------------------------------- kirim
    fun send(line: String) { main.post { if (!WifiLink.send(line)) enqueue(line) } }

    private fun enqueue(line: String) {
        if (rx == null || gatt == null) return
        val b = (line.replace("\n", " ").replace("\r", " ") + "\n").toByteArray(Charsets.UTF_8)
        var i = 0
        while (i < b.size) {
            val e = minOf(i + CHUNK, b.size)
            queue.addLast(b.copyOfRange(i, e))
            i = e
        }
        onLog?.invoke("> $line")
        pump()
    }

    private fun pump() {
        if (writing) return
        val g = gatt ?: return
        val r = rx ?: return
        val chunk = queue.removeFirstOrNull() ?: return
        writing = true
        val ok = if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(r, chunk, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
        } else {
            r.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            r.value = chunk
            g.writeCharacteristic(r)
        }
        if (!ok) { writing = false; queue.clear() }
    }

    // ---------------------------------------------------------------- terima
    private fun feed(b: ByteArray) {
        main.post {
            inBuf.append(String(b, Charsets.UTF_8))
            while (true) {
                val i = inBuf.indexOf("\n")
                if (i < 0) break
                val line = inBuf.substring(0, i).trim()
                inBuf.delete(0, i + 1)
                if (line.isNotEmpty() && !line.startsWith("{")) {
                    onLog?.invoke("< $line")
                    onLine?.invoke(line)
                }
            }
            if (inBuf.length > 400) inBuf.setLength(0)
        }
    }
}
