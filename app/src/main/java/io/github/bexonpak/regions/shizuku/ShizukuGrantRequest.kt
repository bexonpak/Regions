package io.github.bexonpak.regions.shizuku

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed class ShizukuGrantState {
    object Idle : ShizukuGrantState()
    object InProgress : ShizukuGrantState()
    class Completed(val result: GrantResult) : ShizukuGrantState()
}

/**
 * Own the grant independently of UI collectors. Its owner is the retained
 * ViewModel, so Activity recreation does not cancel an outstanding authorization.
 */
internal class ShizukuGrantRequest(private val scope: CoroutineScope) {
    private val mutableState = MutableStateFlow<ShizukuGrantState>(ShizukuGrantState.Idle)
    val state = mutableState.asStateFlow()

    fun start(backend: ConfigurationPermissionBackend): Boolean {
        if (!mutableState.compareAndSet(ShizukuGrantState.Idle, ShizukuGrantState.InProgress)) {
            return false
        }

        scope.launch {
            try {
                mutableState.value = ShizukuGrantState.Completed(grantConfigurationPermission(backend))
            } catch (e: CancellationException) {
                mutableState.compareAndSet(ShizukuGrantState.InProgress, ShizukuGrantState.Idle)
                throw e
            }
        }
        return true
    }

    /** Report each completion once, even when the Activity is recreated. */
    fun consume(completion: ShizukuGrantState.Completed): Boolean =
        mutableState.compareAndSet(completion, ShizukuGrantState.Idle)
}
