package de.polarwerte.explorer

import android.Manifest.permission.*
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.*
import androidx.compose.runtime.*

val blePermissions = if (Build.VERSION.SDK_INT >= 31) listOf(BLUETOOTH_SCAN, BLUETOOTH_CONNECT)
    else listOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION)

@SuppressLint("MissingPermission")
class BleProbe(private val context: Context) {
    var status by mutableStateOf("Bereit zur Suche")
    var devices by mutableStateOf(emptyList<Pair<String,BluetoothDevice>>())
    private var scan: ScanCallback? = null
    private var scanner: BluetoothLeScanner? = null
    private var gatt: BluetoothGatt? = null
    private val handler = Handler(Looper.getMainLooper())

    fun stop(message: String = "Test beendet") {
        handler.removeCallbacksAndMessages(null)
        scan?.let { runCatching { scanner?.stopScan(it) } }
        scan = null
        runCatching { gatt?.close() }
        gatt = null
        status = message
    }

    fun start() {
        stop()
        devices = emptyList()
        try {
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
                ?: return stop("Kein Bluetooth-Adapter verfügbar")
            val source = adapter.bluetoothLeScanner ?: return stop("BLE deaktiviert oder nicht verfügbar")
            scanner = source
            val callback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    if (scan !== this || devices.any { it.second == result.device }) return
                    val name = result.scanRecord?.deviceName ?: "BLE-Gerät ${devices.size + 1}"
                    devices = devices + Pair(name,result.device)
                }
                override fun onScanFailed(errorCode: Int) {
                    if (scan === this) stop("Suche fehlgeschlagen · $errorCode")
                }
            }
            scan = callback
            status = "Suche läuft · 10 Sekunden"
            source.startScan(callback)
            handler.postDelayed({ stop("${devices.size} Geräte gefunden") }, 10000)
        } catch (_: RuntimeException) { stop("BLE-Suche auf diesem System nicht möglich") }
    }

    fun connect(device: BluetoothDevice) {
        stop("Prüfe GATT-Dienste …")
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(client: BluetoothGatt, code: Int, state: Int) {
                handler.post {
                    if (gatt !== client) return@post
                    if (code != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED)
                        stop("Verbindung beendet · $code")
                    else if (state == BluetoothProfile.STATE_CONNECTED && !runCatching { client.discoverServices() }.getOrDefault(false))
                        stop("Dienstsuche nicht möglich")
                }
            }
            override fun onServicesDiscovered(client: BluetoothGatt, code: Int) {
                handler.post {
                    if (gatt !== client) return@post
                    val known = client.services.any { service ->
                        service.uuid.toString() in listOf("fff0","ffe0","18f0").map { "0000$it-0000-1000-8000-00805f9b34fb" } ||
                            service.uuid.toString() == "6e400001-b5a3-f393-e0a9-e50e24dcca9e"
                    }
                    stop(when {
                        code != BluetoothGatt.GATT_SUCCESS -> "Dienstsuche fehlgeschlagen · $code"
                        known -> "GATT verbunden · bekannter serieller Dienst gefunden"
                        else -> "GATT verbunden · kein bekannter serieller Dienst"
                    })
                }
            }
        }
        gatt = runCatching { device.connectGatt(context,false,callback,BluetoothDevice.TRANSPORT_LE) }.getOrNull()
        if (gatt == null) stop("Verbindung nicht möglich")
        else handler.postDelayed({ stop("Zeitüberschreitung") },15000)
    }
}
