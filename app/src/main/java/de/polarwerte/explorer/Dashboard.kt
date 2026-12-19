package de.polarwerte.explorer

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

internal enum class DashboardPage(val title: String) {
    OVERVIEW("Übersicht"), BATTERY("Batterie"), DRIVE("Fahrt"), ENERGY("Energie"), MENU("Menü"), BATTERY_MAP("Batteriekarte")
}

private enum class MenuPage(val title: String) {
    CONNECTION("Verbindung"), DIAGNOSTICS("Diagnose"), EXPORT("Export")
}

internal val orange = Color(0xffff6600)
internal val border = Color(0xff606060)
internal val chargingBlue = Color(0xff82b6dc)
internal const val DEMO_HV_POWER = -92.4
internal val ink @Composable get() = MaterialTheme.colorScheme.onBackground
internal val muted @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
internal fun PolarTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = orange, onPrimary = Color(0xff1b1b1b),
            background = Color(0xff1b1b1b), surface = Color(0xff242424),
            onSurface = Color(0xfff5f5f5), onBackground = Color(0xfff5f5f5),
            onSurfaceVariant = Color(0xffcccccc)
        ),
        content = content
    )
}

@Composable
internal fun Dashboard(
    page: DashboardPage, demo: Boolean, rows: List<Row>, status: String, result: String, probe: BleProbe,
    onPage: (DashboardPage) -> Unit, toggleDemo: () -> Unit, requestCar: () -> Unit,
    scan: () -> Unit, save: (Boolean) -> Unit, openDriving: () -> Unit = {}
) {
    val wide = LocalConfiguration.current.screenWidthDp >= 650 && LocalConfiguration.current.fontScale <= 1.3f
    val columns = if (wide) 3 else 2
    val readings = if (demo) demoMeasurements else probe.readings
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(demo) {
        while (!demo) {
            now = SystemClock.elapsedRealtime()
            kotlinx.coroutines.delay(1000)
        }
    }
    val values = DashboardValues(rows, readings, now)
    val stale = readings.any { it.stale(now) }
    val hasObdReadings = readings.any { it.name != "Adapter" && it.value != null }
    var menu by rememberSaveable { mutableStateOf(MenuPage.CONNECTION) }
    var energyTab by rememberSaveable { mutableIntStateOf(0) }
    var returnFromMenu by rememberSaveable { mutableStateOf(DashboardPage.OVERVIEW) }

    fun openConnection() {
        returnFromMenu = page
        menu = MenuPage.CONNECTION
        onPage(DashboardPage.MENU)
    }

    if (page == DashboardPage.BATTERY_MAP) {
        BatteryMapPage(demo, probe, back = { onPage(DashboardPage.BATTERY) }, connect = ::openConnection)
        return
    }

    val inMenu = page == DashboardPage.MENU
    BackHandler(enabled = inMenu) { onPage(returnFromMenu) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        .windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().background(Color.Black).padding(horizontal = 16.dp).heightIn(min = 76.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (inMenu) SymbolButton(R.drawable.back, "Schließen", orange) { onPage(returnFromMenu) }
            HeaderTitle(if (inMenu) "Menü" else "Polarwerte")
            if (!demo) SymbolButton(R.drawable.bluetooth, when {
                probe.ready -> "OBD2 verbunden"
                probe.active -> "OBD2 verbindet"
                else -> "OBD2 getrennt"
            }, if (probe.ready) orange else if (probe.active) ink else muted) {
                if (inMenu) menu = MenuPage.CONNECTION else openConnection()
            }
            if (!inMenu) SymbolButton(R.drawable.menu, "Menü", ink, ::openConnection)
        }
        HorizontalDivider(thickness = 2.dp, color = orange)
        if (!inMenu) Tabs(DashboardPage.entries.take(4).map { it.title }, page.ordinal,
            listOf(R.drawable.overview, R.drawable.battery, R.drawable.drive, R.drawable.energy)) {
            onPage(DashboardPage.entries[it])
        }
        key(page, if (page == DashboardPage.MENU) menu else null) {
            BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = if (wide) 28.dp else 16.dp)) {
                val plotHeight = (maxHeight * if (wide) 0.36f else 0.30f).coerceIn(200.dp, 540.dp)
                LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(top = 18.dp, bottom = 32.dp)) {
                    if (page != DashboardPage.MENU) {
                        item {
                            SourceLine(when {
                                demo && page == DashboardPage.ENERGY -> "Demo · Winterbeispiel im Stand"
                                demo -> "Demo · simulierte Werte"
                                stale -> "Messwerte veraltet · letzte Abfrage ${probe.updated}"
                                hasObdReadings -> "OBD2 · ${probe.updated}  /  Android Automotive"
                                probe.active -> "OBD2 · ${probe.status}"
                                else -> status
                            }, demo || hasObdReadings)
                        }
                    }
                    when (page) {
                        DashboardPage.OVERVIEW -> {
                            item { Overview(dials(CarTab.LIMITS, readings, rows, now), values,
                                (maxHeight - 80.dp).div(3).coerceIn(145.dp, 260.dp)) }
                            tiles(listOf(values.aaos("EV_CHARGE_PORT_CONNECTED"),
                                values.aaos("ENV_OUTSIDE_TEMPERATURE")), columns)
                            if (!demo && !probe.active) item { Action("OBD2 verbinden", ::openConnection) }
                            item { PowerHistory(probe.powerHistory, demo, plotHeight, wide) }
                        }
                        DashboardPage.BATTERY -> battery(values, columns) { onPage(DashboardPage.BATTERY_MAP) }
                        DashboardPage.BATTERY_MAP -> Unit
                        DashboardPage.DRIVE -> {
                            item { Action("Fahransicht", openDriving) }
                            drive(values, columns)
                            item { PowerHistory(probe.powerHistory, demo, plotHeight, wide) }
                        }
                        DashboardPage.ENERGY -> {
                            item { Tabs(listOf("Vorkonditionierung", "Energiedetektiv"), energyTab) { energyTab = it } }
                            item {
                                val report = if (demo) winterExample else energyReport(readings, rows, probe.thermalHistory, now)
                                EnergyView(report, energyTab == 0)
                            }
                            if (!demo && !probe.active) item { Action("OBD2 verbinden", ::openConnection) }
                        }
                        DashboardPage.MENU -> {
                            item {
                                Tabs(MenuPage.entries.map { it.title }, menu.ordinal) { menu = MenuPage.entries[it] }
                            }
                            when (menu) {
                                MenuPage.CONNECTION -> connection(demo, probe, toggleDemo, requestCar, scan)
                                MenuPage.DIAGNOSTICS -> diagnostics(rows, readings, now)
                                MenuPage.EXPORT -> exportPanel(rows, result, save)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RowScope.HeaderTitle(title: String) {
    Text(title, Modifier.weight(1f).padding(start = 8.dp), color = ink, fontSize = 31.sp,
        lineHeight = 36.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.6).sp)
}

@Composable
internal fun SymbolButton(icon: Int, label: String, tint: Color, action: () -> Unit) {
    IconButton(onClick = action, modifier = Modifier.size(60.dp)) {
        Icon(painterResource(icon), label, Modifier.size(32.dp), tint)
    }
}

@Composable
internal fun Tabs(labels: List<String>, selected: Int, icons: List<Int> = emptyList(), select: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        labels.forEachIndexed { index, label ->
            val tint = if (selected == index) orange else ink
            Column(Modifier.weight(1f).selectable(selected = selected == index, role = Role.Tab,
                onClick = { select(index) }).heightIn(min = if (icons.isEmpty()) 64.dp else 88.dp).padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                icons.getOrNull(index)?.let { Icon(painterResource(it), null, Modifier.size(32.dp), tint) }
                Text(label, color = tint, fontSize = 19.sp, lineHeight = 23.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SourceLine(source: String, highlighted: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(8.dp).background(if (highlighted) orange else muted))
        Text(source, color = muted, fontSize = 17.sp, lineHeight = 22.sp)
    }
}

internal data class Tile(val title: String, val value: String, val caption: String? = null)

internal class DashboardValues(rows: List<Row>, readings: List<Measurement>, private val now: Long) {
    private val properties = rows.filter { it.state == State.OK && it.value.isNotBlank() }.associateBy { it.name }
    private val obd = readings.filterNot { it.stale(now) }.associateBy { it.name }
    private fun property(id: String) = properties[id]?.takeUnless {
        id in listOf("PERF_VEHICLE_SPEED", "EV_BATTERY_INSTANTANEOUS_CHARGE_RATE") &&
            it.sampledMs > 0 && now - it.sampledMs > 10_000
    }
    fun aaos(id: String): Tile {
        val signal = signals.getValue(id)
        val row = property(id)
        return Tile(signal.title, row?.numeric?.takeIf { signal.unit.isNotEmpty() }?.let {
            compact(it, signal.unit)
        } ?: row?.value?.trim() ?: "—")
    }
    fun sample(name: String): Double? = obd[name]?.value
    fun metric(name: String, title: String = name, caption: String? = null): Tile =
        Tile(title, obd[name]?.display() ?: "—", caption)

    val power get() = sample(HV_POWER_NAME) ?: property("EV_BATTERY_INSTANTANEOUS_CHARGE_RATE")?.numeric?.unaryMinus()
    fun batteryPower() = Tile("Akkuleistung", power?.let { compact(it,"kW") } ?: "—",
        if (sample(HV_POWER_NAME) != null) "HV-Akku · OBD2" else if (power != null) "Android Automotive" else null)

    val soc: Double? get() {
        sample("Tacho-Ladestand")?.let { return it }
        sample("HV-Ladestand")?.let { return it }
        val level = property("EV_BATTERY_LEVEL")?.numeric ?: return null
        val capacity = property("EV_CURRENT_BATTERY_CAPACITY")?.numeric ?: return null
        return if (capacity > 0 && level in 0.0..capacity) 100 * level / capacity else null
    }

    fun batteryTemperature(): Tile =
        if (sample(ObdLabel.MAX_TEMP) != null) metric(ObdLabel.MAX_TEMP, "Akkutemperatur", "Wärmster Sensor")
        else aaos("EV_BATTERY_AVERAGE_TEMPERATURE").copy(
            caption = if ("EV_BATTERY_AVERAGE_TEMPERATURE" in properties) "Durchschnitt · Android Automotive" else null
        )

    fun speed(): Tile {
        val speed = obd["Geschwindigkeit"]
        val system = property("PERF_VEHICLE_SPEED")
        return if (speed?.value != null && (system?.numeric == null || speed.sampledMs >= system.sampledMs))
            metric("Geschwindigkeit", caption = "OBD2") else aaos("PERF_VEHICLE_SPEED").copy(caption = "Android Automotive")
    }
}

@Composable
private fun Overview(instruments: List<Dial>, values: DashboardValues, rowHeight: androidx.compose.ui.unit.Dp) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        instruments.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { instrument ->
                    OverviewInstrument(instrument, Modifier.weight(1f).height(rowHeight))
                }
            }
        }
        val limit = values.sample(ObdLabel.CHARGE_LIMIT)
        val dc = values.sample("DC-Leistung")
        if (limit != null && limit > 0 && dc != null && dc > 0) {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("DC-Ladeleistung", color = muted, fontSize = 17.sp)
                    Text(values.metric("DC-Leistung").value, color = ink, fontSize = 20.sp)
                }
                LevelBar(dc / limit, chargingBlue)
            }
        }
    }
}

