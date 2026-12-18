package de.polarwerte.explorer

import android.content.ContentValues
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private val reader by lazy { CarReader(applicationContext) }
    private val worker = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val probe by lazy { (application as PolarApp).probe }
    private var demo: Boolean
        get() = (application as PolarApp).demo
        set(value) { (application as PolarApp).demo = value }
    private val restrictions = Restrictions(this) { if (it) finish() }
    private var rows by mutableStateOf(emptyList<Row>())
    private var status by mutableStateOf("Verbindung wird aufgebaut …")
    private var poll: Job? = null
    private var started = false
    override fun onStart() {
        super.onStart()
        restrictions.start()
        started = true
        probe.show()
        if (!demo) probe.resumeSession()
        monitor()
    }
    override fun onStop() {
        restrictions.stop()
        started = false
        poll?.cancel()
        worker.executor.execute { reader.close() }
        probe.hide()
        rows = emptyList()
        super.onStop()
    }
    override fun onDestroy() { worker.close(); super.onDestroy() }

    private fun monitor() {
        poll?.cancel()
        if (!started) return
        val simulated = demo
        if (simulated) {
            // Demo telemetry does not depend on the vehicle service finishing a pending read.
            rows = demoRows(0)
            worker.executor.execute { reader.close() }
        }
        poll = lifecycleScope.launch {
            var tick = 0
            while (isActive) {
                try {
                    rows = if (simulated) demoRows(tick++) else withContext(worker) { reader.snapshot() }
                    if (!simulated) probe.recordFallback(rows)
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


    private var directMap = false
    private var page by mutableStateOf(DashboardPage.OVERVIEW)
    private var result by mutableStateOf("")
    private val carRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        worker.executor.execute { reader.invalidate() }
        monitor()
    }
    private val bleRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (!hasBleAccess()) probe.disconnect("Berechtigung fehlt. Bitte Bluetooth-Zugriff erlauben.")
        else if (started && !demo && page == DashboardPage.MENU) probe.start()
    }
    private fun hasBleAccess() = blePermissions.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        savedInstanceState?.let { demo = it.getBoolean("demo") }
        val requested = DashboardPage.entries.firstOrNull { it.name == intent.getStringExtra("page") }
        directMap = savedInstanceState?.getBoolean("directMap") ?: (requested == DashboardPage.BATTERY_MAP)
        page = DashboardPage.entries.firstOrNull { it.name == savedInstanceState?.getString("dashboardPage") }
            ?: requested ?: DashboardPage.OVERVIEW
        setContent {
            PolarTheme {
                Dashboard(page, demo, rows, status, result, probe,
                    onPage = {
                        if (directMap && page == DashboardPage.BATTERY_MAP && it == DashboardPage.BATTERY) {
                            finish()
                        } else {
                            if (it != DashboardPage.MENU && it != DashboardPage.BATTERY_MAP) directMap = false
                            page = it
                        }
                    },
                    toggleDemo = { probe.disconnect(); demo = !demo; rows = emptyList(); result = ""; monitor() },
                    requestCar = { carRequest.launch(carPermissions.toTypedArray()) },
                    scan = ::scan,
                    save = ::save,
                    openDriving = ::finish)
            }
        }
    }

    private fun scan() {
        val permissions = blePermissions.toMutableList()
        if (android.os.Build.VERSION.SDK_INT >= 33) permissions.add(android.Manifest.permission.POST_NOTIFICATIONS)
        val missing = permissions.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) probe.start() else bleRequest.launch(missing.toTypedArray())
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("demo",demo)
        outState.putBoolean("directMap",directMap)
        outState.putString("dashboardPage",page.name)
        super.onSaveInstanceState(outState)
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
