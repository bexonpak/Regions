package io.github.bexonpak.regions.feature.update

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed class UpdateCheckState {
    object Idle : UpdateCheckState()
    data class Checking(val manual: Boolean) : UpdateCheckState()
    data class Completed(val result: UpdateResult, val manual: Boolean) : UpdateCheckState()
}

/** Owned by a ViewModel so a configuration change does not cancel or duplicate a check. */
internal class UpdateCheckRequest(
    private val scope: CoroutineScope,
    private val checkRelease: suspend () -> UpdateResult,
    private val lastAttempt: () -> Long,
    private val recordAttempt: (Long) -> Unit,
    private val now: () -> Long
) {
    private val mutableState = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val state = mutableState.asStateFlow()

    fun start(manual: Boolean) {
        val current = mutableState.value
        if (current is UpdateCheckState.Checking) {
            // A manual request during a silent check shares the same network request.
            if (manual && !current.manual) mutableState.value = current.copy(manual = true)
            return
        }
        if (current is UpdateCheckState.Completed) return
        val time = now()
        if (!manual && !automaticCheckDue(lastAttempt(), time)) return
        recordAttempt(time)
        mutableState.value = UpdateCheckState.Checking(manual)
        scope.launch {
            val result = checkRelease()
            val checking = mutableState.value as? UpdateCheckState.Checking ?: return@launch
            mutableState.value = UpdateCheckState.Completed(result, checking.manual)
        }
    }

    fun consume(completed: UpdateCheckState.Completed) {
        if (mutableState.value == completed) mutableState.value = UpdateCheckState.Idle
    }

    companion object {
        private const val DAY_MS = 24 * 60 * 60 * 1000L

        internal fun automaticCheckDue(last: Long, now: Long): Boolean =
            last <= 0 || now < last || now - last >= DAY_MS
    }
}
