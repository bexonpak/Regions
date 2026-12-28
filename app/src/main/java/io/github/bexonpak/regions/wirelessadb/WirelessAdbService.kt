package io.github.bexonpak.regions.wirelessadb

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import io.github.bexonpak.regions.R
import io.github.bexonpak.regions.feature.regions.MainActivity
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull

/** Foreground only while the user is explicitly authorizing Regions in Settings. */
@RequiresApi(30)
class WirelessAdbService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var discovery: LocalAdbDiscovery? = null
    private var pairEndpoint: LocalAdbEndpoint? = null
    private var connectEndpoint: LocalAdbEndpoint? = null
    private var replyNonce = ""
    @Volatile private var active = false
    private var busy = false
    private var paired = false
    private var connecting = false
    private var attempt = 0
    private var connectScanTimeout: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_BEGIN -> if (!active) startSession()
            ACTION_CANCEL -> if (active) finish(null) else stopSelf()
            ACTION_PAIR -> if (active) submit(intent) else stopSelf()
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startSession() {
        active = true
        startForeground(NOTIFICATION_ID, notification(R.string.wifiAdbSearching))
        NotificationManagerCompat.from(this).cancel(RESULT_NOTIFICATION_ID)
        if (WirelessAdbTransport.hasPermission(this)) {
            finish(R.string.wifiAdbSuccess)
            return
        }
        discovery = LocalAdbDiscovery(this, ::onEndpointChanged, setOf(AdbServiceKind.PAIRING)) {
            finish(R.string.wifiAdbFailure)
        }
        discovery?.start()
        scope.launch {
            delay(SESSION_TIMEOUT)
            if (active) finish(R.string.wifiAdbExpired)
        }
    }

    private fun onEndpointChanged(kind: AdbServiceKind, endpoint: LocalAdbEndpoint?) {
        if (!active) return
        when (kind) {
            AdbServiceKind.PAIRING -> {
                val newlyAvailable = endpoint != null && endpoint != pairEndpoint
                pairEndpoint = endpoint
                replyNonce = UUID.randomUUID().toString()
                if (!busy && !paired) update(
                    if (endpoint == null) R.string.wifiAdbSearching else R.string.wifiAdbPairingReady,
                    alert = newlyAvailable
                )
            }
            AdbServiceKind.CONNECT -> {
                connectEndpoint = endpoint
                if (paired && !connecting && endpoint != null) connect()
            }
        }
    }

    private fun submit(intent: Intent) {
        if (busy || paired || intent.getStringExtra(EXTRA_NONCE) != replyNonce) return
        val endpoint = pairEndpoint ?: return
        val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(REMOTE_CODE)?.toString()?.trim().orEmpty()
        if (!LocalAdbEndpoint.validCode(code)) {
            update(R.string.wifiAdbInvalidCode)
            return
        }
        busy = true
        update(R.string.wifiAdbPairing)
        scope.launch {
            val success = try {
                withTimeoutOrNull(25_000L) {
                    runInterruptible(Dispatchers.IO) { WirelessAdbTransport.pair(endpoint, code) }
                } == true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (!active) return@launch
            busy = false
            if (!success) {
                update(if (pairEndpoint == null) R.string.wifiAdbSearching else R.string.wifiAdbPairFailed)
                return@launch
            }
            paired = true
            pairEndpoint = null
            replyNonce = ""
            startConnectDiscovery()
        }
    }

    // ADB pairing can change the active TLS connect advertisement. Browse again
    // after pairing instead of depending on a result from the previous scan.
    private fun startConnectDiscovery(retry: Boolean = false) {
        if (!active || !paired || connecting) return
        connectScanTimeout?.cancel()
        discovery?.stop()
        connectEndpoint = null
        update(R.string.wifiAdbConnecting)
        discovery = LocalAdbDiscovery(this, ::onEndpointChanged, setOf(AdbServiceKind.CONNECT)) {
            if (active) finish(R.string.wifiAdbConnectNotFound)
        }
        discovery?.start()
        if (!active) return
        connectScanTimeout = scope.launch {
            delay(15_000L)
            if (active && paired && !connecting && connectEndpoint == null) {
                if (retry) finish(R.string.wifiAdbConnectNotFound)
                else startConnectDiscovery(retry = true)
            }
        }
    }

    private fun connect() {
        val endpoint = connectEndpoint ?: return
        if (!active || !paired || connecting || attempt >= 2) return
        connectScanTimeout?.cancel()
        connecting = true
        attempt++
        update(R.string.wifiAdbGranting)
        scope.launch {
            val granted = try {
                withTimeoutOrNull(20_000L) {
                    runInterruptible(Dispatchers.IO) { WirelessAdbTransport.grant(this@WirelessAdbService, endpoint) { active } }
                } == true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("RegionsWiFiAdb", "Connection or grant failed: " + e.javaClass.simpleName)
                false
            }
            if (!active) return@launch
            if (granted || WirelessAdbTransport.hasPermission(this@WirelessAdbService)) {
                connecting = false
                finish(R.string.wifiAdbSuccess)
            } else if (attempt < 2) {
                update(R.string.wifiAdbConnecting)
                delay(1500)
                connecting = false
                if (active) startConnectDiscovery()
            } else {
                connecting = false
                finish(R.string.wifiAdbFailure)
            }
        }
    }

    private fun update(message: Int, alert: Boolean = false) {
        if (active) NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification(message, alert = alert))
    }

    private fun notification(message: Int, done: Boolean = false, alert: Boolean = false): Notification {
        val manager = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_wifi_adb_notification)
            .setContentTitle(getString(R.string.wifiAdbTitle))
            .setContentText(getString(message))
            .setStyle(NotificationCompat.BigTextStyle().bigText(getString(message)))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setLocalOnly(true)
            .setOnlyAlertOnce(!alert)
            .setOngoing(!done)
            .setAutoCancel(done)
            .setContentIntent(PendingIntent.getActivity(
                this, 1, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            ))
        if (done) {
            manager.setTimeoutAfter(120_000L)
        } else {
            if (pairEndpoint != null && !busy && !paired) {
                val reply = Intent(this, WirelessAdbService::class.java).setAction(ACTION_PAIR)
                    .putExtra(EXTRA_NONCE, replyNonce)
                    .setData(android.net.Uri.parse("regions-wifi-adb:reply/$replyNonce"))
                val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val replyIntent = PendingIntent.getService(this, 2, reply, PendingIntent.FLAG_CANCEL_CURRENT or mutable)
                val input = RemoteInput.Builder(REMOTE_CODE).setLabel(getString(R.string.wifiAdbCodeHint)).build()
                manager.addAction(NotificationCompat.Action.Builder(
                    R.drawable.ic_wifi_adb_notification, getString(R.string.wifiAdbEnterCode), replyIntent
                ).addRemoteInput(input).setAllowGeneratedReplies(false).build())
            }
            if (pairEndpoint == null && !busy && !paired) {
                val options = PendingIntent.getActivity(
                    this, 4, Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                manager.addAction(0, getString(R.string.wifiAdbOpenSettings), options)
            }
            val cancel = PendingIntent.getService(
                this, 3, Intent(this, WirelessAdbService::class.java).setAction(ACTION_CANCEL),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            manager.addAction(0, getString(R.string.wifiAdbCancel), cancel)
        }
        return manager.build()
    }

    private fun finish(message: Int?) {
        if (!active) return
        active = false
        discovery?.stop()
        discovery = null
        scope.cancel()
        stopForeground(true)
        if (message != null) {
            // The result is not owned by the foreground-service notification.
            NotificationManagerCompat.from(this).notify(
                RESULT_NOTIFICATION_ID, notification(message, done = true, alert = true)
            )
        }
        stopSelf()
    }

    override fun onDestroy() {
        if (active) {
            active = false
            discovery?.stop()
            stopForeground(true)
        }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "regions_wifi_adb"
        private const val NOTIFICATION_ID = 8041
        private const val RESULT_NOTIFICATION_ID = 8042
        private const val ACTION_BEGIN = "io.github.bexonpak.regions.wifi.BEGIN"
        private const val ACTION_PAIR = "io.github.bexonpak.regions.wifi.PAIR"
        private const val ACTION_CANCEL = "io.github.bexonpak.regions.wifi.CANCEL"
        private const val EXTRA_NONCE = "nonce"
        private const val REMOTE_CODE = "pairing_code"
        private const val SESSION_TIMEOUT = 300_000L

        fun begin(activity: Activity) {
            val notifications = activity.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notifications.createNotificationChannel(NotificationChannel(
                CHANNEL_ID, activity.getString(R.string.wifiAdbChannel), NotificationManager.IMPORTANCE_HIGH
            ).apply { lockscreenVisibility = Notification.VISIBILITY_SECRET })
            if (!NotificationManagerCompat.from(activity).areNotificationsEnabled() ||
                notifications.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE) {
                Toast.makeText(activity, R.string.wifiAdbNotificationsDisabled, Toast.LENGTH_LONG).show()
                runCatching {
                    activity.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName))
                }
                return
            }
            if (WirelessAdbTransport.hasPermission(activity)) {
                Toast.makeText(activity, R.string.wifiAdbSuccess, Toast.LENGTH_LONG).show()
                return
            }
            try {
                ContextCompat.startForegroundService(activity,
                    Intent(activity, WirelessAdbService::class.java).setAction(ACTION_BEGIN))
            } catch (e: Exception) {
                Log.w("RegionsWiFiAdb", "Unable to start authorization service", e)
                Toast.makeText(activity, R.string.wifiAdbFailure, Toast.LENGTH_LONG).show()
                return
            }
            // Use the public developer-options action. OEM-specific wireless debugging
            // activities may return immediately without displaying Settings.
            try {
                activity.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
            } catch (e: Exception) {
                Log.w("RegionsWiFiAdb", "Unable to open Developer options", e)
                Toast.makeText(activity, R.string.wifiAdbSettingsUnavailable, Toast.LENGTH_LONG).show()
            }
        }
    }
}

