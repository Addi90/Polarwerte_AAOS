package de.polarwerte.explorer

internal data class DrivingData(
    val charge: String, val discharge: String, val temperature: String,
    val average: Boolean, val bms: String, val displayed: String, val stale: Boolean
)

internal fun drivingData(readings: List<Measurement>, rows: List<Row>, now: Long): DrivingData {
    val byName = readings.associateBy { it.name }
    var stale = false
    fun fresh(name: String): Measurement? {
        val sample = byName[name] ?: return null
        if (sample.stale(now)) {
            stale = true
            return null
        }
        return sample.takeIf { it.value?.isFinite() == true }
    }
    val hottest = fresh(ObdLabel.MAX_TEMP)
    val average = fresh(ObdLabel.AVG_TEMP)?.value ?: rows.firstOrNull {
        it.name == "EV_BATTERY_AVERAGE_TEMPERATURE" && it.state == State.OK &&
            it.numeric?.isFinite() == true && (it.sampledMs == 0L || now - it.sampledMs <= 30_000L)
    }?.numeric
    // Neither SoC is interchangeable with AAOS energy divided by usable capacity.
    return DrivingData(
        charge = fresh(ObdLabel.CHARGE_LIMIT)?.display() ?: "—",
        discharge = fresh(ObdLabel.DISCHARGE_LIMIT)?.display() ?: "—",
        temperature = hottest?.display() ?: average?.let { compact(it, "°C") } ?: "—",
        average = hottest == null && average != null,
        bms = fresh("HV-Ladestand")?.display() ?: "—",
        displayed = fresh("Tacho-Ladestand")?.display() ?: "—",
        stale = stale
    )
}
