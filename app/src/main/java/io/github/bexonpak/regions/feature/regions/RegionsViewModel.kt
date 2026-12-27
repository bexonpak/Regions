package io.github.bexonpak.regions.feature.regions

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.viewModelScope
import io.github.bexonpak.regions.feature.base.BaseViewModel
import io.github.bexonpak.regions.helper.SharedPreferenceHelpers
import io.github.bexonpak.regions.shizuku.ShizukuGrantRequest
import io.github.bexonpak.regions.shizuku.ShizukuGrantState
import io.github.bexonpak.regions.shizuku.ShizukuPermissionBackend
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class RegionsViewModel : BaseViewModel<RegionsViewState, RegionsViewEvent>(RegionsViewState()) {
    private var permissionJob: Job? = null
    private val shizukuGrantRequest = ShizukuGrantRequest(viewModelScope)
    internal val shizukuGrantState = shizukuGrantRequest.state

    @RequiresApi(24)
    internal fun grantWithShizuku(context: Context) {
        shizukuGrantRequest.start(ShizukuPermissionBackend(context.applicationContext))
    }

    internal fun consumeShizukuGrantResult(completion: ShizukuGrantState.Completed): Boolean =
        shizukuGrantRequest.consume(completion)

    fun refreshPermission(context: Context) {
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.CHANGE_CONFIGURATION
        ) == PackageManager.PERMISSION_GRANTED
        updateViewState { it.copy(permissionGranted = granted) }
    }

    fun checkPermission(context: Context) {
        val appContext = context.applicationContext
        refreshPermission(appContext)
        if (viewStateFlow.value.permissionGranted || permissionJob?.isActive == true) return
        permissionJob = viewModelScope.launch {
            while (isActive && !viewStateFlow.value.permissionGranted) {
                delay(DETECTING_PERMISSION_INTERVAL)
                refreshPermission(appContext)
            }
        }
    }

    fun getLocaleList(query: String, context: Context) {
        viewModelScope.launch {
            refreshLocaleLists(context, query)
        }
    }

    private fun refreshLocaleLists(context: Context, query: String? = null) {
        val locales = Locale.getAvailableLocales()
        val favorites = SharedPreferenceHelpers.getFavorites(context).toSet()
        updateViewState { state ->
            state.withLocaleLists(locales, favorites, query ?: state.searchText)
        }
    }

    fun showPermissionRequiredDialog(show: Boolean) {
        viewModelScope.launch {
            sendViewEvent(RegionsViewEvent.ShowPermissionRequiredDialog(show))
        }
    }

    fun getFavorites(context: Context) {
        viewModelScope.launch {
            refreshLocaleLists(context)
        }
    }

    fun removeFavorite(context: Context, locale: Locale) {
        viewModelScope.launch {
            SharedPreferenceHelpers.removeFavorite(context, locale)
            refreshLocaleLists(context)
            removeShortcuts(context, locale)
        }
    }

    fun addFavorite(context: Context, locale: Locale) {
        viewModelScope.launch {
            SharedPreferenceHelpers.addFavorite(context, locale)
            refreshLocaleLists(context)
            addShortcut(context, locale)
        }
    }

    private fun generatecolorBitmap(): Bitmap {
        val bitmap: Bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.save()
        val r = Random.nextInt(256)
        val g = Random.nextInt(256)
        val b = Random.nextInt(256)
        val color = Color.rgb(r,g,b)
        canvas.drawColor(color)
        canvas.restore()
        return bitmap
    }

    private fun addShortcut(context: Context, locale: Locale) {
        viewModelScope.launch {
            val paint = Paint()
            paint.color = Color.WHITE
            paint.isAntiAlias = true
            val bitmap = generatecolorBitmap()
            val language: String = locale.language ?: ""
            val country: String = locale.country ?: ""
            val variant: String = locale.variant ?: ""
            val shortcut = ShortcutInfoCompat.Builder(context, locale.toString())
                .setShortLabel(locale.toString())
                .setLongLabel(locale.displayName)
                .setIcon(IconCompat.createWithBitmap(bitmap))
                .setActivity(ComponentName(context, MainActivity::class.java))
                .setIntent(
                    Intent(Intent.ACTION_VIEW,

                        Uri.parse("bxn://io.github.bexonpak.regions?language=$language&country=$country&variant=$variant"))
                )
                .build()
            ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
        }
    }

    private fun removeShortcuts(context: Context, locale: Locale) {
        viewModelScope.launch {
            ShortcutManagerCompat.removeDynamicShortcuts(context, listOf(locale.toString()))
        }
    }

    companion object {
        private const val TAG = "RegionsViewModel"
        private const val DETECTING_PERMISSION_INTERVAL = 1000L
    }
}