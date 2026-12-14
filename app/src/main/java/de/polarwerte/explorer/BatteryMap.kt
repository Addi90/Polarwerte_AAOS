package de.polarwerte.explorer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.cos
import kotlin.math.round

private enum class BatteryLayer(val title: String, val item: String, val spread: String, val unit: String, val groupSize: Int) {
    VOLTAGE("Zellspannung", "Zelle", "Zellspreizung", "mV", CELLS_PER_GROUP),
    THERMAL("Temperatur", "Sensor", "Temperaturspanne", "°C", SENSORS_PER_GROUP)
}

private val lowTint = Color(0xff79b8e4)
private val midTint = Color(0xff46575d)
private val highTint = Color(0xffffa15b)
private val missingTint = Color(0xff303030)

internal data class BatteryRange(val lowIndex: Int, val highIndex: Int, val low: Double, val high: Double, val count: Int) {
    val spread get() = if (count > 1) high - low else null
}

internal fun batteryRange(values: List<Double?>): BatteryRange? {
    val valid = values.withIndex().mapNotNull { (index, value) ->
        value?.takeIf { it.isFinite() }?.let { IndexedValue(index, it) }
    }
    val low = valid.minByOrNull { it.value } ?: return null
    val high = valid.maxBy { it.value }
    return BatteryRange(low.index, high.index, low.value, high.value, valid.size)
}

private fun readingNumber(value: Double, layer: BatteryLayer): String =
    String.format(Locale.GERMANY, if (layer == BatteryLayer.THERMAL) "%.1f" else "%.0f", value)

private fun displayReading(value: Double?, layer: BatteryLayer): String =
    value?.let { "${readingNumber(it, layer)} ${layer.unit}" } ?: "—"

private fun tint(value: Double?, range: BatteryRange?): Color {
    if (value == null || range == null) return missingTint
    if (range.high == range.low) return midTint
    val fraction = ((value - range.low) / (range.high - range.low)).coerceIn(0.0, 1.0).toFloat()
    return if (fraction < .5f) lerp(lowTint, midTint, fraction * 2) else lerp(midTint, highTint, fraction * 2 - 1)
}

