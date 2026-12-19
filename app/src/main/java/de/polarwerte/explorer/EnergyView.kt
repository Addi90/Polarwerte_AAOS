package de.polarwerte.explorer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

private fun Double?.unit(symbol: String) = this?.let { compact(it, symbol) } ?: "—"

@Composable
private fun PairRow(left: Tile, right: Tile) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (tile in listOf(left, right)) {
            Column(Modifier.weight(1f).background(MaterialTheme.colorScheme.surface).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(tile.title, color = muted, fontSize = 22.sp)
                Text(tile.value, color = ink, fontSize = 44.sp, lineHeight = 50.sp)
                tile.caption?.let { Text(it, color = muted, fontSize = 19.sp) }
            }
        }
    }
}

@Composable
internal fun EnergyView(report: EnergyReport, radar: Boolean) = with(report) {
    val duration = if (seconds >= 60 && seconds % 60 == 0L) "${seconds / 60} min" else if (seconds >= 60) "${seconds / 60} min ${seconds % 60} s" else "$seconds s"
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(if (radar) R.drawable.temp else R.drawable.power), null,
                Modifier.size(34.dp), orange)
            Text(if (radar) status else when {
                net == null -> "Akkuleistung unbekannt"
                net < 0 -> "In den Akku"
                net == 0.0 -> "Kein Leistungsfluss"
                else -> "Aus dem Akku"
            }, color = ink, fontSize = 32.sp, lineHeight = 40.sp)
        }
        if (radar) {
            PairRow(Tile("HV-Heizung", heater.unit("kW"), "Angefordert  ${request.unit("kW")}"),
                Tile("Akkutemperatur", temperature.unit("°C"), "Durchschnitt"))
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Max. Ladeleistung", color = ink, fontSize = 20.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(limit.unit("kW"), Modifier.weight(1f), color = ink, fontSize = 46.sp)
                    gain?.let { Text((if (it > 0) "+" else "") + it.unit("kW"), color = orange, fontSize = 25.sp) }
                }
                if (history.size >= 2 && limit != null && history.count { it.limit != null } >= 2) {
                    ThermalCurve(history, 160, ThermalPoint::limit)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("vor $duration  ·  ${history.first().limit.unit("kW")}", color = muted)
                        Text("jetzt", color = muted)
                    }
                } else Text("Warte auf Messreihe · bis zu 10 min", color = muted)
            }
            PairRow(Tile("Kühlmittel ein", inlet.unit("°C"), "Auslass  ${outlet.unit("°C")}"),
                Tile("Akkupumpe", pump.unit("U/min"), "Ist-Drehzahl"))
            rise?.let {
                Text("Vorlauf in $duration   " + (if (it > 0) "+" else "") + it.unit("°C"), color = ink, fontSize = 21.sp)
            }
            Text(when {
                heater == null -> "Für die Erkennung werden aktuelle OBD2-Heizdaten benötigt."
                heatingLikely -> "Die Pumpe läuft und der Vorlauf wird wärmer. Das Ziel der Heizung ist unbekannt."
                else -> "Die HV-Heizung kann auch den Innenraum erwärmen. Eine Vorkonditionierung ist nicht bestätigt."
            }, color = muted, fontSize = 19.sp, lineHeight = 25.sp)
        } else {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(net?.let { abs(it) }.unit("kW"), color = ink, fontSize = 52.sp, lineHeight = 56.sp)
                if (rest != null && net != null && net > 0 && heater != null) {
                    val share = (heater / net).toFloat()
                    Box(Modifier.fillMaxWidth().height(16.dp).background(border)) {
                        Box(Modifier.fillMaxWidth(share).fillMaxHeight().background(orange))
                    }
                    Text("HV-Heizung  ${compact(100.0 * share, "%")}", color = orange, fontSize = 21.sp)
                }
                Text(when {
                    connected == true -> "Kabel verbunden · keine Aufteilung bei externer Versorgung."
                    net != null && net < 0 -> "Energie fließt in den Akku. Eine Aufteilung ist nicht möglich."
                    connected == null -> "Kabelstatus unbekannt · keine Aufteilung."
                    rest == null -> "Für die Aufteilung fehlen zeitlich passende, plausible Messwerte."
                    else -> "Geschätzte Aufteilung der Nettoentnahme. Der Rest enthält alle weiteren Lasten."
                }, color = muted, fontSize = 19.sp, lineHeight = 25.sp)
            }
            PairRow(Tile("HV-Heizung", heater.unit("kW")), Tile("Übrige Leistung", rest.unit("kW")))
            PairRow(Tile("Heizenergie", heaterEnergy.unit("kWh"), "Letzte $duration"),
                Tile("Heizanforderung", request.unit("kW"), "Soll-Leistung"))
            if (heater != null && history.size >= 2 && history.count { it.heater != null } >= 2) {
                Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("HV-Heizung · letzte $duration", color = ink, fontSize = 21.sp)
                    ThermalCurve(history, 100, ThermalPoint::heater)
                    Text("Spitze  ${history.mapNotNull { it.heater }.max().unit("kW")}", color = muted)
                }
            }
            Text("Die Heizenergie wird aus der gemessenen Heizleistung über höchstens zehn Minuten berechnet.",
                color = muted, fontSize = 19.sp, lineHeight = 25.sp)
        }
    }
}

@Composable
private fun ThermalCurve(points: List<ThermalPoint>, height: Int, value: (ThermalPoint) -> Double?) {
    val start = points.first().time
    val span = points.last().time - start
    val peak = points.mapNotNull(value).max().coerceAtLeast(1.0) * 1.15
    Canvas(Modifier.fillMaxWidth().height(height.dp)) {
        for (i in 0..2) {
            val y = size.height * i / 2
            drawLine(border, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        var previous: Offset? = null
        for (point in points) {
            val pos = value(point)?.let { Offset(size.width * (point.time - start) / span,
                size.height * (1f - (it / peak).toFloat())) }
            previous?.let { if (pos != null) drawLine(orange, it, pos, 3.dp.toPx()) }
            previous = pos
        }
    }
}
