package io.github.bexonpak.regions.feature.update

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckRequestTest {
    @Test fun dailyThrottleHandlesFirstRunAndClockChange() {
        val now = 1_000_000_000L
        assertTrue(UpdateCheckRequest.automaticCheckDue(0, now))
        assertFalse(UpdateCheckRequest.automaticCheckDue(now - 1000, now))
        assertTrue(UpdateCheckRequest.automaticCheckDue(now - 86_400_000, now))
        assertTrue(UpdateCheckRequest.automaticCheckDue(now + 1000, now))
    }

    @Test fun manualRequestJoinsAutomaticCheckAndReceivesResult() = runBlocking {
        var calls = 0
        var lastAttempt = 0L
        val time = 1_000_000_000L
        val response = CompletableDeferred<UpdateResult>()
        val request = UpdateCheckRequest(this, {
            calls++
            response.await()
        }, { lastAttempt }, { lastAttempt = it }, { time })
        request.start(manual = false)
        request.start(manual = false)
        request.start(manual = true)
        request.start(manual = true)
        yield()
        assertEquals(1, calls)
        assertEquals(time, lastAttempt)
        assertEquals(UpdateCheckState.Checking(true), request.state.value)
        response.complete(UpdateResult.Failed)
        yield()
        val completed = UpdateCheckState.Completed(UpdateResult.Failed, true)
        assertEquals(completed, request.state.value)
        request.consume(completed)
        assertEquals(UpdateCheckState.Idle, request.state.value)
        request.start(false)
        yield()
        assertEquals(1, calls)
    }

    @Test fun manualCheckIgnoresDailyThrottleAndAutomaticCompletionIsSilent() = runBlocking {
        var last = 1_000_000_000L
        var now = last + 1000
        var count = 0
        val request = UpdateCheckRequest(this, {
            count++
            UpdateResult.NoRelease
        }, { last }, { last = it }, { now })
        request.start(false)
        yield()
        assertEquals(0, count)
        request.start(true)
        yield()
        val manual = UpdateCheckState.Completed(UpdateResult.NoRelease, true)
        assertEquals(manual, request.state.value)
        request.consume(manual)
        now += 86_400_000L
        request.start(false)
        yield()
        assertEquals(UpdateCheckState.Completed(UpdateResult.NoRelease, false), request.state.value)
        assertEquals(2, count)
    }
}
