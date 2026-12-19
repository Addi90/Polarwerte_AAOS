package de.polarwerte.explorer

import android.car.Car
import android.car.drivingstate.CarUxRestrictionsManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*

class PolarCarService : CarAppService() {
    // Retain the AndroidX signer list for AAOS 10/11 hosts without TEMPLATE_RENDERER.
    @android.annotation.SuppressLint("PrivateResource")
    override fun createHostValidator(): HostValidator = HostValidator.Builder(this)
        .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample).build()

    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = PolarScreen(carContext)
    }
}

// Default to restricted until the display's UX manager confirms parked use.
internal class Restrictions(private val context: Context, private val changed: (Boolean) -> Unit) {
    private var car: Car? = null
    private var ux: CarUxRestrictionsManager? = null
    private var generation = 0
    fun start() {
        val token = ++generation
        car = runCatching {
            Car.createCar(context, null, Car.CAR_WAIT_TIMEOUT_DO_NOT_WAIT) { client, ready ->
                if (token != generation) return@createCar
                if (!ready) {
                    ux = null
                    changed(true)
                    return@createCar
                }
                runCatching {
                    val manager = client.getCarManager(Car.CAR_UX_RESTRICTION_SERVICE) as CarUxRestrictionsManager
                    ux = manager
                    manager.registerListener {
                        if (token == generation && ux === manager) changed(it.isRequiresDistractionOptimization)
                    }
                    changed(manager.currentCarUxRestrictions?.isRequiresDistractionOptimization ?: true)
                }.onFailure { changed(true) }
            }
        }.getOrNull()
        if (car == null) changed(true)
    }

    fun stop() {
        generation++
        runCatching { ux?.unregisterListener() }
        ux = null
        runCatching { car?.disconnect() }
        car = null
    }
}

private class PolarScreen(context: CarContext) : Screen(context), DefaultLifecycleObserver {
    private val app = context.applicationContext as PolarApp
    private val probe = app.probe
    private var parked = false
    private var selected = CarTab.LIMITS
    // CarContext is the renderer's virtual display. Read restrictions for the vehicle display.
    private val restrictions = Restrictions(app) { restricted ->
        parked = !restricted
        update()
    }
    private var rows = emptyList<Row>()
    private var refresh: Job? = null
    private var last: Panel? = null

    init { lifecycle.addObserver(this) }

    override fun onStart(owner: LifecycleOwner) {
        probe.show()
        if (!app.demo) probe.resumeSession()
        restrictions.start()
        refresh = lifecycleScope.launch {
            val reader = CarReader(app)
            try {
                while (isActive) {
                    update()
                    if (!app.demo) rows = withContext(Dispatchers.IO) {
                        runCatching { reader.snapshot() }.getOrElse { reader.close(); emptyList() }
                    }
                    delay(1000)
                }
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { reader.close() }
            }
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        refresh?.cancel()
        restrictions.stop()
        parked = false
        rows = emptyList()
        probe.hide()
    }

    private fun current(): Panel {
        val samples = if (app.demo) demoMeasurements else probe.readings
        val system = if (app.demo) demoRows(0) else rows
        val now = SystemClock.elapsedRealtime()
        val status = when {
            app.demo -> "Demo"
            !probe.active -> "OBD2 getrennt"
            !probe.ready -> "Verbindungsaufbau"
            samples.any { it.stale(now) } -> "Daten veraltet"
            else -> "OBD2"
        }
        return Panel(selected, dials(selected, samples, system, now, probe.thermalHistory), status, parked)
    }

    private fun update() {
        if (last != current()) invalidate()
    }

    private fun open(page: DashboardPage) {
        if (parked) carContext.startActivity(Intent(carContext, MainActivity::class.java)
            .putExtra("page", page.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onGetTemplate(): Template {
        val panel = current()
        last = panel
        return if (carContext.carAppApiLevel >= 6) {
            tabbedPanel(app, panel, { selected = it; update() },
                valueFirst = carContext.carAppApiLevel >= 7, open = ::open)
        } else panelTemplate(app, panel, ::open)
    }
}
