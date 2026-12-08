@file:Suppress("DEPRECATION")

package com.amy.gpsviewer

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

enum class LinkState { IDLE, SCANNING, CONNECTING, CONNECTED }

/** Format paket ke ESP (satu baris, dipisah '|', diakhiri \n). */
object Proto {
    fun nav(dir: String, distM: Int, dest: String, speed: Int, remainKm: Double? = null, etaMin: Int? = null): String {
        val base = "NAV|$dir|$distM|${clean(dest)}|$speed"
        return if (remainKm != null && etaMin != null) "$base|${"%.1f".format(java.util.Locale.US, remainKm)}|$etaMin" else base
    }
    fun notif(app: String, text: String) = "NOTIF|${clean(app)}|${clean(text)}"
    fun info(hhmm: String, battery: Int) = "INFO|$hhmm|$battery"
    const val STOP = "NAV|STOP"
    const val RESTART = "CMD|RESTART"
    fun cfg(key: String, value: String) = "CFG|$key|$value"
    fun wifi(ssid: String, pass: String) = "WIFI|${ssid.replace('|', '/').replace('\n', ' ')}|${pass.replace('\n', ' ')}"
    const val WIFI_ASK = "CMD|WIFI?"
    private fun clean(s: String) = s.replace('|', '/').replace('\n', ' ').replace('\r', ' ')
}

/**
 * Klien BLE ke ESP32 (Nordic UART). Semua perubahan state diproses di main thread.
 * Izin BLUETOOTH_SCAN/CONNECT harus sudah diberikan sebelum startScan().
 */
@SuppressLint("MissingPermission")
class BleClient(context: Context) {
    companion object {
        val SVC: UUID = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
        val RX: UUID = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
        val TX: UUID = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }

    private val ctx = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val adapter: BluetoothAdapter? =
        (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private val _state = MutableStateFlow(LinkState.IDLE)
    val state: StateFlow<LinkState> = _state.asStateFlow()
    private val _deviceName = MutableStateFlow("")
    val deviceName: StateFlow<String> = _deviceName.asStateFlow()
    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log.asStateFlow()

    private val _espIp = MutableStateFlow("")
    /** Alamat IP ESP di jaringan WiFi (kosong kalau belum terhubung WiFi). */
    val espIp: StateFlow<String> = _espIp.asStateFlow()
    private val _wifiMsg = MutableStateFlow("")
    val wifiMsg: StateFlow<String> = _wifiMsg.asStateFlow()

    private var gatt: BluetoothGatt? = null
    private var rx: BluetoothGattCharacteristic? = null
    private var chunk = 20
    private val queue = ArrayDeque<ByteArray>()
    private var writing = false

    private val scanTimeout = Runnable {
        if (_state.value == LinkState.SCANNING) {
            stopScan()
            _state.value = LinkState.IDLE
            addLog("GPS Viewer tidak ketemu. Pastikan ESP menyala.")
        }
    }

    private fun addLog(msg: String) {
        _log.value = (listOf(msg) + _log.value).take(30)
    }

    fun startScan() {
        val ad = adapter
        if (ad == null || !ad.isEnabled) {
            addLog("Bluetooth HP mati. Nyalakan dulu.")
            return
        }
        if (_state.value != LinkState.IDLE) return
        val scanner = ad.bluetoothLeScanner
        if (scanner == null) {
            addLog("Scanner BLE tidak tersedia")
            return
        }
        _state.value = LinkState.SCANNING
        addLog("Mencari GPS Viewer...")
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(SVC)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(listOf(filter), settings, scanCb)
        main.postDelayed(scanTimeout, 12000)
    }

    private fun stopScan() {
        main.removeCallbacks(scanTimeout)
        try {
            adapter?.bluetoothLeScanner?.stopScan(scanCb)
        } catch (_: Exception) {
        }
    }

    fun disconnect() {
        stopScan()
        val g = gatt
        if (g != null) g.disconnect() else _state.value = LinkState.IDLE
    }

    /** Kirim satu baris teks. Mengembalikan false kalau belum terhubung. */
    fun send(line: String): Boolean {
        if (_state.value != LinkState.CONNECTED || rx == null) return false
        val bytes = (line + "\n").toByteArray(Charsets.UTF_8)
        main.post {
            var i = 0
            while (i < bytes.size) {
                val e = minOf(bytes.size, i + chunk)
                queue.addLast(bytes.copyOfRange(i, e))
                i = e
            }
            pump()
        }
        addLog("-> $line")
        return true
    }

    private fun pump() {
        if (writing) return
        val g = gatt ?: return
        val c = rx ?: return
        val b = queue.firstOrNull() ?: return
        c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        c.value = b
        val ok = g.writeCharacteristic(c)
        if (ok) {
            queue.removeFirst()
            writing = true
        } else {
            main.postDelayed({ pump() }, 40)
        }
    }

    private fun cleanup(g: BluetoothGatt) {
        try {
            g.close()
        } catch (_: Exception) {
        }
        if (gatt === g) gatt = null
        rx = null
        _espIp.value = ""
        _wifiMsg.value = ""
        queue.clear()
        writing = false
        _state.value = LinkState.IDLE
    }

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            main.post {
                if (_state.value != LinkState.SCANNING) return@post
                stopScan()
                val dev = result.device
                _deviceName.value = result.scanRecord?.deviceName ?: dev.name ?: "GPS Viewer"
                addLog("Ketemu ${_deviceName.value}, menyambung...")
                _state.value = LinkState.CONNECTING
                gatt = dev.connectGatt(ctx, false, gattCb, BluetoothDevice.TRANSPORT_LE)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            main.post {
                _state.value = LinkState.IDLE
                addLog("Pemindaian gagal (kode $errorCode)")
            }
        }
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            main.post {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    addLog("Tersambung ke ESP")
                    if (!g.requestMtu(185)) g.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    addLog("Terputus (status $status)")
                    cleanup(g)
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            main.post {
                chunk = (mtu - 3).coerceAtLeast(20)
                addLog("Ukuran paket $mtu byte")
                g.discoverServices()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            main.post {
                val svc = g.getService(SVC)
                val c = svc?.getCharacteristic(RX)
                if (svc == null || c == null) {
                    addLog("Layanan GPS Viewer tidak ada di perangkat ini")
                    g.disconnect()
                    return@post
                }
                rx = c
                svc.getCharacteristic(TX)?.let { t ->
                    g.setCharacteristicNotification(t, true)
                    t.getDescriptor(CCCD)?.let { d ->
                                        d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                                        g.writeDescriptor(d)
                    }
                }
                _state.value = LinkState.CONNECTED
                addLog("Siap dipakai")
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            main.post {
                writing = false
                pump()
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            val v = c.value ?: return
            val s = String(v, Charsets.UTF_8).trim()
            main.post {
                addLog("ESP: $s")
                if (s.startsWith("WIFI|")) {
                    val p = s.split("|")
                    when (p.getOrNull(1)) {
                        "OK" -> { _espIp.value = p.getOrElse(2) { "" }; _wifiMsg.value = "Tersambung, IP ${_espIp.value}" }
                        "FAIL" -> { _espIp.value = ""; _wifiMsg.value = "Gagal tersambung: ${p.getOrElse(2) { "cek nama & sandi" }}" }
                        "NONE" -> { _espIp.value = ""; _wifiMsg.value = "ESP belum terhubung ke WiFi" }
                        "WAIT" -> _wifiMsg.value = "ESP sedang menyambung..."
                    }
                }
            }
        }
    }
}
