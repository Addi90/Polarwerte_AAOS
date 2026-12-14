package de.polarwerte.explorer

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
    OVERVIEW("Übersicht"), BATTERY("Batterie"), DRIVE("Fahrt"), MENU("Menü"), BATTERY_MAP("Batteriekarte")
}

private enum class MenuPage(val title: String) {
    CONNECTION("Verbindung"), DIAGNOSTICS("Diagnose"), EXPORT("Export")
}

internal val orange = Color(0xffff7500)
internal val border = Color(0xff4a4a4a)
internal val chargingBlue = Color(0xff82b6dc)
internal const val DEMO_HV_POWER = -92.4
internal val ink @Composable get() = MaterialTheme.colorScheme.onBackground
internal val muted @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
internal fun PolarTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = orange, onPrimary = Color(0xff191919),
            background = Color(0xff191919), surface = Color(0xff252525),
            onSurface = Color(0xfff5f4f2), onBackground = Color(0xfff5f4f2),
            onSurfaceVariant = Color(0xffbdbbb8)
        ),
        content = content
    )
}

@Composable
internal fun Dashboard(
    page: DashboardPage, demo: Boolean, rows: List<Row>, status: String, result: String, probe: BleProbe,
    onPage: (DashboardPage) -> Unit, toggleDemo: () -> Unit, requestCar: () -> Unit,
    scan: () -> Unit, save: (Boolean) -> Unit
) {
    val wide = LocalConfiguration.current.screenWidthDp >= 650 && LocalConfiguration.current.fontScale <= 1.3f
    val columns = if (wide) 3 else 2
    val readings = if (demo) demoMeasurements else probe.readings
    val values = DashboardValues(rows, readings)
    val hasObdReadings = readings.any { it.name != "Adapter" && it.value != null }
    var menu by rememberSaveable { mutableStateOf(MenuPage.CONNECTION) }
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

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        .windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = if (wide) 28.dp else 16.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 72.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.signal), contentDescription = null, modifier = Modifier.size(34.dp))
            Text("Polarwerte", Modifier.weight(1f).padding(start = 10.dp), color = ink,
                fontSize = 25.sp, letterSpacing = (-0.75).sp)
            TextButton(
                onClick = { if (page == DashboardPage.MENU) onPage(returnFromMenu) else openConnection() },
                modifier = Modifier.heightIn(min = 52.dp)
            ) { Text(if (page == DashboardPage.MENU) "Schließen" else "Menü", fontSize = 17.sp) }
        }
        Tabs(DashboardPage.entries.take(3).map { it.title }, page.ordinal) {
            onPage(DashboardPage.entries[it])
        }
        key(page, if (page == DashboardPage.MENU) menu else null) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val plotHeight = (maxHeight * if (wide) 0.36f else 0.30f).coerceIn(200.dp, 540.dp)
                LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(top = 18.dp, bottom = 32.dp)) {
                    if (page != DashboardPage.MENU) {
                        item {
                            PageHeading(page.title, when {
                                demo -> "Demo · simulierte Werte"
                                hasObdReadings -> "OBD2 · ${probe.updated}"
                                probe.active -> "OBD2 · ${probe.status}"
                                else -> status
                            }, demo || hasObdReadings)
                        }
                    }
                    when (page) {
                        DashboardPage.OVERVIEW -> {
                            item { Overview(values, wide) }
                            tiles(listOf(values.aaos("RANGE_REMAINING"), values.aaos("EV_CHARGE_PORT_CONNECTED"),
                                values.aaos("ENV_OUTSIDE_TEMPERATURE")), columns)
                            if (!demo && !probe.active) item { Action("OBD2 verbinden", ::openConnection) }
                            item { PowerHistory(probe.powerHistory, demo, plotHeight, wide) }
                        }
                        DashboardPage.BATTERY -> battery(values, columns) { onPage(DashboardPage.BATTERY_MAP) }
                        DashboardPage.BATTERY_MAP -> Unit
                        DashboardPage.DRIVE -> {
                            drive(values, columns)
                            item { PowerHistory(probe.powerHistory, demo, plotHeight, wide) }
                        }
                        DashboardPage.MENU -> {
                            item {
                                Tabs(MenuPage.entries.map { it.title }, menu.ordinal) { menu = MenuPage.entries[it] }
                            }
                            when (menu) {
                                MenuPage.CONNECTION -> connection(demo, probe, toggleDemo, requestCar, scan)
                                MenuPage.DIAGNOSTICS -> diagnostics(rows, readings)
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
private fun Tabs(labels: List<String>, selected: Int, select: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        labels.forEachIndexed { index, label ->
            Column(Modifier.weight(1f).selectable(selected = selected == index, role = Role.Tab,
                onClick = { select(index) }), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.heightIn(min = 66.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                    Text(label, color = if (selected == index) ink else muted, fontSize = 17.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.fillMaxWidth().height(2.dp).background(if (selected == index) orange else border))
            }
        }
    }
}

@Composable
private fun PageHeading(title: String, source: String, highlighted: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = ink, fontSize = 40.sp, lineHeight = 46.sp, letterSpacing = (-1).sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(7.dp).background(if (highlighted) orange else muted))
            Text(source, color = muted, fontSize = 14.sp, lineHeight = 18.sp)
        }
    }
}

private data class Tile(val title: String, val value: String, val caption: String? = null)

private class DashboardValues(rows: List<Row>, readings: List<Measurement>) {
    private val properties = rows.filter { it.state == State.OK && it.value.isNotBlank() }.associateBy { it.name }
    private val obd = readings.associateBy { it.name }
    fun aaos(id: String): Tile = Tile(signals.getValue(id).title, properties[id]?.value?.trim() ?: "—")
    fun sample(name: String): Double? = obd[name]?.value
    fun metric(name: String, title: String = name, caption: String? = null): Tile =
        Tile(title, obd[name]?.display() ?: "—", caption)

    fun batteryPower(): Tile = metric(HV_POWER_NAME, "Akkuleistung", "Momentanwert · HV-Akku")

    fun batteryTemperature(): Tile =
        if (sample(ObdLabel.MAX_TEMP) != null) metric(ObdLabel.MAX_TEMP, "Akkutemperatur", "Wärmster Sensor")
        else aaos("EV_BATTERY_AVERAGE_TEMPERATURE").copy(
            caption = if ("EV_BATTERY_AVERAGE_TEMPERATURE" in properties) "Durchschnitt · Android Automotive" else null
        )

    fun speed(): Tile = if (sample("Geschwindigkeit") != null) metric("Geschwindigkeit")
        else aaos("PERF_VEHICLE_SPEED")
}

@Composable
private fun Overview(values: DashboardValues, wide: Boolean) {
    val driveLimit = values.metric(ObdLabel.DISCHARGE_LIMIT, "Leistungslimit", "Entladegrenze des BMS")
    val temperature = values.batteryTemperature()
    val power = values.batteryPower()
    val powerTint = values.sample(HV_POWER_NAME)?.let { if (it < 0) chargingBlue else if (it > 0) orange else null }
    if (wide) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Readiness(values, Modifier.weight(1.35f).fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricTile(power, Modifier.weight(1f).fillMaxWidth(), prominent = true, valueColor = powerTint)
                MetricTile(driveLimit, Modifier.weight(1f).fillMaxWidth(), prominent = true)
                MetricTile(temperature, Modifier.weight(1f).fillMaxWidth(), prominent = true)
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Readiness(values, Modifier.fillMaxWidth())
            MetricTile(power, Modifier.fillMaxWidth(), prominent = true, valueColor = powerTint)
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricTile(driveLimit, Modifier.weight(1f).fillMaxHeight(), prominent = true)
                MetricTile(temperature, Modifier.weight(1f).fillMaxHeight(), prominent = true)
            }
        }
    }
}

