package de.polarwerte.explorer

import java.util.Locale
import java.time.Instant

data class Signal(val name: String, val title: String, val unit: String, val permission: String,
                  val example: Any, val factor: Double = 1.0)

val signals = listOf(
    Signal("EV_BATTERY_LEVEL","Energie im Akku","kWh","ENERGY",54320f,.001),
    Signal("EV_BATTERY_INSTANTANEOUS_CHARGE_RATE","Laderate mit Vorzeichen","kW","ENERGY",12400000f,.000001),
    Signal("INFO_EV_BATTERY_CAPACITY","Nennkapazität","kWh","INFO",78000f,.001),
    Signal("EV_CURRENT_BATTERY_CAPACITY","Aktuelle Kapazität","kWh","ENERGY",75200f,.001),
    Signal("EV_CHARGE_PORT_CONNECTED","Ladekabel","","ENERGY_PORTS",true),
    Signal("EV_CHARGE_TIME_REMAINING","Restladezeit","min","ENERGY",3660,1.0/60),
    Signal("EV_BATTERY_AVERAGE_TEMPERATURE","Akkutemperatur","°C","ENERGY",25f),
    Signal("ENV_OUTSIDE_TEMPERATURE","Außentemperatur","°C","EXTERIOR_ENVIRONMENT",17f),
    Signal("RANGE_REMAINING","Reichweite","km","ENERGY",262000f,.001),
    Signal("PERF_VEHICLE_SPEED","Geschwindigkeit","km/h","SPEED",0f,3.6),
    Signal("GEAR_SELECTION","Fahrstufe","","POWERTRAIN",4),
    Signal("IGNITION_STATE","Zündung","","POWERTRAIN",4)
).associateBy { it.name }

internal fun compact(value: Double, unit: String): String {
    val digits = when (unit) {
        "km", "km/h", "min" -> 0
        "V", "kW", "kWh" -> if (kotlin.math.abs(value) < 20) 2 else 1
        else -> 1
    }
    val number = String.format(Locale.GERMANY, "%.${digits}f", value)
    val label = if (digits == 0) number else number.trimEnd('0').trimEnd(',')
    return "${if (label == "-0") "0" else label} $unit".trim()
}

fun Signal.format(raw: Any): String {
    if (raw is Boolean) return if (raw) "Verbunden" else "Getrennt"
    if (raw !is Number || !raw.toDouble().isFinite()) return "—"
    if (name == "GEAR_SELECTION") return mapOf(1 to "N", 2 to "R", 4 to "P", 8 to "D")[raw.toInt()] ?: raw.toString()
    if (name == "IGNITION_STATE") return listOf("Unbekannt","Gesperrt","Aus","Zubehör","Ein","Start").getOrNull(raw.toInt()) ?: raw.toString()
    return String.format(Locale.GERMANY, "%.2f %s", raw.toDouble()*factor, unit)
}

enum class State(val label: String) {
    OK("Messwert"), DENIED("Berechtigung fehlt"), ABSENT("Nicht sichtbar"),
    EMPTY("Derzeit nicht verfügbar"), META("Nur Metadaten"), ERROR("Lesefehler")
}

data class Row(val name: String, val id: Int?, val area: Int?, val type: String, val rate: String,
               val state: State, val value: String = "", val time: String = "", val numeric: Double? = null, val sampledMs: Long = 0L, val flag: Boolean? = null) {
    val title get() = signals[name]?.title ?: name
    val key get() = "$name/$id/$area"
    val hex get() = id?.let { "0x%08X".format(it) } ?: "—"
}

fun demoRows(tick: Int): List<Row> = signals.values.map { signal ->
    val raw = when (signal.name) {
        "EV_BATTERY_LEVEL" -> 54320.0 + tick * 3.4
        "EV_BATTERY_INSTANTANEOUS_CHARGE_RATE" -> 12400000.0 + 300000 * kotlin.math.sin(tick / 4.0)
        else -> signal.example
    }
    Row(signal.name,null,0,signal.example.javaClass.simpleName,"Demo · 1 Hz", State.OK,
        signal.format(raw),Instant.now().toString(), (raw as? Number)?.toDouble()?.times(signal.factor), flag = raw as? Boolean)
}

// An explicit allowlist keeps identifiers, vendor payloads and BLE addresses out of files.
fun export(rows: List<Row>, demo: Boolean, json: Boolean): String {
    val keys = listOf("source","property","id","area","type","rate","state","value","unit","timestampUTC")
    val records = rows.filter { it.name in signals }.map { row ->
        listOf(if (demo) "DEMO" else "AAOS",row.name,row.hex,row.area?.toString().orEmpty(),
            row.type,row.rate,row.state.name,row.value,signals.getValue(row.name).unit,row.time)
    }
    fun quote(text: String) = "\"" + text.replace("\\","\\\\").replace("\"","\\\"")
        .replace("\n","\\n").replace("\r","\\r").replace("\t","\\t") + "\""
    if (json) return records.joinToString(",\n","[\n","\n]") { row ->
        keys.zip(row).joinToString(",","{","}") { (k,v) -> quote(k)+":"+quote(v) }
    }
    return (listOf(keys)+records).joinToString("\r\n") { row ->
        row.joinToString(";") { "\"" + it.replace("\"","\"\"") + "\"" }
    }
}
