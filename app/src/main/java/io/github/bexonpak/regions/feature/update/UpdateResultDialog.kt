package io.github.bexonpak.regions.feature.update

import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.bexonpak.regions.BuildConfig
import io.github.bexonpak.regions.R

class UpdateResultDialog : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val args = requireArguments()
        val builder = MaterialAlertDialogBuilder(requireContext())
        when (args.getString(RESULT_KEY)) {
            AVAILABLE -> builder
                .setTitle(R.string.updateAvailable)
                .setMessage(getString(R.string.updateVersions, BuildConfig.VERSION_NAME, args.getString(VERSION_KEY)))
                .setPositiveButton(R.string.viewRelease) { _, _ -> openRelease(args.getString(URL_KEY).orEmpty()) }
                .setNegativeButton(R.string.later, null)
            UP_TO_DATE -> builder
                .setTitle(R.string.upToDate)
                .setMessage(getString(R.string.updateVersions, BuildConfig.VERSION_NAME, args.getString(VERSION_KEY)))
                .setPositiveButton(android.R.string.ok, null)
            NO_RELEASE -> builder
                .setTitle(R.string.updateCheckNoRelease)
                .setMessage(R.string.updateCheckNoReleaseDescription)
                .setPositiveButton(android.R.string.ok, null)
            else -> builder
                .setTitle(R.string.updateCheckFailed)
                .setMessage(R.string.updateCheckFailedDescription)
                .setPositiveButton(android.R.string.ok, null)
        }
        return builder.create()
    }

    private fun openRelease(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), R.string.updateNoBrowser, Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        internal const val TAG = "UpdateResultDialog"
        private const val RESULT_KEY = "result"
        private const val VERSION_KEY = "version"
        private const val URL_KEY = "url"
        private const val AVAILABLE = "available"
        private const val UP_TO_DATE = "up_to_date"
        private const val NO_RELEASE = "no_release"

        internal fun create(result: UpdateResult) = UpdateResultDialog().apply {
            arguments = Bundle().apply {
                when (result) {
                    is UpdateResult.Available -> {
                        putString(RESULT_KEY, AVAILABLE)
                        putString(VERSION_KEY, result.release.versionName)
                        putString(URL_KEY, result.release.releaseUrl)
                    }
                    is UpdateResult.UpToDate -> {
                        putString(RESULT_KEY, UP_TO_DATE)
                        putString(VERSION_KEY, result.release.versionName)
                    }
                    UpdateResult.NoRelease -> putString(RESULT_KEY, NO_RELEASE)
                    UpdateResult.Failed -> putString(RESULT_KEY, "failed")
                }
            }
        }
    }
}
