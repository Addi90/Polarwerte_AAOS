package de.polarwerte.explorer

import org.junit.Assert.*
import org.junit.Test

class TelemetryTest {
    @Test fun signedPower() {
        val rate = signals.getValue("EV_BATTERY_INSTANTANEOUS_CHARGE_RATE")
        assertEquals("-12,40 kW", rate.format(-12400000f))
        assertEquals("0,00 kW", rate.format(0))
    }
    @Test fun units() {
        assertEquals("72,00 km/h", signals.getValue("PERF_VEHICLE_SPEED").format(20))
        assertEquals("1,23 km",signals.getValue("RANGE_REMAINING").format(1230))
        assertEquals("61,00 min",signals.getValue("EV_CHARGE_TIME_REMAINING").format(3660))
    }
    @Test fun excludeIdentifiers() {
        val data = demoRows(0)
        val rows = data + listOf("INFO_VIN","LOCATION","VENDOR").map { data.first().copy(name=it,value="secret") }
        for (json in listOf(false,true)) {
            val text = export(rows,true,json)
            assertFalse(text.contains("secret"))
            assertTrue(text.contains("DEMO"))
            assertTrue(text.contains("EV_BATTERY_LEVEL"))
        }
    }
    @Test fun missingIsNotZero() {
        val row = demoRows(0).first().copy(state=State.DENIED,value="",time="")
        val text = export(listOf(row),false,true)
        assertTrue(text.contains("\"state\":\"DENIED\""))
        assertTrue(text.contains("\"value\":\"\""))
    }
    @Test fun demoUpdates() {
        assertNotEquals(demoRows(0).first().value,demoRows(10).first().value)
    }
}
