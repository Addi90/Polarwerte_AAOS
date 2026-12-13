package de.polarwerte.explorer

import android.content.ContentValues
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private val reader by lazy { CarReader(applicationContext) }
    private val worker = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val probe by lazy { BleProbe(applicationContext) }
    private var page by mutableIntStateOf(0)
    private var demo by mutableStateOf(false)
    private var rows by mutableStateOf(emptyList<Row>())
    private var status by mutableStateOf("Verbindung wird aufgebaut …")
    private var result by mutableStateOf("")
    private var poll: Job? = null
    private var started = false
    private val carRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        monitor()
    }
    private val bleRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasBleAccess() && started && page == 2) probe.start()
        else probe.stop("Berechtigung fehlt. Bitte Bluetooth-Zugriff erlauben.")
    }
    private fun hasBleAccess() = blePermissions.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        demo = savedInstanceState?.getBoolean("demo") ?: false
        page = savedInstanceState?.getInt("page") ?: 0
        setContent {
            PolarTheme {
                Explorer(page, demo, rows, status, result, probe,
                    onPage = { if (page == 2) probe.stop(); page = it; result = "" },
                    toggleDemo = { demo = !demo; rows = emptyList(); result = ""; monitor() },
                    requestCar = { carRequest.launch(carPermissions.toTypedArray()) },
                    scan = { if (hasBleAccess()) probe.start() else bleRequest.launch(blePermissions.toTypedArray()) },
                    save = ::save)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("demo",demo)
        outState.putInt("page",page)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() { super.onStart(); started = true; monitor() }
    override fun onStop() {
        started = false
        poll?.cancel()
        worker.executor.execute { reader.close() }
        probe.stop()
        rows = emptyList()
        super.onStop()
    }
    override fun onDestroy() { worker.close(); super.onDestroy() }

    private fun monitor() {
        poll?.cancel()
        if (!started) return
        val simulated = demo
        poll = lifecycleScope.launch {
            if (simulated) withContext(worker) { reader.close() }
            var tick = 0
            while (isActive) {
                try {
                    rows = if (simulated) demoRows(tick++) else withContext(worker) { reader.snapshot() }
                    status = if (simulated) "Demo · simulierte Werte" else "Fahrzeug · Android Automotive"
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) {
                    rows = emptyList()
                    status = "Fahrzeugdienst nicht erreichbar · erneuter Versuch …"
                    withContext(worker) { reader.close() }
                }
                delay(if (rows.isEmpty()) 4000 else 1000)
            }
        }
    }

    private fun save(json: Boolean) {
        val data = rows
        val simulated = demo
        val ext = if (json) "json" else "csv"
        val file = "Polarwerte-${if (simulated) "Demo" else "AAOS"}-${System.currentTimeMillis()}.$ext"
        lifecycleScope.launch {
            result = withContext(Dispatchers.IO) {
                runCatching {
                    val fields = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME,file)
                        put(MediaStore.Downloads.MIME_TYPE,if (json) "application/json" else "text/csv")
                        put(MediaStore.Downloads.IS_PENDING,1)
                    }
                    val uri = checkNotNull(contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,fields))
                    try {
                        checkNotNull(contentResolver.openOutputStream(uri)).bufferedWriter().use {
                            it.write(export(data,simulated,json))
                        }
                        fields.clear()
                        fields.put(MediaStore.Downloads.IS_PENDING,0)
                        check(contentResolver.update(uri,fields,null,null) > 0)
                    } catch (e: Exception) {
                        contentResolver.delete(uri,null,null)
                        throw e
                    }
                    "Gespeichert in Downloads · $file"
                }.getOrElse { "Lokaler Export fehlgeschlagen. Speicher prüfen." }
            }
        }
    }
}

@Composable
internal fun PolarTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = if (dark) darkColorScheme(background=Color(0xff1a1a1a), surface=Color(0xff2b2b2b),
        onSurface=Color.White, onBackground=Color.White, onSurfaceVariant=Color(0xffbbbbbb))
        else lightColorScheme(background=Color.White,surface=Color(0xffefefef),
            onSurface=Color.Black,onBackground=Color.Black,onSurfaceVariant=Color(0xff666666))
    MaterialTheme(colorScheme = colors, content = content)
}