@Composable
private fun OverviewInstrument(item: Dial, modifier: Modifier) {
    val tint = when {
        item.reading == "—" -> muted
        item.blue -> chargingBlue
        else -> orange
    }
    val icon = when (item.instrument) {
        Instrument.BATTERY -> R.drawable.battery
        Instrument.POWER -> R.drawable.power
        Instrument.LIMIT -> if (item.blue) R.drawable.plug else R.drawable.drive
        Instrument.TEMPERATURE -> R.drawable.temp
        Instrument.NUMBER -> R.drawable.drive
    }
    BoxWithConstraints(modifier.background(MaterialTheme.colorScheme.surface).padding(16.dp)) {
        val numberSize = (maxWidth.value / 4.7f).coerceIn(28f, 72f).sp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text(item.label, color = muted, fontSize = 18.sp, modifier = Modifier.weight(1f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(painterResource(icon), null, Modifier.size(24.dp), tint)
            }
            Text(item.reading, color = ink, fontSize = numberSize, lineHeight = numberSize * 1.1f,
                fontWeight = FontWeight.Medium, letterSpacing = (-1).sp, maxLines = 1)
            when (item.instrument) {
                Instrument.BATTERY -> {
                    val soc = item.reading.substringBefore(' ').replace(',', '.').toDoubleOrNull()
                    if (soc != null) BatteryGauge(soc)
                    else Box(Modifier.fillMaxWidth().height(3.dp).background(border))
                }
                Instrument.POWER -> {
                    Text(when {
                        item.reading == "—" -> "Nicht verfügbar"
                        item.blue -> "Laden / Rekuperation"
                        item.reading.startsWith("0 ") -> "Keine Leistung"
                        else -> "Entladen"
                    }, color = tint, fontSize = 15.sp, maxLines = 1)
                }
                Instrument.LIMIT -> Box(Modifier.fillMaxWidth().height(4.dp).background(tint))
                Instrument.TEMPERATURE, Instrument.NUMBER ->
                    Text(item.note.ifBlank { if (item.instrument == Instrument.NUMBER) "Verbleibend" else " " },
                        color = muted, fontSize = 15.sp)
            }
            if (item.instrument == Instrument.BATTERY) Text(item.note, fontSize = 15.sp, color = muted)
        }
    }
}

