package de.polarwerte.explorer

import android.Manifest.permission.*
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.*
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import java.util.UUID
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import android.bluetooth.BluetoothGattCharacteristic.*

val blePermissions = if (Build.VERSION.SDK_INT >= 31) listOf(BLUETOOTH_SCAN, BLUETOOTH_CONNECT)
    else listOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION)

@Suppress("DEPRECATION")
@SuppressLint("MissingPermission")
class BleProbe(private val context: Context) {
    var status by mutableStateOf("Bereit zur Suche")
    var devices by mutableStateOf(emptyList<Pair<String,BluetoothDevice>>())
    private var scan: ScanCallback? = null
    private var scanner: BluetoothLeScanner? = null
    private var gatt: BluetoothGatt? = null
    private val handler = Handler(Looper.getMainLooper())

    var active by mutableStateOf(false)
        private set
    var ready by mutableStateOf(false)
        private set
    internal var readings by mutableStateOf(emptyList<Measurement>())
    internal var powerHistory by mutableStateOf(emptyList<PowerSample>())
        private set
    internal var modules by mutableStateOf(ModuleReadings())
        private set
    var updated by mutableStateOf("")
    var scanned by mutableStateOf("")
    var moduleRequest by mutableStateOf(false)
        private set
    private var moduleRequestId = 0
    private var job: Job? = null
    private var rx: BluetoothGattCharacteristic? = null
    private var tx: BluetoothGattCharacteristic? = null
    private class Request {
        val prompt = Prompt()
        val written = CompletableDeferred<Unit>()
        val reply = CompletableDeferred<String>()
    }
    private var pending: Request? = null
    private val deadline = Runnable { stop("Zeitüberschreitung beim Verbinden") }

    fun requestModules() {
        if (!ready || moduleRequest) return
        clearModuleScan()
        moduleRequest = true
    }

    fun clearModuleScan() {
        moduleRequestId++
        moduleRequest = false
        modules = ModuleReadings()
        scanned = ""
    }

