package io.github.bexonpak.regions.customui

import android.content.Context
import android.content.DialogInterface
import android.os.Build
import android.text.method.LinkMovementMethod
import android.view.LayoutInflater
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.bexonpak.regions.R
import io.github.bexonpak.regions.databinding.DialogPermissionRequiredBinding

class PermissionRequiredDialog(
    context: Context,
    onGrantWithShizuku: () -> Unit,
    onGrantWithWifiAdb: () -> Unit
) {

    private val dialog: AlertDialog

    private val binding: DialogPermissionRequiredBinding by lazy {
        DialogPermissionRequiredBinding.inflate(
            LayoutInflater.from(context)
        )
    }

    init {
        if (Build.VERSION.SDK_INT >= 24) {
            binding.permissionRequiredDescription.append("\n\n" + context.getString(R.string.shizukuInstructions))
        }
        if (Build.VERSION.SDK_INT >= 30) {
            binding.permissionRequiredDescription.append("\n\n" + context.getString(R.string.wifiAdbInstructions))
        }
        binding.permissionRequiredDescription.setTextIsSelectable(true)
        binding.permissionRequiredDescription.movementMethod = LinkMovementMethod.getInstance()
        val builder = MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_MaterialComponents_Dialog_Alert)
            .setView(binding.root)
        val useCustomActions = Build.VERSION.SDK_INT >= 30
        binding.permissionActions.isVisible = useCustomActions
        if (!useCustomActions) {
            builder.setNegativeButton(R.string.dismiss, null)
            if (Build.VERSION.SDK_INT >= 24) {
                builder.setPositiveButton(R.string.grantWithShizuku, null)
            }
        }
        dialog = builder.create()
        binding.shizukuButton.setOnClickListener { onGrantWithShizuku() }
        binding.dismissButton.setOnClickListener { dialog.dismiss() }
        binding.wifiAdbButton.setOnClickListener {
            dialog.dismiss()
            onGrantWithWifiAdb()
        }
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.setOnClickListener {
                onGrantWithShizuku()
            }
        }
        dialog.setTitle(R.string.permissionRequired)

    }

    fun show() {
        dialog.show()
    }

    fun setGrantInProgress(inProgress: Boolean) {
        dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.isEnabled = !inProgress
        binding.wifiAdbButton.isEnabled = !inProgress
        binding.shizukuButton.isEnabled = !inProgress
    }

    fun dismiss() {
        if (dialog.isShowing) {
            dialog.dismiss()
        }
    }
}
