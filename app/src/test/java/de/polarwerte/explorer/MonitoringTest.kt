package de.polarwerte.explorer

import org.junit.Assert.*
import org.junit.Test

class MonitoringTest {
    @Test fun retriesAreBounded() {
        assertEquals(listOf(2,4,8,16,32,60,60), (0..6).map(::retrySeconds))
    }

    @Test fun mixedSourcesUseFreshSpeedAndInvertChargeSign() {
        val rows = demoRows(0).map { it.copy(sampledMs = 20_000) }
        val obd = listOf(Measurement("Geschwindigkeit", 40.0, "km/h", 19_000),
            Measurement(HV_POWER_NAME, 3.0, "kW", 1_000))
        val values = DashboardValues(rows, obd, 21_000)
        assertEquals("0 km/h", values.speed().value)
        assertEquals("-12,4 kW", values.batteryPower().value)
        assertEquals(72.23, values.soc!!, 0.01)
        assertNull(DashboardValues(emptyList(), emptyList(), 21_000).soc)
        assertNull(DashboardValues(rows, obd, 31_000).power)
    }

    @Test fun cadenceKeepsPairsTogetherAndLimitsSlowQueries() {
        val plan = PollPlan()
        val samples = (0L..30_000L step 150L).map { plan.next(it, false) }
        assertTrue(samples.all { ("HV-Spannung" in it) == ("HV-Strom" in it) })
        assertTrue(samples.all { ("DC-Spannung" in it) == ("DC-Strom" in it) })
        assertEquals(1, samples.count { "Gesundheit (SoH)" in it })
        assertEquals(21, samples.count { "HV-Strom" in it })
        assertTrue(samples.count { "DC-Strom" in it } >= 12)
        val background = PollPlan()
        assertEquals(7, (0L..30_000L step 250L).count { "HV-Strom" in background.next(it,true) })
    }

    @Test fun unknownCapacityNeverProducesAFakeGauge() {
        val rows = demoRows(0).map { if (it.name == "EV_CURRENT_BATTERY_CAPACITY") it.copy(numeric = 0.0) else it }
        assertNull(DashboardValues(rows, emptyList(), 1L).soc)
        assertEquals(0.0, DashboardValues(rows, listOf(Measurement("HV-Ladestand", 0.0, "%")), 1L).soc)
    }
}
