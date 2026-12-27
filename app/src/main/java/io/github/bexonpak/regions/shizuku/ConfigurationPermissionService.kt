package io.github.bexonpak.regions.shizuku

import android.os.Binder
import java.io.IOException

/**
 * Runs in the explicitly authorized Shizuku UserService process. Exposes only the
 * fixed operation needed by Regions, not a general-purpose privileged shell.
 */
class ConfigurationPermissionService : IConfigurationPermissionService.Stub() {
    override fun grantConfigurationPermission(): Boolean {
        // Android allocates 100,000 UIDs per user/profile. Use the Binder
        // caller's own profile instead of granting to an arbitrary user ID.
        val userId = Binder.getCallingUid() / 100_000
        return try {
            val process = ProcessBuilder(
                "/system/bin/pm", "grant", "--user", userId.toString(),
                "io.github.bexonpak.regions", "android.permission.CHANGE_CONFIGURATION"
            ).redirectErrorStream(true).start()
            process.inputStream.bufferedReader().use { it.readText() }
            process.waitFor() == 0
        } catch (_: IOException) {
            false
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }

    override fun destroy() {
        // Shizuku's documented destroy transaction terminates this non-daemon process.
        System.exit(0)
    }
}
