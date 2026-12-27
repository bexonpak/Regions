package io.github.bexonpak.regions.shizuku

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class ConfigurationPermissionGrantTest {
    private class Backend(
        var hasPermission: Boolean = false,
        var available: Boolean = true,
        var authorized: Boolean = true,
        var grantSucceeds: Boolean = true,
        var permissionAfterGrant: Boolean = true
    ) : ConfigurationPermissionBackend {
        var authorizationCalls = 0
        var grantCalls = 0
        var error: Exception? = null
        override fun hasConfigurationPermission() = hasPermission
        override fun isAvailable() = available
        override suspend fun authorize(): Boolean {
            authorizationCalls++
            error?.let { throw it }
            return authorized
        }
        override suspend fun grantConfigurationPermission(): Boolean {
            grantCalls++
            hasPermission = permissionAfterGrant && grantSucceeds
            return grantSucceeds
        }
    }

    @Test
    fun alreadyGrantedSkipsShizuku() = runBlocking {
        val backend = Backend(hasPermission = true, available = false)
        assertEquals(GrantResult.GRANTED, grantConfigurationPermission(backend))
        assertEquals(0, backend.authorizationCalls)
        assertEquals(0, backend.grantCalls)
    }

    @Test
    fun unavailableShizukuDoesNotRequestPermission() = runBlocking {
        val backend = Backend(available = false)
        assertEquals(GrantResult.UNAVAILABLE, grantConfigurationPermission(backend))
        assertEquals(0, backend.authorizationCalls)
        assertEquals(0, backend.grantCalls)
    }

    @Test
    fun deniedAuthorizationNeverRunsPrivilegedOperation() = runBlocking {
        val backend = Backend(authorized = false)
        assertEquals(GrantResult.DENIED, grantConfigurationPermission(backend))
        assertEquals(1, backend.authorizationCalls)
        assertEquals(0, backend.grantCalls)
    }

    @Test
    fun approvedAuthorizationGrantsAndVerifiesConfigurationPermission() = runBlocking {
        val backend = Backend()
        assertEquals(GrantResult.GRANTED, grantConfigurationPermission(backend))
        assertEquals(1, backend.authorizationCalls)
        assertEquals(1, backend.grantCalls)
        assertEquals(true, backend.hasPermission)
    }

    @Test
    fun failedCommandIsNotReportedAsGranted() = runBlocking {
        val backend = Backend(grantSucceeds = false)
        assertEquals(GrantResult.FAILED, grantConfigurationPermission(backend))
        assertEquals(false, backend.hasPermission)
    }

    @Test
    fun successfulCommandWithoutActualPermissionIsNotReportedAsGranted() = runBlocking {
        val backend = Backend(permissionAfterGrant = false)
        assertEquals(GrantResult.FAILED, grantConfigurationPermission(backend))
    }

    @Test
    fun disconnectedServiceFallsBackToManualInstructions() = runBlocking {
        val backend = Backend()
        backend.error = IllegalStateException("Shizuku stopped")
        assertEquals(GrantResult.FAILED, grantConfigurationPermission(backend))
        assertEquals(0, backend.grantCalls)
    }

    @Test
    fun cancellationIsNotSwallowed() = runBlocking {
        val backend = Backend()
        backend.error = CancellationException("activity destroyed")
        try {
            grantConfigurationPermission(backend)
            fail("Cancellation should propagate")
        } catch (_: CancellationException) {
            assertEquals(0, backend.grantCalls)
        }
    }
}
