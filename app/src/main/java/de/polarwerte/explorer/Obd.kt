package de.polarwerte.explorer

import java.util.Locale

internal class Prompt {
    private val buffer = StringBuilder()
    fun append(chunk: ByteArray): String? {
        check(buffer.length + chunk.size <= 8192) { "ELM-Antwort zu lang" }
        buffer.append(chunk.toString(Charsets.US_ASCII))
        val end = buffer.indexOf(">")
        return if (end < 0) null else buffer.substring(0,end)
    }
}

internal enum class Ecu(val tx: String, val rx: String) {
    HV("1DD01635","1EC6AE80"), CHARGER("1DD01634","1EC68E80"),
    CLIMATE("1DD01A11","1F422E80"),
    AUX("1DD01A01","1F402E80"), REAR("1DD01637","1EC6EE80"),
    FRONT("1DD01692","1ED24E80"), DIM("1DD01801","1F002E80")
}

// ELM with headers enabled. Accept only complete ISO-TP replies from the selected ECU.
internal fun payload(reply: String, ecu: Ecu, did: Int, sizes: Set<Int>?): List<Int>? {
    var remaining = 0
    var seq = 1
    val data = mutableListOf<Int>()
    for (line in reply.lineSequence()) {
        val hex = line.filterNot { it.isWhitespace() }.uppercase()
        if (!hex.startsWith(ecu.rx)) continue
        val body = hex.drop(8)
        if (body.length !in 4..16 || body.length % 2 != 0 || body.any { it.digitToIntOrNull(16)==null }) {
            remaining = 0
            continue
        }
        val frame = body.chunked(2).map { it.toInt(16) }
        val pci = frame.first()
        when (pci shr 4) {
            0 -> {
                remaining = 0
                if (pci !in 1..7 || frame.size <= pci) continue
                data.clear()
                data.addAll(frame.drop(1).take(pci))
            }
            1 -> {
                remaining = 0
                val size = (pci and 15)*256 + frame[1]
                if (frame.size != 8 || size <= 7 || (sizes != null && size-3 !in sizes)) continue
                data.clear()
                data.addAll(frame.drop(2))
                remaining = size - data.size
                seq = 1
                continue
            }
            2 -> {
                if (remaining == 0 || pci != 0x20 + seq || frame.size-1 < minOf(remaining,7)) {
                    remaining = 0
                    continue
                }
                val next = frame.drop(1).take(remaining)
                data.addAll(next)
                remaining -= next.size
                seq = (seq+1) % 16
                if (remaining > 0) continue
            }
            else -> continue
        }
        if ((sizes == null || data.size-3 in sizes) && data.take(3)==listOf(0x62,did shr 8,did and 255)) return data.drop(3)
    }
    return null
}

internal data class ReadingSpec(val name:String, val unit:String, val did:Int, val width:Int,
    val range:IntRange, val ecu:Ecu = Ecu.HV, val offset:Int = 0, val trailing:Int = 0,
    val exactLength:Int? = null, val convert:(Long)->Double = { it.toDouble() }) {
    private val lengths get() = exactLength?.let { setOf(it) } ?: setOf(width + offset, width + offset + trailing)

    fun decode(reply:String): Double? {
        val end = width + offset
        val bytes = payload(reply,ecu,did,lengths) ?: return null
        val raw = bytes.subList(offset,end).fold(0L) { n,b -> n*256+b }
        return convert(raw).takeIf { it >= range.first && it <= range.last }
    }

    // Only the allowlisted DID's verified response is retained, and only a short prefix.
    fun diagnostic(reply: String, value: Double?): String {
        val command = "22%04X".format(Locale.ROOT, did)
        val bytes = payload(reply, ecu, did, lengths)
        if (value != null && bytes != null) return "$command · ${bytes.size} B"
        val actual = bytes ?: payload(reply, ecu, did, null)
        if (actual != null) {
            val reason = if (actual.size in lengths) "Außerhalb Wertebereich" else "Unerwartete Länge"
            val hex = actual.take(8).joinToString(" ") { "%02X".format(Locale.ROOT, it) }
            return "$command · $reason (${actual.size} B)\n$hex"
        }
        val error = reply.lineSequence().map { it.trim().uppercase(Locale.ROOT) }
            .firstOrNull { it in setOf("NO DATA", "STOPPED", "CAN ERROR", "BUS ERROR", "UNABLE TO CONNECT", "BUFFER FULL", "?") }
        val prefix = "62%04X".format(Locale.ROOT, did)
        val frame = reply.lineSequence().map { it.filterNot(Char::isWhitespace).uppercase(Locale.ROOT) }
            .firstOrNull {
                val body = it.removePrefix(ecu.rx)
                it.startsWith(ecu.rx) && it.length <= 24 && it.all { c -> c.digitToIntOrNull(16) != null } &&
                    (body.drop(2).startsWith("7F22") || body.drop(2).startsWith(prefix) || body.drop(4).startsWith(prefix))
            }
        return "$command · ${error ?: "Keine gültige Antwort"}" + (frame?.let { "\n$it" } ?: "")
    }
}