@Composable
private fun BatteryGauge(soc: Double) {
    Canvas(Modifier.fillMaxWidth().height(28.dp)) {
        val stroke = 1.dp.toPx()
        val terminal = 7.dp.toPx()
        val padding = 6.dp.toPx()
        val gap = 3.dp.toPx()
        val borderWidth = size.width - terminal - stroke
        drawRect(border, Offset(stroke / 2, stroke / 2),
            Size(borderWidth, size.height - stroke), style = Stroke(stroke))
        drawRect(border, Offset(borderWidth + stroke / 2, size.height * 0.35f), Size(terminal, size.height * 0.3f))
        val segments = 16
        val width = ((borderWidth - padding * 2 - gap * (segments - 1)) / segments).coerceAtLeast(0f)
        val active = (soc.coerceIn(0.0, 100.0) * segments / 100).toFloat()
        for (index in 0 until segments) {
            val x = padding + index * (width + gap)
            val height = size.height - 2 * padding
            drawRect(border.copy(alpha = 0.55f), Offset(x, padding), Size(width, height))
            val fraction = (active - index).coerceIn(0f, 1f)
            if (fraction > 0) drawRect(orange, Offset(x, padding), Size(width * fraction, height))
        }
    }
}

@Composable
private fun LevelBar(fraction: Double, tint: Color = orange) {
    Box(Modifier.fillMaxWidth().height(5.dp).background(border)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0.0, 1.0).toFloat()).fillMaxHeight().background(tint))
    }
}

