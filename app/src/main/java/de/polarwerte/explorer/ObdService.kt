package de.polarwerte.explorer

import android.annotation.SuppressLint
import android.app.*
import android.bluetooth.BluetoothManager
import android.content.*
import android.content.pm.ServiceInfo
import android.os.*
import androidx.compose.runtime.*
import androidx.car.app.activity.CarAppActivity

class PolarApp : Application() {
    var demo by mutableStateOf(false)
    val probe by lazy { BleProbe(this) }
}

internal fun retrySeconds(attempt: Int) = (2 shl attempt.coerceIn(0, 5)).coerceAtMost(60)

// The activity only requests a session. This started service owns all reconnects.
class ObdService : Service() {
    private val probe get() = (application as PolarApp).probe
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val timer = Handler(Looper.getMainLooper())
    private var attempts = 0
    private val retry = Runnable { openLink() }
    private val wake = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_ON && probe.waiting) openLink()
        }
    }

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(NotificationChannel("obd", "OBD2", NotificationManager.IMPORTANCE_LOW))
        registerReceiver(wake, IntentFilter(Intent.ACTION_SCREEN_ON))
    }

    private fun notification(message: String): Notification {
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, CarAppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, ObdService::class.java)
            .setAction("disconnect"), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this,"obd").setSmallIcon(R.drawable.bluetooth)
            .setContentTitle("Polarwerte · OBD2").setContentText(message).setOngoing(true)
            .setOnlyAlertOnce(true).setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Trennen", stop).build()).build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "disconnect" || probe.address == null || !probe.permitted()) {
            probe.disconnect()
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startForeground(8, notification("Verbindung wird aufgebaut …"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (_: RuntimeException) {
            probe.disconnect("Hintergrunddienst nicht verfügbar")
            stopSelf()
            return START_NOT_STICKY
        }
        probe.owner = this
        if (!probe.active || probe.waiting) openLink()
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun openLink() {
        timer.removeCallbacks(retry)
        val address = probe.address ?: return
        if (!probe.permitted()) return probe.disconnect("Bluetooth-Zugriff fehlt")
        if (!getSystemService(PowerManager::class.java).isInteractive) {
            probe.waiting = true
            probe.status = "Warte auf Fahrzeug"
            return
        }
        val device = runCatching {
            getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }
                ?.getRemoteDevice(address)
        }.getOrNull()
        if (device == null) schedule("Bluetooth nicht verfügbar") else probe.open(device)
    }

    @SuppressLint("MissingPermission")
    internal fun schedule(reason: String) {
        timer.removeCallbacks(retry)
        val seconds = retrySeconds(attempts++)
        probe.waiting = true
        probe.status = "$reason · neuer Versuch in $seconds s"
        notifications.notify(8, notification(probe.status))
        timer.postDelayed(retry, seconds * 1000L)
    }

    @SuppressLint("MissingPermission")
    internal fun connected() {
        notifications.notify(8, notification("Verbunden · Messung im Hintergrund"))
    }

    internal fun stable() { attempts = 0 }
    internal fun cancelRetry() = timer.removeCallbacks(retry)
    override fun onBind(intent: Intent) = null
    override fun onDestroy() {
        cancelRetry()
        unregisterReceiver(wake)
        if (probe.owner === this) {
            probe.owner = null
            probe.stop()
        }
        super.onDestroy()
    }
}
