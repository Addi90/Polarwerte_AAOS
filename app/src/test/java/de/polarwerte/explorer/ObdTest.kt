package de.polarwerte.explorer

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ObdTest {
    private val module = "1EC6AE80 10 0B 62 4B 10 0E 10 0E\r1EC6AE80 21 1A 0E 06 0E 15 00 00"

    @Test fun fragmentedPrompt() {
        val prompt = Prompt()
        assertNull(prompt.append("1EC6AE80 05 62".toByteArray()))
        assertEquals("1EC6AE80 05 62 48 03 01 7D\r",prompt.append(" 48 03 01 7D\r>".toByteArray()))
    }

    @Test fun invalidFrames() {
        for (invalid in listOf(module.replace("21 ","22 "),module.substringBefore('\r'),
            module.replace("4B 10","4B 11"),module.replace("AE80","EE80"),module.replace("62","7F"),
            module.replace("1A","XX"))) {
            assertNull(payload(invalid,Ecu.HV,0x4B10,setOf(8)))
        }
    }

    @Test fun iphoneExamplesAndRoutes() = runBlocking {
        val commands = mutableListOf<String>()
        var address = ""
        var responding = true
        val session = ObdSession { cmd ->
            commands.add(cmd)
            if (cmd.startsWith("ATCRA")) address = cmd.drop(5)
            when {
                cmd=="ATRV" -> "13.1V\r"
                cmd.startsWith("AT") -> "$cmd\rOK\r"
                !responding -> "NO DATA"
                else -> when (cmd) {
                    "224028" -> if (address=="1F402E80") "1F402E80 05 62 40 28 03 20" else "NO DATA"
                    "224801" -> "1EC6AE80 05 62 48 01 61 A8"
                    "224803" -> "1E C6 AE 80 05 62 48 03 01 7D 00 00"
                    "224802" -> "1EC6AE80 05 62 48 02 FF 9C"
                    "22489C" -> "1EC6AE80 06 62 48 9C 05 F5 E1"
                    "22EE16" -> "1EC68E80 05 62 EE 16 31 EC"
                    "2240CD" -> "1F402E80 05 62 40 CD 01 55"
                    "22F40D" -> "1EC6EE80 04 62 F4 0D 48"
                    "224A0E" -> "1EC6EE80 07 62 4A 0E FF FF FF 9C"
                    "2249D4" -> "1ED24E80 07 62 49 D4 00 00 04 01"
                    "22DA52" -> "1F002E80 07 62 DA 52 FF 02 58 FF"
                    else -> "NO DATA"
                }
            }
        }
        session.initialize()
        val values = session.snapshot { _,_ -> }.associate { it.name to it.value }
        assertEquals(30,values.size)
        assertEquals(50.0,values["HV-Ladestand"])
        assertEquals(381.0,values["HV-Spannung"])
        assertEquals(-3.81,values["HV-Leistung"])
        assertEquals(100.0,values["Ladelimit"])
        assertEquals(127.8,values["DC-Strom"])
        assertNull(values["DC-Leistung"])
        assertEquals(13.525,values["12 V · Spannung"])
        assertEquals(80.0,values["12 V · Ladestand"])
        assertEquals(72.0,values["Geschwindigkeit"])
        assertEquals(-10.0,values["Drehzahl hinten"])
        assertEquals(1.0,values["Drehmoment vorn"])
        assertEquals(60.0,values["Tacho-Ladestand"])
        assertEquals(13.1,values["Adapter"])
        assertTrue(commands.windowed(3).contains(listOf("ATSHD01634","ATCRA1EC68E80","ATFCSH1DD01634")))
        assertTrue(commands.all { it.startsWith("AT") || it.matches(Regex("22[0-9A-F]{4}")) })
        responding = false
        assertEquals(listOf("Adapter"),session.snapshot { _,_ -> }.filter { it.value!=null }.map { it.name })
    }

    @Test fun documentedPolestarRepliesWithTrailingBytes() = runBlocking {
        // Recorded 2024 responses in OBDb/Polestar-2 tests/test_cases/2024/commands.
        val session = ObdSession { cmd ->
            when (cmd) {
                "22489C" -> "1EC6AE800762489C07163D98"
                "22489E" -> "1EC6AE800762489E1481E000"
                "224802" -> "1EC6AE8006624802FEFE03"
                "224803" -> "1EC6AE800562480301A9"
                "224945" -> "1EC6AE8006624945030040"
                else -> if (cmd.startsWith("AT")) "OK" else "NO DATA"
            }
        }
        session.initialize()
        val actual = session.snapshot(setOf(ObdLabel.CHARGE_LIMIT, ObdLabel.DISCHARGE_LIMIT,
            ObdLabel.MAX_TEMP, "HV-Spannung", "HV-Strom")) { _, _ -> }.associateBy { it.name }
        assertEquals(118.89792, actual.getValue(ObdLabel.CHARGE_LIMIT).value!!, 0.00001)
        assertEquals(344.055808, actual.getValue(ObdLabel.DISCHARGE_LIMIT).value!!, 0.00001)
        assertEquals(-25.8, actual.getValue("HV-Strom").value!!, 0.00001)
        assertEquals(-10.965, actual.getValue("HV-Leistung").value!!, 0.00001)
        assertEquals("22489C · 4 B", actual.getValue(ObdLabel.CHARGE_LIMIT).diagnostic)
        assertNull(actual.getValue(ObdLabel.MAX_TEMP).value)
        assertTrue(actual.getValue(ObdLabel.MAX_TEMP).diagnostic!!.contains("Außerhalb Wertebereich"))
        assertTrue(actual.getValue(ObdLabel.MAX_TEMP).diagnostic!!.contains("03 00 40"))
    }

    @Test fun powerLimitRejectsUnknownLengthsTruncationAndOutOfRangeValues() = runBlocking {
        var reply = "1EC6AE80 07 62 48 9C 00 00 00 00"
        val session = ObdSession { cmd -> if (cmd.startsWith("AT")) "OK" else reply }
        session.initialize()
        suspend fun charge() = session.snapshot(setOf(ObdLabel.CHARGE_LIMIT)) { _, _ -> }.single()
        assertEquals(0.0, charge().value)
        reply = "1EC6AE80 05 62 48 9C 12 34"
        val unexpected = charge()
        assertNull(unexpected.value)
        assertTrue(unexpected.diagnostic!!.contains("Unerwartete Länge (2 B)"))
        reply = "1EC6AE80 07 62 48 9C 07 16 3D"
        assertNull(charge().value)
        reply = "1EC6AE80 07 62 48 9C FF FF FF 98"
        assertNull(charge().value)
        assertTrue(charge().diagnostic!!.contains("Außerhalb Wertebereich"))
        reply = "NO DATA"
        assertEquals("22489C · NO DATA", charge().diagnostic)
        reply = "1EC6AE80 03 7F 22 31"
        assertTrue(charge().diagnostic!!.contains("7F2231"))
        reply = "1EC6AE80 07 62 F1 90 12 34 56 78"
        assertFalse(charge().diagnostic!!.contains("12345678"))
    }

    @Test fun completeExtendedChargerAndFrontTorqueResponses() = runBlocking {
        // Real multi-frame response lengths from the Polestar OBDb captures.
        fun extendedReply(ecu: Ecu, did: Int, bytes: List<Int>): String {
            val payload = listOf(0x62, did shr 8, did and 255) + bytes
            fun frame(data: List<Int>) = ecu.rx + data.joinToString("") { "%02X".format(it) }
            val frames = mutableListOf(frame(listOf(0x10, payload.size) + payload.take(6)))
            payload.drop(6).chunked(7).forEachIndexed { index, chunk ->
                frames += frame(listOf(0x21 + index) + chunk + List(7 - chunk.size) { 0 })
            }
            return frames.joinToString("\r")
        }
        val session = ObdSession { cmd ->
            when (cmd) {
                "22EE15" -> extendedReply(Ecu.CHARGER, 0xEE15, listOf(0x00, 0x22) + List(22) { 0 })
                "22EE16" -> extendedReply(Ecu.CHARGER, 0xEE16, listOf(0x31, 0xEC) + List(42) { 0 })
                "22EE17" -> extendedReply(Ecu.CHARGER, 0xEE17, listOf(0x0F, 0x0A) + List(42) { 0 })
                "22EE19" -> extendedReply(Ecu.CHARGER, 0xEE19, listOf(24) + List(43) { 0 })
                "22EE1C" -> extendedReply(Ecu.CHARGER, 0xEE1C, listOf(0x00, 0xE6) + List(50) { 0 })
                "2249D4" -> "1ED24E80100F6249D4000001\r1ED24E802184000000010000\r1ED24E802200000000000000"
                else -> if (cmd.startsWith("AT")) "OK" else "NO DATA"
            }
        }
        session.initialize()
        val values = session.snapshot(setOf("Ladegerät Strom", "DC-Strom", "DC-Spannung",
            "Ladegerät", "Ladegerät Spannung", "Drehmoment vorn")) { _, _ -> }.associate { it.name to it.value }
        assertEquals(3.4, values["Ladegerät Strom"])
        assertEquals(127.8, values["DC-Strom"])
        assertEquals(385.0, values["DC-Spannung"])
        assertEquals(24.0, values["Ladegerät"])
        assertEquals(230.0, values["Ladegerät Spannung"])
        assertEquals(-636.0, values["Drehmoment vorn"])
    }

    @Test fun modulesKeepIndicesAndSkipSentinels() = runBlocking {
        val commands = mutableSetOf<String>()
        val session = ObdSession {
            if (it.startsWith("AT")) "OK" else {
                commands.add(it)
                when (it) {
                    "224B10" -> module
                    "224996" -> "1EC6AE80 07 62 49 96 03 5B 02 BC"
                    else -> "NO DATA"
                }
            }
        }
        val progress = mutableListOf<Int>()
        var values = ModuleReadings()
        session.readModules({ true }) {
            values = it
            progress += it.completedQueries
        }
        assertEquals(54, commands.size)
        assertEquals((1..54).toList(), progress)
        assertEquals(108, values.cells.size)
        assertEquals(54, values.sensors.size)
        assertEquals(20.0, batteryRange(values.cells)?.spread)
        assertEquals(15.9, values.sensors[0])
        assertNull(values.sensors[1])
        assertEquals(listOf(3600.0, 3610.0, 3590.0, 3605.0, null), values.cells.take(5))
    }

    @Test fun closingBatteryMapLetsTheCurrentReplyFinishWithoutSendingAnotherQuery() = runBlocking {
        var open = true
        var queries = 0
        val session = ObdSession {
            if (it.startsWith("AT")) "OK" else {
                queries++
                open = false
                module
            }
        }
        session.readModules({ open }) { fail("A closed battery map must ignore the pending reply") }
        assertEquals(1, queries)
    }

    @Test fun failedSetupStopsBeforeReading() = runBlocking {
        val commands = mutableListOf<String>()
        val session = ObdSession { commands.add(it); "?" }
        assertTrue(runCatching { session.initialize() }.isFailure)
        assertEquals(listOf("ATD"),commands)
    }
    @Test fun powerHistoryKeepsSignedReadingsAndExpiresOldSamples() {
        val retained = emptyList<PowerSample>().recordPower(1000L, 15.0)
            .recordPower(2000L, null)
            .recordPower(3000L, -10.0)
            .recordPower(4000L, 0.0)
        assertEquals(listOf(15.0, -10.0, 0.0), retained.map { it.kilowatts })
        assertEquals(listOf(-10.0, 0.0), retained.recordPower(301001L, null).map { it.kilowatts })
        assertTrue(retained.recordPower(304001L, Double.NaN).isEmpty())
    }
}