@Composable
private fun MetricTile(tile: Tile, modifier: Modifier = Modifier, prominent: Boolean = false, valueColor: Color? = null) {
    Column(modifier.then(if (prominent) Modifier.background(MaterialTheme.colorScheme.surface)
        else Modifier).padding(if (prominent) 18.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val icon = when (tile.title) {
                "Akkutemperatur", "Außentemperatur" -> R.drawable.temp
                "Akkuleistung", "Leistungslimit" -> R.drawable.power
                "Ladekabel" -> R.drawable.plug
                "Reichweite" -> R.drawable.drive
                else -> null
            }
            if (icon != null) Icon(painterResource(icon), null, Modifier.size(23.dp), ink)
            Text(tile.title, color = if (prominent) ink else muted,
                fontSize = if (prominent) 20.sp else 18.sp, lineHeight = 24.sp)
        }
        Text(tile.value, color = valueColor ?: ink, fontSize = if (prominent) 38.sp else 26.sp,
            lineHeight = if (prominent) 44.sp else 32.sp, letterSpacing = (-0.45).sp)
        tile.caption?.let { Text(it, color = muted, fontSize = 16.sp, lineHeight = 20.sp) }
    }
}

private fun LazyListScope.tiles(tiles: List<Tile>, columns: Int) {
    items(tiles.chunked(columns)) { group ->
        HorizontalDivider(color = border)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            group.forEach { MetricTile(it, Modifier.weight(1f).fillMaxHeight()) }
            if (group.size < columns) Spacer(Modifier.weight((columns - group.size).toFloat()))
        }
    }
}

