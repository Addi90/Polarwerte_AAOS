package de.polarwerte.explorer

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class EnergyTest {
    @Test fun heaterUsesSingleCompleteClimateReplyAndRejectsBadFrames() = runBlocking {
        val commands = mutableListOf<String>()
        var reply = "1F422E801008624345000000\r1F422E802100000000000000"
        val session = ObdSession {
            commands += it
            if (it.startsWith("AT")) "OK" else reply
        }
        suspend fun read() = session.snapshot(setOf(ObdLabel.HEATER, ObdLabel.REQUEST)) { _, _ -> }.map { it.value }
        assertEquals(listOf(0.0, 0.0), read())
        assertTrue("ATSHD01A11" in commands && "ATCRA1F422E80" in commands)
        assertEquals(1, commands.count { it == "224345" })
        reply = "1F422E8010086243453C0122\r1F422E8021012C0000000000"
        assertEquals(listOf(5.8, 6.0), read())
        for (invalid in listOf(reply.substringBefore("\r"), reply.replace("1F42","1F40"),
            reply.replace("0122", "FFFF").replace("012C", "FFFF"), "1F422E80066243453C0122")) {
            reply = invalid
            assertTrue(read().all { it == null })
        }
    }

    @Test fun experimentalPumpAndAverageRejectOutOfRange() = runBlocking {
        var valid = true
        val session = ObdSession {
            when (it) {
                "224867" -> "1EC6AE8004624867" + if (valid) "62" else "FF"
                "22491B" -> "1EC6AE800562491B" + if (valid) "1914" else "0000"
                else -> "OK"
            }
        }
        suspend fun read() = session.snapshot(setOf(ObdLabel.PUMP, ObdLabel.AVG_TEMP)) { _, _ -> }.map { it.value }
        assertEquals(14.2, read().first()!!, 0.001)
        assertEquals(2352.0, read().last())
        valid = false
        assertTrue(read().all { it == null })
    }

    @Test fun inferenceRequiresSustainedHeatFlowAndTemperatureTrend() {
        val r = winterExample
        assertTrue(r.heatingLikely)
        assertEquals(36.0, r.gain)
        assertEquals(0.83111, r.heaterEnergy!!, .0001)
        assertFalse(r.copy(inlet = 25.0).heatingLikely)
        assertFalse(r.copy(pump = null).heatingLikely)
        assertFalse(r.copy(history = r.history.takeLast(10)).heatingLikely)
        assertFalse(r.copy(heater = null).heatingLikely)
        assertFalse(r.copy(history = r.history.map { it.copy(heater = null) }).heatingLikely)
    }

    @Test fun historyBoundsAndGaps() {
        var h = emptyList<ThermalPoint>()
        for (t in 0L..900_000L step 5000) {
            h = h.recordThermal(listOf(Measurement(ObdLabel.HEATER, 6.0, "kW", t)), t)
        }
        assertEquals(121, h.size)
        assertEquals(1.0, winterExample.copy(history = h).heaterEnergy!!, .0001)
        assertNull(winterExample.copy(history = h.recordThermal(emptyList(), 905_000)).heaterEnergy)
        assertEquals(1, h.recordThermal(emptyList(), 920_000).size)
    }

    @Test fun drivingShowsHeaterAndLabelsObdAverage() {
        val samples = listOf(Measurement(ObdLabel.AVG_TEMP, 14.2, "°C"),
            Measurement(ObdLabel.HEATER, 5.8, "kW"))
        val instruments = dials(CarTab.LIMITS, samples, demoRows(0), 0)
        assertTrue(instruments[1].note.contains("HV-Heizung 5,8 kW"))
        assertEquals("14,2 °C", instruments[4].reading)
        assertEquals("Ø OBD2", instruments[4].note)
    }

    @Test fun onlySplitSynchronizedUnpluggedDraw() {
        fun report(plug: Boolean? = false, draw: Double = 7.25, stamp: Long = 20_000L) =
            energyReport(listOf(Measurement(ObdLabel.HEATER, 5.8, "kW", stamp)),
                demoRows(0).map { it.copy(flag = plug, numeric = -draw, sampledMs = 20_000) },
                emptyList(), 20_000)
        assertEquals(1.45, report().rest!!, .0001)
        assertNull(report(true).rest)
        assertNull(report(null).rest)
        assertNull(report(draw = -7.0).rest)
        assertNull(report(draw = 1.0).rest)
        assertNull(report(stamp = 16_000).rest)
        assertNull(report(stamp = 1).heater)
    }
}
