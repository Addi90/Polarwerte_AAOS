package de.polarwerte.explorer

import kotlin.math.abs

internal data class ThermalPoint(
    val time: Long, val heater: Double?, val inlet: Double?, val limit: Double?
)

internal fun List<ThermalPoint>.recordThermal(samples: List<Measurement>, time: Long): List<ThermalPoint> {
    val last = lastOrNull()
    if (last != null && time <= last.time) return this
    // A long gap ends the observation window. Never integrate over sleep or a module scan.
    val recent = if (last != null && time - last.time > 15_000) emptyList()
        else dropWhile { time - it.time > 600_000 }
    fun value(name: String) = samples.firstOrNull { it.name == name && !it.stale(time) }?.value
    return recent + ThermalPoint(time, value(ObdLabel.HEATER), value("Kühlmittel"), value(ObdLabel.CHARGE_LIMIT))
}

internal data class EnergyReport(
    val heater: Double?, val request: Double?, val pump: Double?, val temperature: Double?,
    val inlet: Double?, val outlet: Double?, val limit: Double?, val net: Double?,
    val rest: Double?, val connected: Boolean?, val history: List<ThermalPoint>
) {
    val seconds = ((history.lastOrNull()?.time ?: 0L) - (history.firstOrNull()?.time ?: 0L)) / 1000
    private fun change(current: Double?, start: Double?) =
        if (seconds >= 60 && current != null && start != null) current - start else null
    val gain = change(limit, history.firstOrNull()?.limit)
    val rise = change(inlet, history.firstOrNull()?.inlet)
    private val active = history.takeLastWhile { (it.heater ?: 0.0) >= 0.5 }
    private val startOfHeating = active.firstOrNull { it.inlet != null }
    val heatingLikely = heater != null && heater >= 0.5 && (pump ?: 0.0) > 0 &&
        inlet != null && outlet != null && inlet > outlet &&
        startOfHeating?.inlet != null && inlet - startOfHeating.inlet >= 1.0 &&
        active.last().time - startOfHeating.time >= 60_000
    val status get() = when {
        heater == null -> "Heizleistung unbekannt"
        heater == 0.0 -> "HV-Heizung aus"
        heatingLikely -> "Akku wird vermutlich erwärmt"
        else -> "HV-Heizung aktiv"
    }
    val heaterEnergy = if (history.size < 2 || history.any { it.heater == null }) null else
        history.zipWithNext().sumOf { (a,b) -> (a.heater!! + b.heater!!) * (b.time - a.time) / 7_200_000.0 }
}

internal fun energyReport(samples: List<Measurement>, rows: List<Row>, points: List<ThermalPoint>, now: Long): EnergyReport {
    val values = DashboardValues(rows, samples, now)
    val heater = values.sample(ObdLabel.HEATER)
    val stamp = samples.firstOrNull { it.name == ObdLabel.HEATER }?.sampledMs
    val powerTime = if (values.sample(HV_POWER_NAME) != null)
        samples.firstOrNull { it.name == HV_POWER_NAME }?.sampledMs
        else rows.firstOrNull { it.name == "EV_BATTERY_INSTANTANEOUS_CHARGE_RATE" }?.sampledMs
    val connected = rows.firstOrNull { it.name == "EV_CHARGE_PORT_CONNECTED" && it.state == State.OK }?.flag
    val net = values.power
    // External power and regeneration make a load breakdown from net battery power ambiguous.
    val rest = if (connected == false && net != null && heater != null && net >= heater &&
        stamp != null && powerTime != null && abs(stamp - powerTime) <= 3000) net - heater else null
    val average = values.sample(ObdLabel.AVG_TEMP) ?: rows.firstOrNull {
        it.name == "EV_BATTERY_AVERAGE_TEMPERATURE" && it.state == State.OK && now - it.sampledMs <= 30_000
    }?.numeric
    return EnergyReport(heater, values.sample(ObdLabel.REQUEST), values.sample(ObdLabel.PUMP), average,
        values.sample("Kühlmittel"), values.sample("Kühlmittel Auslass"), values.sample(ObdLabel.CHARGE_LIMIT),
        net, rest, connected, points.takeIf { it.isNotEmpty() && now - it.last().time <= 15_000 }.orEmpty())
}

// A standalone winter scenario for the Energy tab. No live telemetry enters the example.
internal val winterExample = EnergyReport(5.8, 6.0, 2352.0, 14.2, 32.4, 27.1, 104.0,
    7.25, 1.45, false, (0..120).map {
        ThermalPoint(it * 5000L, if (it < 20) 1.8 + it * 0.2 else if (it in 60..95) 4.2 else 5.8,
            12.4 + it / 6.0, 68 + 36 * (it / 120.0) * (it / 120.0))
    })
