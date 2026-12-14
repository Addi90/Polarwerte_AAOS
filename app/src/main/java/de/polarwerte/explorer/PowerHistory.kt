package de.polarwerte.explorer

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sin

internal data class PowerSample(val timestampMs: Long, val kilowatts: Double)
internal const val POWER_HISTORY_DURATION_MS = 300_000L
internal const val HV_POWER_NAME = "HV-Leistung"

internal fun List<PowerSample>.recordPower(timestampMs: Long, kilowatts: Double?): List<PowerSample> {
    val recent = dropWhile { timestampMs - it.timestampMs > POWER_HISTORY_DURATION_MS }
    return if (kilowatts != null && kilowatts.isFinite()) recent + PowerSample(timestampMs, kilowatts) else recent
}

private val demoHistory = (0..60).map { index ->
    val time = index * 5000L
    val power = when {
        index < 49 -> (sin(index * 0.26) * 29 + sin(index * 0.62) * 25 + 21)
        index < 60 -> -76.0 - 14.0 * sin(index.toDouble())
        else -> DEMO_HV_POWER
    }
    PowerSample(time, power)
}

@Composable
internal fun PowerHistory(history: List<PowerSample>, demo: Boolean, plotHeight: Dp, wide: Boolean) {
    var minutes by rememberSaveable { mutableIntStateOf(2) }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(demo, history.isNotEmpty()) {
        if (!demo && history.isNotEmpty()) {
            while (true) {
                now = SystemClock.elapsedRealtime()
                delay(1_000)
            }
        }
    }

    val duration = minutes * 60_000L
    val end = if (demo) POWER_HISTORY_DURATION_MS else maxOf(now, history.lastOrNull()?.timestampMs ?: now)
    val entries = if (demo) demoHistory else history
    val points = remember(entries, end, duration) { entries.filter { it.timestampMs in (end - duration)..end } }
    val maxPower = points.maxOfOrNull { abs(it.kilowatts) } ?: 0.0
    val scale = maxOf(20.0, ceil(maxPower / 20) * 20)

    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(if (wide) 24.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Leistungsverlauf", color = ink, fontSize = if (wide) 29.sp else 22.sp, lineHeight = 32.sp)
                Text(if (points.isEmpty()) "Hochvolt-Akku" else "Hochvolt-Akku · ${points.size} Messpunkte",
                    color = muted, fontSize = 15.sp, lineHeight = 19.sp)
            }
            Row(Modifier.selectableGroup().border(1.dp, border)) {
                listOf(2, 5).forEach { option ->
                    val selected = option == minutes
                    Box(
                        Modifier.background(if (selected) border else MaterialTheme.colorScheme.surface)
                            .selectable(selected, role = Role.Tab) { minutes = option }
                            .heightIn(min = 48.dp).padding(horizontal = if (wide) 14.dp else 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("$option min", color = if (selected) ink else muted, fontSize = 15.sp, maxLines = 1)
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().height(plotHeight), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.width(64.dp).fillMaxHeight(), horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.SpaceBetween) {
                Text("+${scale.toInt()} kW", color = muted, fontSize = 12.sp)
                Text("0", color = muted, fontSize = 12.sp)
                Text("−${scale.toInt()} kW", color = muted, fontSize = 12.sp)
            }
            Box(Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colorScheme.background)) {
                Canvas(Modifier.fillMaxSize()) {
                    val edge = 2.dp.toPx()
                    val height = size.height - edge * 2
                    val baseline = size.height / 2
                    val width = size.width - edge * 2
                    if (width <= 0f || height <= 0f) return@Canvas
                    for (step in 0..4) {
                        val y = edge + step * height / 4
                        drawLine(if (step == 2) border.copy(alpha = 0.95f) else border.copy(alpha = 0.42f),
                            Offset(edge, y), Offset(size.width - edge, y), 1.dp.toPx())
                        val x = edge + step * width / 4
                        drawLine(border.copy(alpha = 0.42f), Offset(x, edge), Offset(x, size.height - edge), 1.dp.toPx())
                    }
                    val barWidth = (width * (3000f / duration)).coerceIn(2.dp.toPx(), 15.dp.toPx()).coerceAtMost(width)
                    for (sample in points) {
                        val progress = (sample.timestampMs - (end - duration)).toFloat() / duration
                        val x = (edge + progress * width - barWidth / 2).coerceIn(0f, size.width - barWidth)
                        val delta = (sample.kilowatts / scale).toFloat() * height / 2
                        if (sample.kilowatts == 0.0) {
                            drawCircle(border.copy(alpha = 0.95f), 2.dp.toPx(), Offset(x + barWidth / 2, baseline))
                        } else {
                            drawRect(if (sample.kilowatts > 0) orange else chargingBlue,
                                Offset(x, minOf(baseline, baseline - delta)),
                                Size(barWidth, abs(delta).coerceAtLeast(1.dp.toPx())))
                        }
                    }
                }
                if (points.isEmpty()) {
                    Text("Warte auf Akkuleistung vom OBD2-Adapter.", Modifier.align(Alignment.Center)
                        .padding(14.dp).background(MaterialTheme.colorScheme.background),
                        color = muted, fontSize = 16.sp, lineHeight = 21.sp)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 74.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("vor $minutes min", color = muted, fontSize = 14.sp)
            Text("jetzt", color = muted, fontSize = 14.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val draw = points.maxOfOrNull { it.kilowatts }?.takeIf { it > 0 }
            val charge = points.minOfOrNull { it.kilowatts }?.takeIf { it < 0 }?.let(::abs)
            PowerPeak("Max. Entnahme", draw, orange, Modifier.weight(1f))
            PowerPeak("Max. in den Akku", charge, chargingBlue, Modifier.weight(1f))
        }
    }
}

@Composable
private fun PowerPeak(label: String, power: Double?, tint: Color, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).background(tint))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = muted, fontSize = 14.sp)
            Text(power?.let { Measurement("", it, "kW").display() } ?: "—", color = ink,
                fontSize = 20.sp, lineHeight = 24.sp)
        }
    }
}
