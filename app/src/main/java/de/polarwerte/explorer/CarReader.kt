package de.polarwerte.explorer

import android.car.Car
import android.car.VehiclePropertyIds
import android.car.hardware.CarPropertyValue
import android.car.hardware.property.CarPropertyManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

val carPermissions = signals.values.map { "android.car.permission.CAR_"+it.permission }.distinct()

// Only the single background reader thread owns this connection.
@Suppress("DEPRECATION")
class CarReader(private val context: Context) {
    private var car: Car? = null
    private var configs: List<android.car.hardware.CarPropertyConfig<*>>? = null
    private var subscribed: CarPropertyManager? = null
    private class Events : CarPropertyManager.CarPropertyEventCallback {
        val latest = ConcurrentHashMap<Pair<Int,Int>, CarPropertyValue<*>>()
        override fun onChangeEvent(value: CarPropertyValue<*>) {
            latest[value.propertyId to value.areaId] = value
        }
        override fun onErrorEvent(id: Int, area: Int) {
            latest.remove(id to area)
        }
    }
    private var events = Events()

    fun invalidate() {
        runCatching { subscribed?.unregisterCallback(events) }
        subscribed = null
        events = Events()
        configs = null
    }
    fun close() {
        invalidate()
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
        val properties = configs ?: manager.propertyList.also { list ->
            configs = list
            subscribed = manager
            for (config in list) {
                if (config.changeMode != 0 && config.access and 1 != 0 &&
                    VehiclePropertyIds.toString(config.propertyId) in signals) {
                    // Older AAOS versions can reject individual subscriptions. Read those directly.
                    runCatching { manager.registerCallback(events, config.propertyId, 1f) }
                }
            }
        }
        for (config in properties) {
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
                    val sample = events.latest[id to area]?.takeUnless {
                        config.changeMode == 2 && SystemClock.elapsedRealtimeNanos() - it.timestamp > 5_000_000_000L
                    } ?: manager.getProperty<Any>(id,area)
                    if (sample == null || sample.status != CarPropertyValue.STATUS_AVAILABLE || sample.value == null)
                        row.copy(state = State.EMPTY)
                    else {
                        val age = (SystemClock.elapsedRealtimeNanos()-sample.timestamp).coerceAtLeast(0)
                        val stamp = if (sample.timestamp > 0) Instant.now().minusNanos(age).toString() else ""
                        row.copy(state = State.OK,value = signal.format(sample.value),time = stamp,
                            numeric = (sample.value as? Number)?.toDouble()?.takeIf { it.isFinite() }?.times(signal.factor),
                            flag = sample.value as? Boolean, sampledMs = sample.timestamp / 1_000_000L)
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