private fun LazyListScope.section(title: String) {
    item {
        Text(title, Modifier.padding(top = 8.dp), color = ink, fontSize = 22.sp,
            lineHeight = 27.sp, fontWeight = FontWeight.Medium)
    }
}

private fun LazyListScope.battery(values: DashboardValues, columns: Int, openMap: () -> Unit) {
    item { BatteryMapLink(openMap) }
    section("Hochvolt-Akku")
    tiles(listOf(if (values.sample("HV-Ladestand") != null) values.metric("HV-Ladestand", "Ladestand (BMS)")
        else Tile("Ladestand", values.soc?.let { compact(it,"%") } ?: "—"), values.metric("Gesundheit (SoH)"),
        values.batteryTemperature(), values.metric("HV-Spannung"), values.metric("HV-Strom"),
        values.batteryPower(), values.aaos("EV_BATTERY_LEVEL"),
        values.aaos("EV_CURRENT_BATTERY_CAPACITY"), values.metric("Kühlmittel"),
        values.metric("Kühlmittel Auslass")), columns)

    section("Laden")
    tiles(listOf(values.metric(ObdLabel.CHARGE_LIMIT), values.metric("DC-Leistung"),
        values.metric("DC-Spannung"), values.metric("DC-Strom"), values.metric("Ladegerät Spannung"),
        values.metric("Ladegerät Strom"), values.metric("Ladegerät", "Ladegerät Temperatur"),
        values.metric("Kabelstrom"), values.aaos("EV_CHARGE_TIME_REMAINING")), columns)

    section("12-V-Batterie")
    tiles(listOf(values.metric("12 V · Spannung", "Spannung"), values.metric("12 V · Strom", "Strom"),
        values.metric("12 V · Temperatur", "Temperatur"), values.metric("12 V · Ladestand", "Ladestand")), columns)

}

private fun LazyListScope.drive(values: DashboardValues, columns: Int) {
    tiles(listOf(values.speed(), values.aaos("GEAR_SELECTION"), values.metric("Kilometerstand")), columns)
    section("Antrieb")
    tiles(listOf(values.metric(ObdLabel.DISCHARGE_LIMIT, "Leistungslimit", "Entladegrenze des BMS"),
        values.batteryPower(), values.metric("Drehmoment vorn"),
        values.metric("Drehzahl hinten"), values.metric("Inverter hinten"),
        values.metric("Wicklung 1 hinten"), values.metric("Wicklung 2 hinten")), columns)
}

@Composable
private fun Action(label: String, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
        .clickable(role = Role.Button, onClick = click).heightIn(min = 54.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = ink, fontSize = 17.sp)
        Icon(painterResource(R.drawable.arrow), null, Modifier.size(26.dp), orange)
    }
}

private fun LazyListScope.connection(
    demo: Boolean, probe: BleProbe, toggleDemo: () -> Unit, requestCar: () -> Unit, scan: () -> Unit
) {
    section("Bluetooth OBD2")
    item {
        Text(if (demo) "Für Live-Daten zum Fahrzeug wechseln." else probe.status, color = muted, fontSize = 16.sp)
    }
    if (!demo) {
        if (probe.active) item { Action("Verbindung trennen") { probe.disconnect() } }
        else {
            item {
                Text("Im Stand den eigenen BLE-ELM327 auswählen. Andere OBD-Apps vorher trennen. Die Verbindung bleibt im Hintergrund aktiv, bis du sie trennst.",
                    color = muted, fontSize = 16.sp, lineHeight = 21.sp)
            }
            item { Action("Geräte suchen", scan) }
            itemsIndexed(probe.devices) { index, device ->
                Action("${index + 1} · ${device.first} verbinden") { probe.connect(device.second) }
            }
        }
    }
    section("Datenquelle")
    item { Action(if (demo) "Zum Fahrzeug" else "Demo starten", toggleDemo) }
    if (!demo) item { Action("Fahrzeugzugriff anfragen", requestCar) }
}