@Composable
internal fun BatteryMapLink(open: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
            .clickable(role = Role.Button, onClick = open).padding(horizontal = 24.dp, vertical = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(Modifier.size(44.dp)) {
            val pitch = size.width / 4
            val height = size.height / 3
            repeat(3) { row ->
                repeat(4) { col ->
                    drawRect(if (col == 3 && row == 0) orange else midTint,
                        Offset(col * pitch, row * height), Size(pitch - 2.dp.toPx(), height - 2.dp.toPx()))
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Batteriekarte", color = ink, fontSize = 25.sp, lineHeight = 29.sp)
            Text("Zellspannungen und Temperaturen", color = muted, fontSize = 16.sp, lineHeight = 20.sp)
        }
        Text("→", color = orange, fontSize = 28.sp)
    }
}

@Composable
internal fun BatteryMapPage(demo: Boolean, probe: BleProbe, back: () -> Unit, connect: () -> Unit) {
    BackHandler(onBack = back)
    LaunchedEffect(demo, probe.ready) {
        if (!demo && probe.ready) probe.requestModules()
    }
    DisposableEffect(probe) {
        onDispose { probe.clearModuleScan() }
    }

    var layer by rememberSaveable { mutableStateOf(BatteryLayer.VOLTAGE) }
    var selection by rememberSaveable(layer) { mutableIntStateOf(-1) }
    val readings = if (demo) demoMap else probe.modules
    val values = if (layer == BatteryLayer.VOLTAGE) readings.cells else readings.sensors
    val range = remember(values) { batteryRange(values) }
    val selectedGroup = selection.takeIf { it in 0 until MODULE_GROUPS } ?: ((range?.lowIndex ?: 0) / layer.groupSize)

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        .windowInsetsPadding(WindowInsets.safeDrawing)) {
        val pad = if (maxWidth >= 650.dp) 28.dp else 16.dp
        val desiredColumns = if (maxWidth > maxHeight && maxWidth >= 820.dp) 9 else 3
        val minGroupWidth = 118.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val gridWidth = maxWidth - pad * 2 - 24.dp
        val columns = ((gridWidth + 6.dp) / (minGroupWidth + 6.dp)).toInt().coerceIn(1, desiredColumns)
        val rows = (MODULE_GROUPS + columns - 1) / columns
        val rowHeight = ((maxHeight - 616.dp - 9.dp * (rows - 1)) / rows).coerceIn(49.dp, 104.dp)

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = pad),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = back, modifier = Modifier.heightIn(min = 50.dp)) {
                    Text("‹  Batterie", fontSize = 17.sp)
                }
                if (!demo && probe.ready && !probe.moduleRequest) {
                    TextButton(onClick = probe::requestModules, modifier = Modifier.heightIn(min = 50.dp)) {
                        Text("Neu messen", fontSize = 17.sp)
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Batteriekarte", color = ink, fontSize = 42.sp, lineHeight = 48.sp, letterSpacing = (-1).sp)
                Text(when {
                    demo -> "Demo · simulierte Werte"
                    probe.moduleRequest && readings.completedQueries == 0 -> "Messung angefordert · warte auf Adapter"
                    probe.moduleRequest -> "Messung läuft · ${readings.completedQueries} / $MODULE_QUERIES Abfragen"
                    probe.scanned.isNotBlank() -> "Messung abgeschlossen · ${probe.scanned}"
                    else -> probe.status
                }, color = muted, fontSize = 15.sp, lineHeight = 20.sp)
            }
            if (!demo && probe.moduleRequest) {
                LinearProgressIndicator(progress = { readings.completedQueries.toFloat() / MODULE_QUERIES },
                    modifier = Modifier.fillMaxWidth().height(4.dp), color = orange, trackColor = border)
            }
            if (!demo && !probe.ready && !probe.active) {
                TextButton(onClick = connect, modifier = Modifier.heightIn(min = 49.dp)) {
                    Text("OBD2 verbinden →", fontSize = 17.sp)
                }
            }
            LayerSelector(layer) { layer = it; selection = -1 }
            RangeSummary(layer, range) { selection = it / layer.groupSize }

            val groupValues = List(layer.groupSize) { values.getOrNull(selectedGroup * layer.groupSize + it) }
            GroupReading(selectedGroup, layer, groupValues, range)
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).border(1.dp, border)
                .padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                MapLegend(layer)
                for (groups in (0 until MODULE_GROUPS).chunked(columns)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (group in groups) {
                            BatteryGroup(
                                Modifier.weight(1f).height(rowHeight), group, layer,
                                List(layer.groupSize) { values.getOrNull(group * layer.groupSize + it) },
                                selected = selectedGroup == group, range = range,
                                select = { selection = group }
                            )
                        }
                        if (groups.size < columns) Spacer(Modifier.weight((columns - groups.size).toFloat()))
                    }
                }
            }
            Text("Diagnosereihenfolge, Positionen im Akku unbekannt. Farben relativ zur Messung. Grau bedeutet »keine Daten«.",
                color = muted, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(bottom = 20.dp))
        }
    }
}

@Composable
private fun LayerSelector(layer: BatteryLayer, choose: (BatteryLayer) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup().background(MaterialTheme.colorScheme.surface)) {
        BatteryLayer.entries.forEach { option ->
            val selected = option == layer
            Column(Modifier.weight(1f).selectable(selected, role = Role.Tab) { choose(option) }) {
                Box(Modifier.fillMaxWidth().heightIn(min = 56.dp), contentAlignment = Alignment.Center) {
                    Text(option.title, color = if (selected) ink else muted, fontSize = 18.sp)
                }
                Box(Modifier.fillMaxWidth().height(3.dp).background(if (selected) orange else border))
            }
        }
    }
}

@Composable
private fun RangeSummary(layer: BatteryLayer, range: BatteryRange?, select: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(MaterialTheme.colorScheme.surface),
        horizontalArrangement = Arrangement.spacedBy(1.dp)) {
        Column(Modifier.weight(1.3f).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(layer.spread, color = muted, fontSize = 15.sp, lineHeight = 20.sp)
            Text(displayReading(range?.spread, layer), color = ink, fontSize = 34.sp, lineHeight = 39.sp,
                letterSpacing = (-0.8).sp)
            Text("${range?.count ?: 0} / ${MODULE_GROUPS * layer.groupSize} gültig", color = muted,
                fontSize = 13.sp, lineHeight = 18.sp)
        }
        Extreme(Modifier.weight(1f).fillMaxHeight(), "Minimum", range?.lowIndex, range?.low, layer, lowTint, select)
        Extreme(Modifier.weight(1f).fillMaxHeight(), "Maximum", range?.highIndex, range?.high, layer, highTint, select)
    }
}

