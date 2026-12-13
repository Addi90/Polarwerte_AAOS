package de.polarwerte.explorer

import android.car.Car
import android.car.VehiclePropertyIds
import android.car.hardware.CarPropertyValue
import android.car.hardware.property.CarPropertyManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import java.time.Instant

val carPermissions = signals.values.map { "android.car.permission.CAR_"+it.permission }.distinct()

// Only the single background reader thread owns this connection.
class CarReader(private val context: Context) {
    private var car: Car? = null
    fun close() {
        runCatching { car?.disconnect() }
        car = null
    }

    fun snapshot(): List<Row> {
        if (car?.isConnected != true) {
            close()
            car = Car.createCar(context)
        }
        val manager = car?.getCarManager(Car.PROPERTY_SERVICE) as? CarPropertyManager
            ?: error("Fahrzeugdienst nicht verbunden")
        val rows = mutableListOf<Row>()
        for (config in manager.propertyList) {
            val id = config.propertyId
            val name = VehiclePropertyIds.toString(id)
            val signal = signals[name]
            val rate = when(config.changeMode) {
                0 -> "Statisch"
                1 -> "Bei Änderung"
                else -> "${config.minSampleRate}–${config.maxSampleRate} Hz"
            }
            for (area in config.areaIds.ifEmptyArray()) {
                val row = Row(name,id,area,config.propertyType.simpleName,rate,State.META)
                if (signal == null || config.access and 1 == 0) {
                    rows += row
                    continue
                }
                rows += try {
                    val sample = manager.getProperty<Any>(id,area)
                    if (sample == null || sample.status != CarPropertyValue.STATUS_AVAILABLE || sample.value == null)
                        row.copy(state = State.EMPTY)
                    else {
                        val age = (SystemClock.elapsedRealtimeNanos()-sample.timestamp).coerceAtLeast(0)
                        val stamp = if (sample.timestamp > 0) Instant.now().minusNanos(age).toString() else ""
                        row.copy(state = State.OK,value = signal.format(sample.value),time = stamp)
                    }
                } catch (_: SecurityException) {
                    row.copy(state = State.DENIED)
                } catch (e: RuntimeException) {
                    row.copy(state = if (e.javaClass.simpleName.contains("NotAvailable")) State.EMPTY else State.ERROR)
                }
            }
        }
        for ((name, signal) in signals) if (rows.none { it.name == name }) {
            val granted = context.checkSelfPermission("android.car.permission.CAR_"+signal.permission) == PackageManager.PERMISSION_GRANTED
            val id = runCatching { VehiclePropertyIds::class.java.getField(name).getInt(null) }.getOrNull()
            rows += Row(name,id,null,"—","—",if (granted) State.ABSENT else State.DENIED)
        }
        return rows.sortedBy { signals.keys.indexOf(it.name).let { i -> if (i < 0) Int.MAX_VALUE else i } }
    }

    private fun IntArray.ifEmptyArray() = if (isEmpty()) intArrayOf(0) else this
}
