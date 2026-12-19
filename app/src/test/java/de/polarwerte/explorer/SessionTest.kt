package de.polarwerte.explorer

import android.app.Service
import android.bluetooth.*
import java.util.UUID
import android.content.Intent
import android.os.Looper
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = PolarApp::class)
@Suppress("DEPRECATION")
class SessionTest {
    @Test fun leavingDashboardKeepsSessionAndNotificationDisconnectCancelsRetry() {
        val app = RuntimeEnvironment.getApplication() as PolarApp
        shadowOf(app).grantPermissions(*blePermissions.toTypedArray())
        val adapter = app.getSystemService(BluetoothManager::class.java).adapter
        shadowOf(adapter).setEnabled(false)
        val probe = app.probe
        val address = "AA:BB:CC:DD:EE:FF"
        probe.connect(adapter.getRemoteDevice(address))
        val controller = Robolectric.buildService(ObdService::class.java).create()
        val service = controller.get()
        assertEquals(Service.START_STICKY, service.onStartCommand(null,0,1))
        assertTrue(probe.waiting)
        probe.show()
        probe.hide()
        assertEquals(address, probe.address)
        assertSame(service, probe.owner)
        assertTrue(probe.active)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        assertTrue(probe.status.contains("4 s"))
        service.onStartCommand(Intent("disconnect"),0,2)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(2))
        assertFalse(probe.active)
        assertNull(probe.address)
        assertNull(probe.owner)
        controller.destroy()
    }

    @Test fun liveGattSurvivesHideAndRestartsAfterLinkLoss() {
        val app = RuntimeEnvironment.getApplication() as PolarApp
        shadowOf(app).grantPermissions(*blePermissions.toTypedArray())
        val adapter = app.getSystemService(BluetoothManager::class.java).adapter
        shadowOf(adapter).setEnabled(true)
        val probe = app.probe
        val device = adapter.getRemoteDevice("AA:BB:CC:DD:EE:01")
        probe.connect(device)
        val controller = Robolectric.buildService(ObdService::class.java).create()
        controller.get().onStartCommand(null,0,1)
        val gatt = shadowOf(device).bluetoothGatts.single()
        val link = shadowOf(gatt)
        fun uuid(id: String) = UUID.fromString("0000$id-0000-1000-8000-00805f9b34fb")
        val uart = BluetoothGattService(uuid("fff0"), BluetoothGattService.SERVICE_TYPE_PRIMARY)
        val input = BluetoothGattCharacteristic(uuid("fff1"), BluetoothGattCharacteristic.PROPERTY_NOTIFY, 0)
        val output = BluetoothGattCharacteristic(uuid("fff2"), BluetoothGattCharacteristic.PROPERTY_WRITE, 0)
        val descriptor = BluetoothGattDescriptor(uuid("2902"), BluetoothGattDescriptor.PERMISSION_WRITE)
        input.addDescriptor(descriptor)
        uart.addCharacteristic(input)
        uart.addCharacteristic(output)
        link.addDiscoverableService(uart)
        link.allowCharacteristicNotification(input)
        link.notifyConnection(device.address)
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        link.gattCallback.onDescriptorWrite(gatt, descriptor, BluetoothGatt.GATT_SUCCESS)
        main.idle()
        fun reply() {
            val command = String(link.latestWrittenBytes).trim()
            val response = when (command) {
                "224867" -> "1EC6AE80 04 62 48 67 62"
                "22491B" -> "1EC6AE80 05 62 49 1B 19 14"
                "224803" -> "1EC6AE80 05 62 48 03 01 7D"
                "224802" -> "1EC6AE80 05 62 48 02 FF 9C"
                else -> if (command.startsWith("AT")) "OK" else "NO DATA"
            }
            link.gattCallback.onCharacteristicWrite(gatt, output, BluetoothGatt.GATT_SUCCESS)
            link.gattCallback.onCharacteristicChanged(gatt, input, "$response\r>".toByteArray())
            main.idle()
        }
        repeat(17) { reply() }
        assertTrue(probe.status, probe.ready)
        probe.show()
        probe.hide()
        assertFalse(link.isClosed)
        // Complete the first HV batch in the background, including the thermal queries.
        for (i in 1..25) {
            if (probe.powerHistory.isNotEmpty()) break
            reply()
        }
        assertEquals(2352.0, probe.readings.single { it.name == ObdLabel.PUMP }.value)
        assertFalse(link.isClosed)
        assertTrue(probe.status, probe.powerHistory.any { it.kilowatts == -3.81 })
        link.notifyDisconnection(device.address)
        main.idle()
        assertTrue(probe.waiting)
        main.idleFor(Duration.ofSeconds(2))
        assertEquals(2, shadowOf(device).bluetoothGatts.size)
        assertTrue(probe.powerHistory.isNotEmpty())
        probe.disconnect()
        assertTrue(shadowOf(shadowOf(device).bluetoothGatts.last()).isClosed)
        controller.destroy()
    }

    @Test fun restoredSessionWaitsForWakeBeforeConnecting() {
        val app = RuntimeEnvironment.getApplication() as PolarApp
        shadowOf(app).grantPermissions(*blePermissions.toTypedArray())
        val adapter = app.getSystemService(BluetoothManager::class.java).adapter
        shadowOf(adapter).setEnabled(true)
        val power = shadowOf(app.getSystemService(android.os.PowerManager::class.java))
        power.setIsInteractive(false)
        val device = adapter.getRemoteDevice("AA:BB:CC:DD:EE:02")
        app.getSharedPreferences("obd", 0).edit().putString("session",device.address).apply()
        val controller = Robolectric.buildService(ObdService::class.java).create()
        controller.get().onStartCommand(null,0,1)
        assertTrue(app.probe.waiting)
        assertTrue(shadowOf(device).bluetoothGatts.isEmpty())
        power.setIsInteractive(true)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, shadowOf(device).bluetoothGatts.size)
        app.probe.disconnect()
        controller.destroy()
    }
}