private val orange = Color(0xffff7500)
private val ink @Composable get() = MaterialTheme.colorScheme.onBackground
private val muted @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
private fun Action(label: String, click: () -> Unit) {
    Row(Modifier.clickable(onClick=click).heightIn(min=76.dp).padding(horizontal=12.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Text(label, fontSize=20.sp,color=ink)
        Text("  →",fontSize=24.sp,color=ink)
    }
}

@Composable
internal fun Explorer(page: Int, demo: Boolean, rows: List<Row>, status: String, result: String, probe: BleProbe,
                     onPage: (Int)->Unit, toggleDemo: ()->Unit, requestCar: ()->Unit,
                     scan: ()->Unit, save: (Boolean)->Unit) {
    val columns = if (LocalConfiguration.current.screenWidthDp >= 660 && LocalConfiguration.current.fontScale <= 1.3f) 2 else 1
    val ok = rows.count { it.state == State.OK }
    val missing = rows.count { it.state == State.DENIED }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        .windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal=28.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
            Image(painterResource(R.drawable.signal),contentDescription=null,modifier=Modifier.size(44.dp))
            Spacer(Modifier.width(12.dp))
            Text("Polarwerte",color=ink,fontSize=30.sp,letterSpacing=(-1).sp,modifier=Modifier.weight(1f))
            Action(if (demo) "Zum Fahrzeug" else "Demo starten",toggleDemo)
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(if (demo || ok > 0) orange else muted))
            Text(if (demo) "Demo · simulierte Werte" else status, color=muted,fontSize=18.sp,
                modifier=Modifier.padding(start=12.dp))
        }
        Row(Modifier.padding(vertical=12.dp)) {
            listOf("Signale","Explorer","BLE","Export").forEachIndexed { index, name ->
                Column(Modifier.weight(1f).clickable { onPage(index) },horizontalAlignment=Alignment.CenterHorizontally) {
                    Box(Modifier.heightIn(min=76.dp),contentAlignment=Alignment.Center) {
                        Text(name,color=if (index==page) ink else muted,fontSize=20.sp)
                    }
                    Box(Modifier.fillMaxWidth().height(3.dp).background(if(index==page) orange else muted.copy(alpha=.25f)))
                }
            }
        }
        key(page,demo) {
            LazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(8.dp),
                contentPadding=PaddingValues(bottom=32.dp)) {
                if (page < 2) {
                    item {
                        Text(if(page==0) "Fahrzeugdaten" else "Eigenschaften",color=ink,fontSize=36.sp,letterSpacing=(-1).sp)
                        Text("$ok Messwerte · $missing ohne Freigabe · ${rows.count { it.state == State.META }} nur Metadaten",
                            color=muted,fontSize=18.sp,modifier=Modifier.padding(vertical=10.dp))
                        if (!demo && (missing>0 || rows.isEmpty())) Action("Zugriff anfragen",requestCar)
                        if (page==1) Text("Nicht sichtbar bedeutet, dass Android diese Eigenschaft der App derzeit nicht meldet. Zeitangaben in UTC.",
                            color=muted,fontSize=18.sp)
                    }
                    if (page == 1) {
                        items(rows,key={it.key}) { Reading(it,true) }
                    } else {
                        items(rows.filter { it.name in signals }.chunked(columns)) { pair ->
                            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                pair.forEach { row ->
                                    Box(Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colorScheme.surface)) {
                                        Reading(row,false)
                                    }
                                }
                                if (pair.size < columns) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else if (page == 2) {
                    item {
                        Text("Bluetooth LE",color=ink,fontSize=36.sp)
                        Text("Echter Verbindungstest, auch im Demomodus. Nur den eigenen Adapter auswählen. Es werden keine OBD-Befehle gesendet.",
                            color=muted,fontSize=18.sp,modifier=Modifier.padding(vertical=12.dp))
                        Text(probe.status,color=ink,fontSize=22.sp)
                        Action("Geräte suchen",scan)
                        Action("Test beenden") { probe.stop() }
                    }
                    itemsIndexed(probe.devices) { index, device ->
                        Action("${index+1} · ${device.first} prüfen") { probe.connect(device.second) }
                    }
                } else {
                    item {
                        Text("Momentaufnahme",color=ink,fontSize=36.sp)
                        Text("Speichert nur die ausgewählten Fahrzeugsignale und ihren Status lokal in Downloads. Ohne VIN, Standort, Bluetooth-Geräte oder herstellerspezifische Daten.",
                            color=muted,fontSize=19.sp,modifier=Modifier.padding(vertical=16.dp))
                        if (rows.isNotEmpty()) {
                            Action("JSON speichern") { save(true) }
                            Action("CSV speichern") { save(false) }
                        } else Text("Noch keine Signale.",color=ink)
                        Text(result,color=ink,fontSize=18.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Reading(row: Row, detail: Boolean) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(20.dp)) {
        Text(row.title,color=muted,fontSize=18.sp)
        Text(row.value.ifEmpty { row.state.label },fontSize=if(row.value.isEmpty()) 20.sp else 32.sp,color=ink)
        if (detail) {
            Text("${row.name} · ${row.hex}",color=muted,fontSize=16.sp)
            Text("Bereich ${row.area ?: "—"} · ${row.type} · ${row.rate}",color=muted,fontSize=16.sp)
            if (row.time.isNotEmpty()) Text(row.time,color=muted,fontSize=16.sp)
        }
    }
}