@Composable
private fun Extreme(
    modifier: Modifier, title: String, index: Int?, value: Double?, layer: BatteryLayer, color: Color,
    select: (Int) -> Unit
) {
    Column(modifier.background(MaterialTheme.colorScheme.background.copy(alpha = 0.42f))
        .clickable(enabled = index != null, role = Role.Button) { index?.let(select) }
        .padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(width = 20.dp, height = 3.dp).background(color))
        Text(title, color = muted, fontSize = 14.sp, lineHeight = 18.sp)
        Text(displayReading(value, layer), color = color, fontSize = 22.sp, lineHeight = 27.sp)
        if (index != null) Text("${layer.item} ${index + 1}", color = muted, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun GroupReading(group: Int, layer: BatteryLayer, values: List<Double?>, range: BatteryRange?) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${if (layer == BatteryLayer.VOLTAGE) "Zellgruppe" else "Sensorgruppe"} ${group + 1}",
            color = ink, fontSize = 17.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            values.forEachIndexed { index, value ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(Modifier.size(width = 15.dp, height = 3.dp).background(tint(value, range)))
                    Text("${layer.item} ${group * layer.groupSize + index + 1}", color = muted,
                        fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(displayReading(value, layer), color = ink, fontSize = 16.sp, lineHeight = 20.sp)
                }
            }
        }
    }
}

@Composable
private fun MapLegend(layer: BatteryLayer) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(if (layer == BatteryLayer.THERMAL) "Kühler" else "Niedriger", color = muted, fontSize = 13.sp)
        Box(Modifier.weight(1f).height(5.dp).background(Brush.horizontalGradient(listOf(lowTint, midTint, highTint))))
        Text(if (layer == BatteryLayer.THERMAL) "Wärmer" else "Höher", color = muted, fontSize = 13.sp)
    }
}

@Composable
private fun BatteryGroup(
    modifier: Modifier, group: Int, layer: BatteryLayer, values: List<Double?>,
    selected: Boolean, range: BatteryRange?, select: () -> Unit
) {
    val groupRange = remember(values) { batteryRange(values) }
    val rangeLabel = remember(groupRange, layer) {
        buildAnnotatedString {
            if (groupRange == null) {
                append("—")
            } else {
                withStyle(SpanStyle(color = lowTint)) { append(readingNumber(groupRange.low, layer)) }
                append("–")
                withStyle(SpanStyle(color = highTint)) { append(readingNumber(groupRange.high, layer)) }
                append(" ${layer.unit}")
            }
        }
    }
    val semanticsLabel = buildString {
        append(if (layer == BatteryLayer.VOLTAGE) "Zellgruppe " else "Sensorgruppe ")
        append(group + 1)
        values.forEachIndexed { index, value ->
            append(", ${layer.item} ${group * layer.groupSize + index + 1} ")
            append(if (value == null) "keine Daten" else displayReading(value, layer))
        }
    }
    Column(modifier.background(MaterialTheme.colorScheme.background)
        .border(1.dp, if (selected) ink else border)
        .selectable(selected, role = Role.Button, onClick = select)
        .semantics { contentDescription = semanticsLabel }
        .padding(horizontal = 7.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text((group + 1).toString().padStart(2, '0'), color = if (selected) ink else muted,
                fontSize = 11.sp, lineHeight = 14.sp)
            Text(rangeLabel, Modifier.weight(1f), color = muted, fontSize = 11.sp, lineHeight = 14.sp,
                textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val gap = 3.dp.toPx()
            val width = (size.width - gap * (values.size - 1)) / values.size
            if (width <= 0f || size.height <= 0f) return@Canvas
            values.forEachIndexed { index, value ->
                val x = index * (width + gap)
                val color = tint(value, range)
                val extreme = value != null && range != null && range.low != range.high &&
                    (value == range.low || value == range.high)
                drawRect(if (extreme) color.copy(alpha = .47f) else color, Offset(x, 0f), Size(width, size.height))
                if (extreme) {
                    val stroke = 1.5.dp.toPx().coerceAtMost(width / 3).coerceAtMost(size.height / 3)
                    drawRect(color, Offset(x + stroke / 2, stroke / 2),
                        Size(width - stroke, size.height - stroke), style = Stroke(stroke))
                    drawCircle(color, minOf(3.dp.toPx(), width / 4, size.height / 4),
                        Offset(x + width / 2, size.height / 2))
                }
            }
        }
    }
}

private val demoMap = ModuleReadings(
    List(MODULE_GROUPS * CELLS_PER_GROUP) { index ->
        when (index) {
            22 -> null
            13 -> 3746.0
            95 -> 3772.0
            else -> 3760.0 + round(7 * cos(index * .16) + 4 * cos(index * .57))
        }
    },
    List(MODULE_GROUPS * SENSORS_PER_GROUP) { index ->
        when (index) {
            17 -> null
            51 -> 32.8
            3 -> 21.3
            else -> round((25.0 + index * .085 + 2.4 * cos(index * .20)) * 10) / 10
        }
    }
)
