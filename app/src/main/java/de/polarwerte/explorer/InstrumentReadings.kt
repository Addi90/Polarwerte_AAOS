package de.polarwerte.explorer

internal enum class Instrument { NUMBER, BATTERY, POWER, LIMIT, TEMPERATURE }

internal data class Dial(
    val label: String, val reading: String, val note: String = "",
    val blue: Boolean = false, val instrument: Instrument = Instrument.NUMBER
)

internal fun dials(tab: CarTab, samples: List<Measurement>, rows: List<Row>, now: Long, history: List<ThermalPoint> = emptyList()): List<Dial> {
    val v = DashboardValues(rows, samples, now)
    val data = drivingData(samples, rows, now)
    fun system(id: String) = v.aaos(id).value
    fun obd(name: String) = v.metric(name).value
    val bms = Dial("SoC · BMS", data.bms, "Anzeige ${data.displayed}", instrument = Instrument.BATTERY)
    val energy = energyReport(samples, rows, history, now)
    val heaterNote = energy.heater?.let { "HV-Heizung ${compact(it, "kW")}" }.orEmpty()
    val signedPower = v.power
    val direction = when {
        signedPower == null || !signedPower.isFinite() -> ""
        signedPower < 0.0 -> "In den Akku"
        signedPower > 0.0 -> "Aus dem Akku"
        else -> "Kein Leistungsfluss"
    }
    val power = Dial("Akkuleistung", v.batteryPower().value, listOf(direction, heaterNote).filter { it.isNotBlank() }.joinToString(" · "),
        blue = (signedPower ?: 0.0) < 0, instrument = Instrument.POWER)
    // Keep the related readings together for the driving display.
    return when (tab) {
        CarTab.LIMITS -> listOf(
            bms, power,
            Dial("Max. Laden", data.charge, if (energy.heatingLikely) energy.status else "", blue = true, instrument = Instrument.LIMIT),
            Dial("Max. Fahren", data.discharge, instrument = Instrument.LIMIT),
            Dial("Akku-Temp.", data.temperature, when {
                data.temperature == "—" -> ""
                data.average -> if (v.sample(ObdLabel.AVG_TEMP) != null) "Ø OBD2" else "Ø AAOS"
                else -> "Maximum"
            }, instrument = Instrument.TEMPERATURE),
            Dial("Reichweite", system("RANGE_REMAINING"))
        )
        CarTab.BATTERY -> listOf(
            bms, power,
            Dial("HV-Spannung", obd("HV-Spannung"), "HV-Strom ${obd("HV-Strom")}"),
            Dial("Energie", system("EV_BATTERY_LEVEL"), "von ${system("EV_CURRENT_BATTERY_CAPACITY")}"),
            Dial("Gesundheit", obd("Gesundheit (SoH)"), "SoH", instrument = Instrument.BATTERY),
            Dial("Kühlmittel", obd("Kühlmittel"), "Ausl. ${obd("Kühlmittel Auslass")}", instrument = Instrument.TEMPERATURE)
        )
        CarTab.AUX -> listOf(
            Dial("Spannung", obd("12 V · Spannung")), Dial("Strom", obd("12 V · Strom")),
            Dial("Temperatur", obd("12 V · Temperatur"), instrument = Instrument.TEMPERATURE),
            Dial("Ladestand", obd("12 V · Ladestand"), instrument = Instrument.BATTERY)
        )
        CarTab.DRIVE -> listOf(
            power,
            Dial("Tempo", v.speed().value, "Stufe ${system("GEAR_SELECTION")}"),
            Dial("Reichweite", system("RANGE_REMAINING"), "Ges. ${obd("Kilometerstand")}"),
            Dial("Drehzahl", obd("Drehzahl hinten"), "Hinten"),
            Dial("Drehmoment", obd("Drehmoment vorn"), "Vorn"),
            Dial("Wicklung 1", obd("Wicklung 1 hinten"), "Nr. 2 · ${obd("Wicklung 2 hinten")}", instrument = Instrument.TEMPERATURE)
        )
    }
}
