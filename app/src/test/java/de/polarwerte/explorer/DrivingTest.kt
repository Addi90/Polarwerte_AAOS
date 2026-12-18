package de.polarwerte.explorer

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking

class DrivingTest {
    @Test fun decodedEcuRepliesFeedAllFiveValues() = runBlocking {
        val session = ObdSession { command ->
            when (command) {
                "22489C" -> "1EC6AE80 06 62 48 9C 05 F5 E1"
                "22489E" -> "1EC6AE80 06 62 48 9E 0B EB C2"
                "224945" -> "1EC6AE80 06 62 49 45 00 1F 04"
                "224801" -> "1EC6AE80 05 62 48 01 61 A8"
                "22DA52" -> "1F002E80 07 62 DA 52 FF 02 58 FF"
                else -> if (command.startsWith("AT")) "OK" else "NO DATA"
            }
        }
        session.initialize()
        val samples = session.snapshot(clock = { 1000L }) { _, _ -> }
        assertEquals(DrivingData("100 kW", "200 kW", "29,4 °C", false, "50 %", "60 %", false),
            drivingData(samples, emptyList(), 2000L))
    }

    @Test fun limitsAndSocUseIndependentSources() {
        val data = drivingData(demoMeasurements, demoRows(0), 0)
        assertEquals(DrivingData("126 kW", "225 kW", "29,4 °C", false, "64,8 %", "68 %", false), data)
    }

    @Test fun noSubstitutionOfEnergyOrInstantaneousPowerForMissingSignals() {
        val data = drivingData(listOf(Measurement(HV_POWER_NAME, -32.0, "kW"),
            Measurement("HV-Ladestand", 0.0, "%")), demoRows(0), 0)
        assertEquals(DrivingData("—", "—", "25 °C", true, "0 %", "—", false), data)
    }

    @Test fun staleReadingsDisappearAndZeroLimitRemainsValid() {
        val input = listOf(Measurement(ObdLabel.CHARGE_LIMIT, 0.0, "kW", 30_000),
            Measurement(ObdLabel.DISCHARGE_LIMIT, 250.0, "kW", 1_000),
            Measurement(ObdLabel.MAX_TEMP, 22.0, "°C", 1_000),
            Measurement("Tacho-Ladestand", 75.0, "%", 30_000))
        val data = drivingData(input, demoRows(0).map { it.copy(sampledMs = 1_000) }, 32_000)
        assertEquals(DrivingData("0 kW", "—", "—", false, "—", "75 %", true), data)
    }

    @Test fun auxiliaryBatteryNeverUsesHighVoltageOrAdapterReadings() {
        val samples = demoMeasurements + Measurement("Adapter", 11.1, "V")
        val actual = dials(CarTab.AUX, samples, emptyList(), 0)
        assertEquals(listOf("13,5 V", "5,2 A", "22,8 °C", "84 %"), actual.map { it.reading })
        val stale = samples.map { it.copy(sampledMs = 1L) }
        assertTrue(dials(CarTab.AUX, stale, emptyList(), 100_000).all { it.reading == "—" })
    }

    @Test fun highVoltageAndDriveTabsKeepDistinctReadings() {
        val battery = dials(CarTab.BATTERY, demoMeasurements, demoRows(0), 0)
        assertEquals("64,8 %", battery[0].reading)
        assertEquals("Anzeige 68 %", battery[0].note)
        assertEquals("-92,4 kW", battery[1].reading)
        assertEquals("In den Akku", battery[1].note)
        assertTrue(battery[2].reading.contains("385 V"))
        assertTrue(battery[2].note.contains("-240 A"))
        assertEquals(6, battery.size)
        val drive = dials(CarTab.DRIVE, demoMeasurements, demoRows(0), 0)
        assertEquals("-92,4 kW", drive.first().reading)
        assertTrue(drive.first().blue)
        assertTrue(drive[2].note.contains("31420 km"))
        assertTrue(drive[4].reading.contains("Nm"))
    }

    @Test fun bmsSocIsFirstAndDisplayedSocIsSecondary() {
        val overview = dials(CarTab.LIMITS, demoMeasurements, demoRows(0), 0)
        assertEquals("SoC · BMS", overview.first().label)
        assertEquals("64,8 %", overview.first().reading)
        assertEquals("Anzeige 68 %", overview.first().note)
        assertEquals(Instrument.BATTERY, overview.first().instrument)
    }

    @Test fun livePowerExpiresAndFallsBackToSignedSystemReading() {
        val rows = demoRows(0).map { it.copy(sampledMs = 20_000L) }
        val obd = listOf(Measurement(HV_POWER_NAME, 18.0, "kW", 15_000L))
        for (tab in listOf(CarTab.LIMITS, CarTab.BATTERY, CarTab.DRIVE)) {
            val draw = dials(tab, obd, rows, 21_000L).first { it.instrument == Instrument.POWER }
            assertEquals("18 kW", draw.reading)
            assertFalse(draw.blue)
            assertEquals("Aus dem Akku", draw.note)
            val charging = dials(tab, obd, rows, 26_000L).first { it.instrument == Instrument.POWER }
            assertEquals("-12,4 kW", charging.reading)
            assertEquals("In den Akku", charging.note)
            val stale = dials(tab, obd, rows, 31_000L).first { it.instrument == Instrument.POWER }
            assertEquals("—", stale.reading)
            assertEquals("", stale.note)
            val idle = dials(tab, listOf(Measurement(HV_POWER_NAME, 0.0, "kW")), emptyList(), 0)
                .first { it.instrument == Instrument.POWER }
            assertEquals("0 kW", idle.reading)
            assertEquals("Kein Leistungsfluss", idle.note)
        }
    }
}
