package de.polarwerte.explorer

import android.content.Context
import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import androidx.car.app.annotations.RequiresCarApi
import androidx.car.app.model.*
import androidx.car.app.model.Row as CarRow
import androidx.core.graphics.drawable.IconCompat

internal enum class CarTab(val label: String, val icon: Int, val details: DashboardPage) {
    LIMITS("Übersicht", R.drawable.overview, DashboardPage.OVERVIEW),
    BATTERY("Batterie", R.drawable.battery, DashboardPage.BATTERY),
    AUX("12 V", R.drawable.aux, DashboardPage.BATTERY),
    DRIVE("Fahrt", R.drawable.drive, DashboardPage.DRIVE)
}

internal data class Panel(val tab: CarTab, val dials: List<Dial>, val status: String, val parked: Boolean)

private fun Context.symbol(id: Int, tint: CarColor? = null): CarIcon {
    val builder = CarIcon.Builder(IconCompat.createWithResource(this, id))
    if (tint != null) builder.setTint(tint)
    return builder.build()
}

private val secondaryGrey = CarColor.createCustom(Color.rgb(72, 72, 72), Color.rgb(190, 190, 190))

private fun valueText(value: String, color: CarColor): SpannableString = SpannableString(value).apply {
    setSpan(ForegroundCarColorSpan.create(color), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
}

private fun Dial.symbolId(): Int = when (instrument) {
    Instrument.BATTERY -> R.drawable.battery
    Instrument.POWER -> R.drawable.power
    Instrument.LIMIT -> if (blue) R.drawable.plug else R.drawable.drive
    Instrument.TEMPERATURE -> R.drawable.temp
    Instrument.NUMBER -> when (label) {
        "Tempo", "Drehzahl" -> R.drawable.gauge
        "Drehmoment" -> R.drawable.motor
        "Reichweite" -> R.drawable.range
        "Energie" -> R.drawable.energy
        "Spannung", "HV-Spannung" -> R.drawable.voltage
        "Strom", "HV-Strom" -> R.drawable.current
        else -> R.drawable.overview
    }
}

@Suppress("DEPRECATION")
internal fun instrumentList(context: Context, panel: Panel, valueFirst: Boolean,
                            open: (DashboardPage) -> Unit): ListTemplate {
    val items = ItemList.Builder()
    val statusIndex = panel.dials.indexOfFirst { it.instrument == Instrument.POWER }.coerceAtLeast(0)
    panel.dials.forEachIndexed { index, item ->
        val important = item.instrument in listOf(Instrument.BATTERY, Instrument.POWER, Instrument.LIMIT)
        val accent = if (item.reading == "—") secondaryGrey else CarColor.PRIMARY
        // The API 7 tab host refreshes the active tab when a reading changes.
        // On earlier hosts keep the title stable so telemetry cannot use up template steps.
        val iconTint = if (important && item.reading != "—") CarColor.PRIMARY else secondaryGrey
        val row = CarRow.Builder()
            .setTitle(if (valueFirst) item.reading else item.label)
            .addText(valueText(if (valueFirst) item.label else item.reading, accent))
            .setImage(context.symbol(item.symbolId(), iconTint), CarRow.IMAGE_TYPE_LARGE)
        val detail = listOf(item.note, if (index == statusIndex) panel.status else "")
            .filter { it.isNotBlank() }.joinToString(" · ")
        if (detail.isNotBlank()) row.addText(valueText(detail, secondaryGrey))
        items.addItem(row.build())
    }
    if (panel.parked) {
        fun shortcut(title: String, icon: Int, page: DashboardPage) {
            items.addItem(CarRow.Builder().setTitle(title)
                .setImage(context.symbol(icon, CarColor.PRIMARY), CarRow.IMAGE_TYPE_ICON)
                .setOnClickListener(ParkedOnlyOnClickListener.create { open(page) })
                .setBrowsable(true).build())
        }
        shortcut(when (panel.tab) {
            CarTab.DRIVE -> "Fahrdetails"
            CarTab.LIMITS -> "Alle Werte"
            else -> "Batterie"
        }, R.drawable.overview, panel.tab.details)
        shortcut("Batteriekarte", R.drawable.battery, DashboardPage.BATTERY_MAP)
    }
    return ListTemplate.Builder().setSingleList(items.build()).build()
}

@Suppress("DEPRECATION")
internal fun panelTemplate(context: Context, panel: Panel, open: (DashboardPage) -> Unit): PaneTemplate {
    // Older hosts have a single four-row pane. Keep both limits, both SoCs and live power.
    val pane = Pane.Builder()
    val (bms, power, charge, discharge, temp) = panel.dials
    fun row(icon: Int, label: String, value: String) {
        pane.addRow(CarRow.Builder().setTitle(label).addText(valueText(value, CarColor.PRIMARY))
            .setImage(context.symbol(icon, CarColor.PRIMARY), CarRow.IMAGE_TYPE_LARGE).build())
    }
    row(R.drawable.battery, "Ladestand (BMS)", "${bms.reading} · ${bms.note}")
    row(R.drawable.power, "Akkuleistung", listOf(power.reading, power.note, panel.status)
        .filter { it.isNotBlank() }.joinToString(" · "))
    row(R.drawable.drive, "Leistungsgrenzen", "Laden ${charge.reading} · Fahren ${discharge.reading}")
    row(R.drawable.temp, "Akkutemperatur", listOf(temp.reading, temp.note).filter { it.isNotBlank() }.joinToString(" · "))
    if (panel.parked) {
        fun button(label: String, page: DashboardPage) = Action.Builder().setTitle(label)
            .setBackgroundColor(if (page == DashboardPage.BATTERY_MAP) CarColor.DEFAULT else CarColor.PRIMARY)
            .setOnClickListener(ParkedOnlyOnClickListener.create { open(page) }).build()
        pane.addAction(button("Alle Werte", DashboardPage.OVERVIEW))
        pane.addAction(button("Batteriekarte", DashboardPage.BATTERY_MAP))
    }
    return PaneTemplate.Builder(pane.build()).setTitle("Polarwerte").setHeaderAction(Action.APP_ICON).build()
}

@RequiresCarApi(6)
internal fun tabbedPanel(context: Context, panel: Panel, select: (CarTab) -> Unit,
                         valueFirst: Boolean, open: (DashboardPage) -> Unit): TabTemplate {
    val builder = TabTemplate.Builder(object : TabTemplate.TabCallback {
        override fun onTabSelected(tabContentId: String) {
            CarTab.entries.firstOrNull { it.name == tabContentId }?.let(select)
        }
    }).setHeaderAction(Action.APP_ICON)
    CarTab.entries.forEach {
        builder.addTab(Tab.Builder().setContentId(it.name).setTitle(it.label).setIcon(context.symbol(it.icon)).build())
    }
    return builder.setActiveTabContentId(panel.tab.name)
        .setTabContents(TabContents.Builder(instrumentList(context, panel, valueFirst, open)).build()).build()
}
