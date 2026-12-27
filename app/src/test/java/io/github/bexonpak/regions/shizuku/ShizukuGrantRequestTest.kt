package io.github.bexonpak.regions.shizuku

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuGrantRequestTest {
    private class GatedBackend : ConfigurationPermissionBackend {
        val authorizationStarted = CompletableDeferred<Unit>()
        val authorization = CompletableDeferred<Boolean>()
        var authorizationCalls = 0
        var grantCalls = 0
        private var granted = false

        override fun hasConfigurationPermission() = granted
        override fun isAvailable() = true
        override suspend fun authorize(): Boolean {
            authorizationCalls++
            authorizationStarted.complete(Unit)
            return authorization.await()
        }

        override suspend fun grantConfigurationPermission(): Boolean {
            grantCalls++
            granted = true
            return true
        }
    }

    @Test
    fun grantSurvivesOriginalUiCollectorCancellation() = runBlocking {
        val backend = GatedBackend()
        val request = ShizukuGrantRequest(this)
        val originalUi = launch { request.state.collect {} }

        assertTrue(request.start(backend))
        withTimeout(1_000) { backend.authorizationStarted.await() }
        originalUi.cancelAndJoin()

        // A recreated UI subscribes to the same ViewModel-owned state.
        assertEquals(ShizukuGrantState.InProgress, request.state.value)
        val recreatedUi = async {
            request.state.filterIsInstance<ShizukuGrantState.Completed>().first()
        }
        backend.authorization.complete(true)
        val completion = withTimeout(1_000) { recreatedUi.await() }

        assertEquals(GrantResult.GRANTED, completion.result)
        assertTrue(backend.hasConfigurationPermission())
        assertEquals(1, backend.authorizationCalls)
        assertEquals(1, backend.grantCalls)
    }

    @Test
    fun duplicateRequestIsIgnoredWhileAuthorizationIsPending() = runBlocking {
        val backend = GatedBackend()
        val request = ShizukuGrantRequest(this)
        assertTrue(request.start(backend))
        withTimeout(1_000) { backend.authorizationStarted.await() }
        assertFalse(request.start(GatedBackend()))
        backend.authorization.complete(true)
        val completion = withTimeout(1_000) {
            request.state.filterIsInstance<ShizukuGrantState.Completed>().first()
        }
        assertEquals(GrantResult.GRANTED, completion.result)
        assertEquals(1, backend.authorizationCalls)
        assertEquals(1, backend.grantCalls)
    }

    @Test
    fun completedResultRemainsAvailableUntilConsumedExactlyOnce() = runBlocking {
        val backend = GatedBackend()
        val request = ShizukuGrantRequest(this)
        assertTrue(request.start(backend))
        withTimeout(1_000) { backend.authorizationStarted.await() }
        backend.authorization.complete(false)

        // No UI is listening while authorization completes. Yield to the
        // grant coroutine, then read the retained result as a new UI would.
        val completion = withTimeout(1_000) {
            while (request.state.value !is ShizukuGrantState.Completed) yield()
            request.state.value as ShizukuGrantState.Completed
        }
        assertEquals(GrantResult.DENIED, completion.result)
        assertEquals(completion, request.state.value)
        assertFalse(request.start(GatedBackend()))
        assertTrue(request.consume(completion))
        assertFalse(request.consume(completion))
        assertEquals(ShizukuGrantState.Idle, request.state.value)
        assertEquals(0, backend.grantCalls)
    }
}