private fun LazyListScope.diagnostics(rows: List<Row>, obd: List<Measurement>, now: Long) {
    if (obd.isNotEmpty()) {
        section("OBD2")
        tiles(obd.map {
            val age = ((now - it.sampledMs) / 1000).coerceAtLeast(0)
            val timing = when {
                it.sampledMs == 0L -> null
                it.stale(now) -> "Veraltet · vor $age s"
                else -> "Vor $age s"
            }
            Tile(it.name, if (it.stale(now)) "—" else it.display(),
                listOfNotNull(timing, it.diagnostic).joinToString("\n").takeIf { it.isNotBlank() })
        }, 2)
    }
    section("Android Automotive")
    if (rows.isEmpty()) item { Text("Noch keine Signale.", color = muted, fontSize = 16.sp) }
    items(rows, key = { it.key }) { row ->
        MetricTile(Tile(row.title, row.value.ifBlank { row.state.label },
            listOf("${row.name} · ${row.hex}", "Bereich ${row.area ?: "—"} · ${row.type} · ${row.rate}", row.time)
                .filter { it.isNotBlank() }.joinToString("\n")), Modifier.fillMaxWidth())
    }
}

private fun LazyListScope.exportPanel(rows: List<Row>, result: String, save: (Boolean) -> Unit) {
    section("Momentaufnahme")
    item { Text("Speichert die Android-Automotive-Signale lokal in Downloads.", color = muted, fontSize = 16.sp) }
    if (rows.isNotEmpty()) {
        item { Action("JSON speichern") { save(true) } }
        item { Action("CSV speichern") { save(false) } }
    } else item { Text("Noch keine Signale.", color = muted, fontSize = 16.sp) }
    if (result.isNotBlank()) item { Text(result, color = ink, fontSize = 16.sp) }
}

internal val demoMeasurements = listOf(
    Measurement("HV-Ladestand", 64.8, "%"),
    Measurement("Tacho-Ladestand", 68.0, "%"),
    Measurement(ObdLabel.CHARGE_LIMIT, 126.0, "kW"),
    Measurement(ObdLabel.DISCHARGE_LIMIT, 225.0, "kW"),
    Measurement(ObdLabel.MAX_TEMP, 29.4, "°C"),
    Measurement("Gesundheit (SoH)", 96.6, "%"),
    Measurement("HV-Spannung", 385.0, "V"),
    Measurement("HV-Strom", -240.0, "A"),
    Measurement(HV_POWER_NAME, DEMO_HV_POWER, "kW"),
    Measurement("Kühlmittel", 26.1, "°C"),
    Measurement("Kühlmittel Auslass", 27.3, "°C"),
    Measurement("Ladegerät Spannung", 385.0, "V"),
    Measurement("Ladegerät Strom", 240.0, "A"),
    Measurement("Ladegerät", 32.6, "°C"),
    Measurement("Kabelstrom", 240.0, "A"),
    Measurement("DC-Leistung", 92.4, "kW"),
    Measurement("DC-Spannung", 385.0, "V"),
    Measurement("DC-Strom", 240.0, "A"),
    Measurement("12 V · Spannung", 13.5, "V"),
    Measurement("12 V · Strom", 5.2, "A"),
    Measurement("12 V · Temperatur", 22.8, "°C"),
    Measurement("12 V · Ladestand", 84.0, "%"),
    Measurement("Kilometerstand", 31420.0, "km"),
    Measurement("Drehmoment vorn", 0.0, "Nm"),
    Measurement("Drehzahl hinten", 0.0, "U/min"),
    Measurement("Inverter hinten", 384.0, "V"),
    Measurement("Wicklung 1 hinten", 32.4, "°C"),
    Measurement("Wicklung 2 hinten", 33.0, "°C")
)