private val signed16: (Long)->Double = { it.toShort()/10.0 }
private val signed32: (Long)->Double = { it.toInt()/10.0 }
private val limit: (Long)->Double = { it*4.0/15625 }
internal object ObdLabel {
    const val CHARGE_LIMIT = "Ladelimit"
    const val DISCHARGE_LIMIT = "Entladelimit"
    const val HEATER = "HV-Heizung"
    const val REQUEST = "Heizung angefordert"
    const val PUMP = "Akkupumpe"
    const val AVG_TEMP = "Akku Ø"
    const val MAX_TEMP = "Akku Maximum"
}

private val specs = listOf(
    ReadingSpec("HV-Ladestand","%",0x4A89,2,0..100) { it/14.75 },
    ReadingSpec("HV-Ladestand","%",0x4028,2,0..100,trailing=2) { it*0.65602 },
    ReadingSpec("HV-Ladestand","%",0x4801,2,0..100) { it/500.0 },
    ReadingSpec("HV-Spannung","V",0x4803,2,0..650),
    // 2021–2024 Polestar 2 captures include an additional trailing byte on current and power limits.
    // https://github.com/OBDb/Polestar-2/tree/main/tests/test_cases
    ReadingSpec("HV-Strom","A",0x4802,2,-2000..2000,trailing=1,convert=signed16),
    ReadingSpec("Gesundheit (SoH)","%",0x496D,4,0..120) { it/100.0 },
    ReadingSpec("Kühlmittel","°C",0x4804,2,-50..130,convert=signed16),
    ReadingSpec("Kühlmittel Auslass","°C",0x4990,2,-50..130,convert=signed16),
    // Experimental Polestar 2 signals. Validate the complete 5-byte heater payload.
    ReadingSpec(ObdLabel.AVG_TEMP,"°C",0x491B,2,-45..90) { it/100.0-50 },
    ReadingSpec(ObdLabel.PUMP,"U/min",0x4867,1,0..6100) { it*24.0 },
    ReadingSpec(ObdLabel.HEATER,"kW",0x4345,2,0..15,Ecu.CLIMATE,offset=1,exactLength=5) { it/50.0 },
    ReadingSpec(ObdLabel.REQUEST,"kW",0x4345,2,0..15,Ecu.CLIMATE,offset=3) { it/50.0 },
    ReadingSpec(ObdLabel.MAX_TEMP,"°C",0x4945,2,-45..100,offset=1) { it/100.0-50 },
    ReadingSpec(ObdLabel.CHARGE_LIMIT,"kW",0x489C,3,0..600,trailing=1,convert=limit),
    ReadingSpec(ObdLabel.DISCHARGE_LIMIT,"kW",0x489E,3,0..600,trailing=1,convert=limit),
    ReadingSpec("DC-Spannung","V",0xEE17,2,0..1000,Ecu.CHARGER,trailing=42) { it/10.0 },
    ReadingSpec("DC-Strom","A",0xEE16,2,0..650,Ecu.CHARGER,trailing=42) { it/100.0 },
    ReadingSpec("Ladegerät Spannung","V",0xEE1C,2,0..1000,Ecu.CHARGER,trailing=50),
    ReadingSpec("Ladegerät Strom","A",0xEE15,2,0..650,Ecu.CHARGER,trailing=22) { it/10.0 },
    ReadingSpec("Kabelstrom","A",0xEE8D,2,0..650,Ecu.CHARGER) { it/10.0-410 },
    ReadingSpec("Ladegerät","°C",0xEE19,1,-50..125,Ecu.CHARGER,trailing=43) { it.toByte().toDouble() },
    ReadingSpec("12 V · Spannung","V",0x40CD,2,6..18,Ecu.AUX) { it/40.0+5 },
    ReadingSpec("12 V · Strom","A",0x4090,2,-500..500,Ecu.AUX) { it/16.0-512 },
    ReadingSpec("12 V · Temperatur","°C",0x40D3,1,-50..100,Ecu.AUX) { it-50.0 },
    ReadingSpec("12 V · Ladestand","%",0x4028,2,0..100,Ecu.AUX) { it/10.0 },
    ReadingSpec("Geschwindigkeit","km/h",0xF40D,1,0..255,Ecu.REAR),
    ReadingSpec("Drehzahl hinten","U/min",0x4A0E,4,-30000..30000,Ecu.REAR,convert=signed32),
    ReadingSpec("Wicklung 1 hinten","°C",0x4A00,4,-50..200,Ecu.REAR,convert=signed32),
    ReadingSpec("Wicklung 2 hinten","°C",0x4A01,4,-50..200,Ecu.REAR,convert=signed32),
    ReadingSpec("Inverter hinten","V",0x985C,2,0..700,Ecu.REAR) { it/4.0 },
    ReadingSpec("Drehmoment vorn","Nm",0x49D4,4,-5000..5000,Ecu.FRONT,trailing=8) { it.toInt()-1024.0 },
    ReadingSpec("Tacho-Ladestand","%",0xDA51,2,0..100,Ecu.DIM,1,1) { it/10.0 },
    ReadingSpec("Tacho-Ladestand","%",0xDA52,2,0..100,Ecu.DIM,1,1) { it/10.0 },
    ReadingSpec("Kilometerstand","km",0x61BB,3,0..3000000,Ecu.DIM)
)