    fun stop(message: String = "Verbindung beendet") {
        job?.cancel()
        job = null
        pending = null
        rx = null
        tx = null
        active = false
        ready = false
        clearModuleScan()
        readings = emptyList()
        powerHistory = emptyList()
        updated = ""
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
        active = true
        devices = emptyList()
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
                    if (code != BluetoothGatt.GATT_SUCCESS) stop("Dienstsuche fehlgeschlagen · $code")
                    else if (!runCatching { subscribe(client) }.getOrDefault(false))
                        stop("Kein kompatibler BLE-Kanal für ELM327")
                }
            }

            override fun onDescriptorWrite(client: BluetoothGatt, descriptor: BluetoothGattDescriptor, code: Int) {
                handler.post {
                    if (gatt !== client || job != null) return@post
                    handler.removeCallbacks(deadline)
                    if (code != BluetoothGatt.GATT_SUCCESS) stop("Benachrichtigungen fehlgeschlagen · $code")
                    else begin(client)
                }
            }

            override fun onCharacteristicWrite(client: BluetoothGatt, c: BluetoothGattCharacteristic, code: Int) {
                handler.post {
                    if (gatt !== client || tx !== c) return@post
                    if (code == BluetoothGatt.GATT_SUCCESS) pending?.written?.complete(Unit)
                    else stop("Übertragung fehlgeschlagen · $code")
                }
            }

            override fun onCharacteristicChanged(client: BluetoothGatt, c: BluetoothGattCharacteristic) {
                receive(client,c,c.value?.copyOf() ?: return)
            }

            override fun onCharacteristicChanged(client: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
                receive(client,c,value)
            }
        }
        gatt = runCatching { device.connectGatt(context,false,callback,BluetoothDevice.TRANSPORT_LE) }.getOrNull()
        if (gatt == null) stop("Verbindung nicht möglich")
        else handler.postDelayed(deadline,15000)
    }

    private fun receive(client: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
        handler.post {
            if (gatt !== client || rx !== c) return@post
            val request = pending ?: return@post
            try {
                request.prompt.append(value)?.let { request.reply.complete(it) }
            } catch (_: IllegalStateException) { stop("ELM-Antwort zu lang") }
        }
    }

    private fun subscribe(client: BluetoothGatt): Boolean {
        fun id(short:String) = UUID.fromString(if (short.length==4) "0000$short-0000-1000-8000-00805f9b34fb"
            else "6e40000$short-b5a3-f393-e0a9-e50e24dcca9e")
        val profiles = listOf(
            Triple("fff0",listOf("fff1"),listOf("fff2","fff1")),
            Triple("ffe0",listOf("ffe1"),listOf("ffe2","ffe1")),
            Triple("18f0",listOf("2af0","2af1"),listOf("2af1","2af0")),
            Triple("1",listOf("3"),listOf("2"))
        )
        for ((service,inputs,outputs) in profiles) {
            val uart = client.getService(id(service)) ?: continue
            val input = inputs.mapNotNull { uart.getCharacteristic(id(it)) }
                .firstOrNull { it.properties and (PROPERTY_NOTIFY or PROPERTY_INDICATE) != 0 } ?: continue
            val output = outputs.mapNotNull { uart.getCharacteristic(id(it)) }
                .firstOrNull { it.properties and (PROPERTY_WRITE or PROPERTY_WRITE_NO_RESPONSE) != 0 } ?: continue
            val descriptor = input.getDescriptor(id("2902")) ?: continue
            if (!client.setCharacteristicNotification(input,true)) continue
            rx = input
            tx = output
            descriptor.value = if (input.properties and PROPERTY_NOTIFY != 0) BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            return client.writeDescriptor(descriptor)
        }
        return false
    }

    private suspend fun exchange(client: BluetoothGatt, command: String): String = withTimeout(6000L) {
        check(gatt === client && pending == null)
        val output = checkNotNull(tx)
        val request = Request()
        pending = request
        try {
            output.writeType = if (output.properties and PROPERTY_WRITE != 0) WRITE_TYPE_DEFAULT else WRITE_TYPE_NO_RESPONSE
            output.value = (command+"\r").toByteArray(Charsets.US_ASCII)
            check(client.writeCharacteristic(output)) { "ELM-Befehl fehlgeschlagen" }
            request.written.await()
            request.reply.await()
        } finally { pending = null }
    }

    private fun begin(client: BluetoothGatt) {
        fun time() = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
        job = CoroutineScope(Dispatchers.Main).launch {
            try {
                status = "ELM327 wird eingerichtet …"
                val session = ObdSession { exchange(client,it) }
                session.initialize()
                ready = true
                while (isActive) {
                    if (moduleRequest) {
                        val requestId = moduleRequestId
                        fun stillRequested() = moduleRequest && requestId == moduleRequestId
                        status = "Batteriemessung läuft …"
                        session.readModules(::stillRequested) { modules = it }
                        if (stillRequested()) {
                            scanned = time()
                            moduleRequest = false
                        }
                    }
                    readings = session.snapshot { i,n -> status = "Polestar 2 · Abfrage $i/$n" }
                    powerHistory = powerHistory.recordPower(
                        SystemClock.elapsedRealtime(), readings.firstOrNull { it.name == HV_POWER_NAME }?.value
                    )
                    updated = time()
                    val count = readings.count { it.name != "Adapter" && it.value != null }
                    status = if (count == 0) "ELM bereit · keine Fahrzeugwerte" else "$count Fahrzeugwerte · verbunden"
                    for (tick in 1..50) {
                        if (moduleRequest) break
                        delay(100)
                    }
                }
            } catch (_: TimeoutCancellationException) {
                stop("Keine ELM-Antwort · erneut verbinden")
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                stop(e.message ?: "ELM-Fehler")
            } catch (_: Exception) { stop("BLE-Verbindung fehlgeschlagen") }
        }
    }
}
