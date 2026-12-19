package de.polarwerte.explorer

import android.Manifest.permission.*
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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

    private val prefs = context.getSharedPreferences("obd", Context.MODE_PRIVATE)
    internal val address get() = prefs.getString("session", null)
    internal var owner: ObdService? = null
    internal var waiting by mutableStateOf(false)
    // The incoming activity can start before the outgoing one stops.
    private var visibleScreens = 0
    internal val visible get() = visibleScreens > 0
    internal var mapGeneration by mutableIntStateOf(0)
        private set
    val active get() = connecting || waiting
    private var connecting by mutableStateOf(false)
    internal fun permitted() = blePermissions.all {
        context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    fun connect(device: BluetoothDevice) {
        if (!permitted()) return disconnect("Bluetooth-Zugriff fehlt")
        stop(keepHistory = true)
        prefs.edit().putString("session", device.address).apply()
        resumeSession()
    }

    fun resumeSession() {
        if (address == null || active) return
        if (!permitted()) return disconnect("Bluetooth-Zugriff fehlt")
        waiting = true
        status = "OBD2 wird gestartet …"
        try {
            context.startForegroundService(Intent(context, ObdService::class.java))
        } catch (_: RuntimeException) {
            disconnect("Hintergrunddienst nicht verfügbar")
        }
    }

    fun disconnect(message: String = "Verbindung beendet") {
        prefs.edit().remove("session").apply()
        owner?.cancelRetry()
        owner = null
        stop(message)
        context.stopService(Intent(context, ObdService::class.java))
    }

    private fun lost(message: String) {
        stop(message, keepHistory = true)
        if (address != null) owner?.schedule(message)
    }

    internal fun show() {
        visibleScreens++
        mapGeneration++
    }

    internal fun hide() {
        visibleScreens = (visibleScreens - 1).coerceAtLeast(0)
        if (visible) return
        clearModuleScan()
        if (scan != null) stop("Suche beendet", keepHistory = true)
    }
    var ready by mutableStateOf(false)
        private set
    internal var readings by mutableStateOf(emptyList<Measurement>())
    internal var thermalHistory by mutableStateOf(emptyList<ThermalPoint>())
        private set
    internal var powerHistory by mutableStateOf(emptyList<PowerSample>())
        private set
    internal fun recordFallback(rows: List<Row>) {
        val now = SystemClock.elapsedRealtime()
        if (readings.any { it.name == HV_POWER_NAME && it.value != null && !it.stale(now) }) return
        val row = rows.firstOrNull { it.name == "EV_BATTERY_INSTANTANEOUS_CHARGE_RATE" && it.state == State.OK } ?: return
        val stamp = row.sampledMs.takeIf { it > 0 } ?: now
        if (now - stamp > 10_000 || stamp <= (powerHistory.lastOrNull()?.timestampMs ?: -1L)) return
        powerHistory = powerHistory.recordPower(stamp, row.numeric?.unaryMinus())
    }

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
    private val deadline = Runnable { lost("Zeitüberschreitung beim Verbinden") }

    fun requestModules() {
        if (!visible || !ready || moduleRequest) return
        clearModuleScan()
        moduleRequest = true
    }

    fun clearModuleScan() {
        moduleRequestId++
        moduleRequest = false
        modules = ModuleReadings()
        scanned = ""
    }

    internal fun stop(message: String = "Verbindung beendet", keepHistory: Boolean = false) {
        job?.cancel()
        job = null
        pending = null
        rx = null
        tx = null
        connecting = false
        waiting = false
        ready = false
        clearModuleScan()
        readings = emptyList()
        thermalHistory = emptyList()
        if (!keepHistory) powerHistory = emptyList()
        updated = ""
        handler.removeCallbacksAndMessages(null)
        scan?.let { runCatching { scanner?.stopScan(it) } }
        scan = null
        runCatching { gatt?.close() }
        gatt = null
        status = message
    }

    fun start() {
        if (active) return
        stop(keepHistory = true)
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
            handler.postDelayed({ stop("${devices.size} Geräte gefunden", keepHistory = true) }, 10000)
        } catch (_: RuntimeException) { stop("BLE-Suche auf diesem System nicht möglich") }
    }

    internal fun open(device: BluetoothDevice) {
        stop("Prüfe GATT-Dienste …", keepHistory = true)
        connecting = true
        devices = emptyList()
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(client: BluetoothGatt, code: Int, state: Int) {
                handler.post {
                    if (gatt !== client) return@post
                    if (code != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED)
                        lost("Verbindung beendet · $code")
                    else if (state == BluetoothProfile.STATE_CONNECTED && !runCatching { client.discoverServices() }.getOrDefault(false))
                        lost("Dienstsuche nicht möglich")
                }
            }
            override fun onServicesDiscovered(client: BluetoothGatt, code: Int) {
                handler.post {
                    if (gatt !== client) return@post
                    if (code != BluetoothGatt.GATT_SUCCESS) lost("Dienstsuche fehlgeschlagen · $code")
                    else if (!runCatching { subscribe(client) }.getOrDefault(false))
                        disconnect("Kein kompatibler BLE-Kanal für ELM327")
                }
            }

            override fun onDescriptorWrite(client: BluetoothGatt, descriptor: BluetoothGattDescriptor, code: Int) {
                handler.post {
                    if (gatt !== client || job != null) return@post
                    handler.removeCallbacks(deadline)
                    if (code != BluetoothGatt.GATT_SUCCESS) lost("Benachrichtigungen fehlgeschlagen · $code")
                    else begin(client)
                }
            }

            override fun onCharacteristicWrite(client: BluetoothGatt, c: BluetoothGattCharacteristic, code: Int) {
                handler.post {
                    if (gatt !== client || tx !== c) return@post
                    if (code == BluetoothGatt.GATT_SUCCESS) pending?.written?.complete(Unit)
                    else lost("Übertragung fehlgeschlagen · $code")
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
        if (gatt == null) lost("Verbindung nicht möglich")
        else handler.postDelayed(deadline,15000)
    }

    private fun receive(client: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
        handler.post {
            if (gatt !== client || rx !== c) return@post
            val request = pending ?: return@post
            try {
                request.prompt.append(value)?.let { request.reply.complete(it) }
            } catch (_: IllegalStateException) { lost("ELM-Antwort zu lang") }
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

    private suspend fun exchange(client: BluetoothGatt, command: String): String = withTimeout(10000L) {
        check(gatt === client && pending == null)
        val output = checkNotNull(tx)
        val request = Request()
        pending = request
        try {
            output.writeType = if (output.properties and PROPERTY_WRITE != 0) WRITE_TYPE_DEFAULT else WRITE_TYPE_NO_RESPONSE
            output.value = (command+"\r").toByteArray(Charsets.US_ASCII)
            check(client.writeCharacteristic(output)) { "ELM-Befehl fehlgeschlagen" }
            request.written.await()
            // A late ELM prompt belongs to this request. Never resend into a busy channel.
            withTimeoutOrNull(6000L) { request.reply.await() } ?: run {
                status = "Warte auf verspätete ELM-Antwort …"
                request.reply.await()
            }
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
                owner?.connected()
                val power = context.getSystemService(PowerManager::class.java)
                val plan = PollPlan()
                val latest = linkedMapOf<String, Measurement>()
                var nextPower = 0L
                suspend fun refresh(names: Set<String>) {
                    val batch = session.snapshot(names, SystemClock::elapsedRealtime) { _, _ -> }
                    batch.forEach { latest[it.name] = it }
                    readings = latest.values.toList()
                    batch.firstOrNull { it.name == ObdLabel.HEATER }?.let {
                        thermalHistory = thermalHistory.recordThermal(readings, it.sampledMs)
                    }
                    batch.firstOrNull { it.name == HV_POWER_NAME }?.let {
                        powerHistory = powerHistory.recordPower(it.sampledMs, it.value)
                        nextPower = it.sampledMs + 1500L
                    }
                    updated = time()
                    owner?.stable()
                    val count = readings.count { it.name != "Adapter" && it.value != null }
                    status = if (count == 0) "ELM bereit · keine Fahrzeugwerte" else "$count Fahrzeugwerte · verbunden"
                }
                while (isActive) {
                    if (!power.isInteractive) {
                        status = "Messung pausiert"
                        delay(2000)
                        continue
                    }
                    if (moduleRequest) {
                        val requestId = moduleRequestId
                        fun stillRequested() = moduleRequest && requestId == moduleRequestId && power.isInteractive
                        status = "Batteriemessung läuft …"
                        session.readModules(::stillRequested, between = {
                            if (SystemClock.elapsedRealtime() >= nextPower)
                                refresh(setOf("HV-Spannung", "HV-Strom"))
                        }) { modules = it }
                        if (stillRequested()) {
                            scanned = time()
                            moduleRequest = false
                        }
                    }
                    val batch = plan.next(SystemClock.elapsedRealtime(), !visible)
                    if (batch.isNotEmpty() && power.isInteractive) refresh(batch)
                    delay(if (visible) 150L else 750L)
                }
            } catch (_: TimeoutCancellationException) {
                lost("Keine ELM-Antwort")
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                if (e.message?.startsWith("ELM unterstützt") == true) disconnect(e.message!!)
                else lost(e.message ?: "ELM-Fehler")
            } catch (_: Exception) { lost("BLE-Verbindung fehlgeschlagen") }
        }
    }
}