internal data class Measurement(val name:String, val value:Double?, val unit:String, val sampledMs:Long = 0L,
    val diagnostic: String? = null) {
    fun display() = value?.let { compact(it, unit) } ?: "—"
    fun stale(now:Long) = sampledMs > 0 && value != null && now - sampledMs > maxOf(10_000L, interval(name)*3)

}

internal fun interval(name: String): Long = when (name) {
    ObdLabel.HEATER, ObdLabel.REQUEST -> 3000L
    "HV-Spannung", "HV-Strom", HV_POWER_NAME, "Geschwindigkeit" -> 1500L
    "DC-Spannung", "DC-Strom", "DC-Leistung" -> 2000L
    "HV-Ladestand", "Tacho-Ladestand", ObdLabel.CHARGE_LIMIT, ObdLabel.DISCHARGE_LIMIT -> 5000L
    "Gesundheit (SoH)" -> 86_400_000L
    "Kilometerstand" -> 60_000L
    else -> if (name.startsWith("12 V") || name == "Adapter") 30_000L else 10_000L
}

// Query pairs together. Rotate slower ECUs so a slow adapter cannot starve them.
internal class PollPlan {
    private val due = mutableMapOf<String, Long>()
    private val groups = specs.distinctBy { it.name }.groupBy { it.ecu }.values.toList()
    private var cursor = 0
    fun next(now: Long, background: Boolean): Set<String> {
        val batch = mutableSetOf<String>()
        fun add(name: String) {
            if ((due[name] ?: 0L) <= now) {
                batch += name
                due[name] = if (name == "Gesundheit (SoH)") Long.MAX_VALUE
                    else now + maxOf(interval(name), if (background) 5000L else 0L)
            }
        }
        add("HV-Spannung")
        add("HV-Strom")
        add("Adapter")
        for (i in groups.indices) {
            val group = groups[cursor]
            cursor = (cursor + 1) % groups.size
            val before = batch.size
            group.forEach { add(it.name) }
            if (batch.size > before) break
        }
        return batch
    }
}

