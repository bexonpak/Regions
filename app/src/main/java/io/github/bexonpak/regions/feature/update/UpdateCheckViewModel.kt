package io.github.bexonpak.regions.feature.update

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.preference.PreferenceManager
import io.github.bexonpak.regions.BuildConfig

class UpdateCheckViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = PreferenceManager.getDefaultSharedPreferences(application)
    private val client = GitHubReleaseClient()
    private val request = UpdateCheckRequest(
        scope = viewModelScope,
        checkRelease = { client.check(BuildConfig.VERSION_CODE) },
        lastAttempt = { preferences.getLong(LAST_CHECK_KEY, 0L) },
        recordAttempt = { preferences.edit().putLong(LAST_CHECK_KEY, it).apply() },
        now = System::currentTimeMillis
    )

    internal val state = request.state

    internal fun check(manual: Boolean) = request.start(manual)
    internal fun consume(completed: UpdateCheckState.Completed) = request.consume(completed)

    companion object {
        private const val LAST_CHECK_KEY = "last_update_check_attempt"
    }
}
