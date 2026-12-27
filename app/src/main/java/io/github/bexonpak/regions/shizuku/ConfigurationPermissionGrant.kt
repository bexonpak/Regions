package io.github.bexonpak.regions.shizuku

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException

internal enum class GrantResult {
    GRANTED, UNAVAILABLE, DENIED, FAILED
}

internal interface ConfigurationPermissionBackend {
    fun hasConfigurationPermission(): Boolean
    fun isAvailable(): Boolean
    suspend fun authorize(): Boolean
    suspend fun grantConfigurationPermission(): Boolean
}

/** Keep the permission request separate from the privileged grant and verify the actual app permission. */
internal suspend fun grantConfigurationPermission(backend: ConfigurationPermissionBackend): GrantResult {
    return try {
        when {
            backend.hasConfigurationPermission() -> GrantResult.GRANTED
            !backend.isAvailable() -> GrantResult.UNAVAILABLE
            !backend.authorize() -> GrantResult.DENIED
            !backend.grantConfigurationPermission() -> GrantResult.FAILED
            backend.hasConfigurationPermission() -> GrantResult.GRANTED
            else -> GrantResult.FAILED
        }
    } catch (_: TimeoutCancellationException) {
        GrantResult.FAILED
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        GrantResult.FAILED
    }
}