@Composable
private fun Readiness(values: DashboardValues, modifier: Modifier) {
    val limit = values.sample(ObdLabel.CHARGE_LIMIT)
    val dc = values.sample("DC-Leistung")
    val soc = values.sample("Tacho-Ladestand") ?: values.sample("HV-Ladestand")
    Column(modifier.background(MaterialTheme.colorScheme.surface).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(width = 36.dp, height = 3.dp).background(orange))
        Text("Ladebereitschaft", color = ink, fontSize = 28.sp, lineHeight = 33.sp)
        Text(values.metric(ObdLabel.CHARGE_LIMIT).value, color = ink, fontSize = 62.sp,
            lineHeight = 68.sp, letterSpacing = (-2).sp)
        Text(if (limit == null) "Warte auf die Ladegrenze vom Fahrzeug." else "Aktuelle Ladegrenze des BMS",
            color = muted, fontSize = 16.sp, lineHeight = 22.sp)

        Spacer(Modifier.weight(1f).heightIn(min = 6.dp))
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text("Ladestand", color = muted, fontSize = 17.sp)
                Text(Measurement("", soc, "%").display(), color = ink, fontSize = 25.sp)
            }
            BatteryGauge(soc)
        }
        if (limit != null && limit > 0 && dc != null && dc > 0) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("DC-Ladeleistung", color = muted, fontSize = 15.sp)
                Text(values.metric("DC-Leistung").value, color = ink, fontSize = 15.sp)
            }
            LevelBar(dc / limit, chargingBlue)
        }
    }
}

@Composable
private fun BatteryGauge(soc: Double?) {
    Canvas(Modifier.fillMaxWidth().height(47.dp)) {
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
        val active = ((soc ?: 0.0).coerceIn(0.0, 100.0) * segments / 100).toFloat()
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
    Column(modifier.background(MaterialTheme.colorScheme.surface).padding(if (prominent) 20.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(tile.title, color = muted, fontSize = if (prominent) 18.sp else 16.sp, lineHeight = 22.sp)
        Text(tile.value, color = valueColor ?: ink, fontSize = if (prominent) 38.sp else 26.sp,
            lineHeight = if (prominent) 44.sp else 32.sp, letterSpacing = (-0.45).sp)
        tile.caption?.let { Text(it, color = muted, fontSize = 14.sp, lineHeight = 18.sp) }
    }
}

private fun LazyListScope.tiles(tiles: List<Tile>, columns: Int) {
    items(tiles.chunked(columns)) { group ->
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
    tiles(listOf(values.metric("HV-Ladestand", "Ladestand (BMS)"), values.metric("Gesundheit (SoH)"),
        values.batteryTemperature(), values.metric("HV-Spannung"), values.metric("HV-Strom"),
        values.metric(HV_POWER_NAME), values.aaos("EV_BATTERY_LEVEL"),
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
        Text("→", color = orange, fontSize = 21.sp)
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
        if (probe.active) item { Action("Verbindung trennen") { probe.stop() } }
        else {
            item {
                Text("Im Stand den eigenen BLE-ELM327 auswählen. Andere OBD-Apps vorher trennen.",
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

private fun LazyListScope.diagnostics(rows: List<Row>, obd: List<Measurement>) {
    if (obd.isNotEmpty()) {
        section("OBD2")
        tiles(obd.map { Tile(it.name, it.display()) }, 2)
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

private val demoMeasurements = listOf(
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