internal class ObdSession(private val ask:suspend (String)->String) {
    private var selected:Ecu? = null
    private suspend fun setup(command:String) {
        check(ask(command).lineSequence().any { it.trim().equals("OK",true) }) { "ELM unterstützt $command nicht" }
    }
    private suspend fun select(ecu:Ecu) {
        if (ecu == selected) return
        setup("ATSH"+ecu.tx.drop(2))
        setup("ATCRA"+ecu.rx)
        setup("ATFCSH"+ecu.tx)
        selected = ecu
    }
    suspend fun initialize() {
        for (command in listOf("ATD","ATE0","ATL0","ATS1","ATH1","ATD0","ATR1","ATCAF1",
            "ATST64","ATSP7","ATCP1D","ATCFC1","ATFCSD300000")) setup(command)
        select(Ecu.HV)
        setup("ATFCSM1")
    }
    private suspend fun read(did:Int) = ask("22%04X".format(Locale.ROOT,did))

    suspend fun snapshot(names: Set<String>? = null, clock: () -> Long = { 0L }, progress:(Int,Int)->Unit): List<Measurement> {
        val result = mutableListOf<Measurement>()
        val groups = specs.filter { names == null || it.name in names }.groupBy { it.name }
        // Both heater fields must come from the same ECU response.
        val replies = mutableMapOf<Pair<Ecu,Int>,Pair<String,Long>>()
        for ((name,choices) in groups) {
            progress(result.size+1,groups.size)
            val diagnostics = mutableListOf<String>()
            var value: Double? = null
            var stamp = 0L
            for (choice in choices) {
                val (reply, time) = replies.getOrPut(choice.ecu to choice.did) {
                    select(choice.ecu)
                    read(choice.did) to clock()
                }
                stamp = time
                value = choice.decode(reply)
                diagnostics += choice.diagnostic(reply, value)
                if (value != null) break
            }
            result += Measurement(name, value, choices.first().unit, stamp,
                diagnostics.joinToString("\n"))
        }
        for (prefix in listOf("HV","DC")) {
            val volts = result.firstOrNull { it.name=="$prefix-Spannung" }?.value
            val current = result.firstOrNull { it.name=="$prefix-Strom" } ?: continue
            val amps = current.value
            val power = if (volts!=null && amps!=null) volts*amps/1000 else null
            result.add(result.indexOfFirst { it.name=="$prefix-Strom" }+1,Measurement("$prefix-Leistung",power,"kW",current.sampledMs))
        }
        if (names != null && "Adapter" !in names) return result
        val supply = ask("ATRV").lineSequence().map { it.trim().uppercase() }.filter { it.endsWith("V") }
            .mapNotNull { it.dropLast(1).trim().toDoubleOrNull() }.firstOrNull { it in 5.0..20.0 }
        return result + Measurement("Adapter",supply,"V",clock())
    }

    suspend fun readModules(shouldContinue: () -> Boolean, between: suspend () -> Unit = {}, onRead: (ModuleReadings) -> Unit) {
        if (!shouldContinue()) return
        select(Ecu.HV)
        val cells = mutableListOf<Double?>()
        val sensors = mutableListOf<Double?>()
        val ids = (0x4B10..0x4B2A) + (0x4996..0x499A) + (0x4A30..0x4A45)
        for (did in ids) {
            if (!shouldContinue()) return
            between()
            if (!shouldContinue()) return
            select(Ecu.HV)
            val voltage = did >= 0x4B10
            val size = if (voltage) 8 else 4
            val bytes = payload(read(did), Ecu.HV, did, setOf(size))
            if (!shouldContinue()) return
            for (i in 0 until size step 2) {
                val raw = bytes?.let { it[i] * 256 + it[i + 1] }
                if (voltage) cells += raw?.takeIf { it in 1500..5000 }?.toDouble()
                // Polarwerte iOS also treats 0x02BC as unavailable. Verify at freezing point on hardware.
                else sensors += raw?.takeIf { it != 700 && it in 200..1700 }?.let { (it - 700) / 10.0 }
            }
            onRead(ModuleReadings(cells.toList(), sensors.toList()))
        }
    }
}

internal const val MODULE_GROUPS = 27
internal const val CELLS_PER_GROUP = 4
internal const val SENSORS_PER_GROUP = 2
internal const val MODULE_QUERIES = MODULE_GROUPS * 2

internal data class ModuleReadings(val cells: List<Double?> = emptyList(), val sensors: List<Double?> = emptyList()) {
    val completedQueries get() = cells.size / CELLS_PER_GROUP + sensors.size / SENSORS_PER_GROUP
}
