package io.github.bexonpak.regions.shizuku

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import rikka.shizuku.Shizuku

@RequiresApi(24)
internal class ShizukuPermissionBackend(context: Context) : ConfigurationPermissionBackend {
    private val context = context.applicationContext

    override fun hasConfigurationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CHANGE_CONFIGURATION) ==
            PackageManager.PERMISSION_GRANTED

    override fun isAvailable(): Boolean = Shizuku.pingBinder() && Shizuku.getVersion() >= 12

    override suspend fun authorize(): Boolean {
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return true
        if (Shizuku.shouldShowRequestPermissionRationale()) return false

        val result = CompletableDeferred<Boolean>()
        val permissionListener = Shizuku.OnRequestPermissionResultListener { code, grantResult ->
            if (code == REQUEST_PERMISSION) {
                result.complete(grantResult == PackageManager.PERMISSION_GRANTED)
            }
        }
        val deadListener = Shizuku.OnBinderDeadListener {
            result.completeExceptionally(IllegalStateException("Shizuku stopped"))
        }
        Shizuku.addRequestPermissionResultListener(permissionListener)
        Shizuku.addBinderDeadListener(deadListener)
        try {
            Shizuku.requestPermission(REQUEST_PERMISSION)
            return withTimeout(PERMISSION_TIMEOUT_MS) { result.await() }
        } finally {
            Shizuku.removeRequestPermissionResultListener(permissionListener)
            Shizuku.removeBinderDeadListener(deadListener)
        }
    }

    override suspend fun grantConfigurationPermission(): Boolean {
        val connected = CompletableDeferred<IConfigurationPermissionService>()
        val args = Shizuku.UserServiceArgs(
            ComponentName(context, ConfigurationPermissionService::class.java)
        ).daemon(false).processNameSuffix("configuration_permission").version(1)
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                connected.complete(IConfigurationPermissionService.Stub.asInterface(service))
            }

            override fun onServiceDisconnected(name: ComponentName) {
                connected.completeExceptionally(IllegalStateException("Shizuku service disconnected"))
            }
        }
        val deadListener = Shizuku.OnBinderDeadListener {
            connected.completeExceptionally(IllegalStateException("Shizuku stopped"))
        }
        Shizuku.addBinderDeadListener(deadListener)
        try {
            Shizuku.bindUserService(args, connection)
            val service = withTimeout(CONNECTION_TIMEOUT_MS) { connected.await() }
            return withContext(Dispatchers.IO) {
                service.grantConfigurationPermission()
            }
        } finally {
            Shizuku.removeBinderDeadListener(deadListener)
            // Remove the non-daemon service even on cancellation, failure or timeout.
            runCatching { Shizuku.unbindUserService(args, connection, true) }
        }
    }

    private companion object {
        const val REQUEST_PERMISSION = 1741
        const val PERMISSION_TIMEOUT_MS = 120_000L
        const val CONNECTION_TIMEOUT_MS = 15_000L
    }
}
