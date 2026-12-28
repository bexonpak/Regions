package io.github.bexonpak.regions.feature.regions

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.tabs.TabLayoutMediator
import io.github.bexonpak.regions.feature.license.LicenseActivity
import io.github.bexonpak.regions.feature.update.UpdateCheckState
import io.github.bexonpak.regions.feature.update.UpdateCheckViewModel
import io.github.bexonpak.regions.feature.update.UpdateResult
import io.github.bexonpak.regions.feature.update.UpdateResultDialog
import io.github.bexonpak.regions.R
import io.github.bexonpak.regions.customui.PermissionRequiredDialog
import io.github.bexonpak.regions.databinding.ActivityMainBinding
import io.github.bexonpak.regions.helper.collectOnLifecycle
import io.github.bexonpak.regions.lib.Regions
import io.github.bexonpak.regions.shizuku.GrantResult
import io.github.bexonpak.regions.shizuku.ShizukuGrantState
import io.github.bexonpak.regions.wirelessadb.WirelessAdbService
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val viewModel: RegionsViewModel by viewModels()
    private val updateViewModel: UpdateCheckViewModel by viewModels()
    private lateinit var binding: ActivityMainBinding
    private lateinit var searchView: SearchView
    private var updateMenuItem: MenuItem? = null
    private lateinit var regionsCollectionAdapter: RegionsCollectionAdapter
    private lateinit var viewPager: ViewPager2

    private val permissionDialogDelegate = lazy {
        PermissionRequiredDialog(this@MainActivity, ::grantWithShizuku, ::grantWithWifiAdb)
    }
    private val permissionRequiredDialog by permissionDialogDelegate

    private val onSearchQueryTextListener: SearchView.OnQueryTextListener by lazy {
        object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                query?.let {
                    Log.d(TAG, "onQueryTextSubmit: $it")
                }
                return true
            }

            override fun onQueryTextChange(newText: String?): Boolean {
                newText?.let {
                    Log.d(TAG, "onQueryTextChange: $it")
                    viewModel.getLocaleList(it, this@MainActivity)
                }
                return true
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        initSections()
        setupFlows()

        viewModel.refreshPermission(this)
        if (intent.action == Intent.ACTION_VIEW) {
            intent.data?.let {  uri ->
                val language = uri.getQueryParameter("language") ?: ""
                val country = uri.getQueryParameter("country") ?: ""
                val variant = uri.getQueryParameter("variant") ?: ""
                val local : Locale? = if (language != "" && country != "" && variant != "") {
                    Locale(language, country, variant)
                } else if (language != "" && country != "") {
                    Locale(language, country)
                } else if (language != ""){
                    Locale(language)
                } else {
                    null
                }
                local?.let {
                    if (viewModel.viewStateFlow.value.permissionGranted) {
                        Regions.setLocale(it)
                    } else {
                        viewModel.showPermissionRequiredDialog(true)
                    }
                }
            }
        }

        viewModel.getFavorites(this)
        if (intent.action != Intent.ACTION_VIEW) updateViewModel.check(manual = false)
    }

    override fun onResume() {
        super.onResume()
        viewModel.checkPermission(this)
    }

    override fun onDestroy() {
        if (permissionDialogDelegate.isInitialized()) {
            permissionRequiredDialog.dismiss()
        }
        super.onDestroy()
    }

    private fun grantWithWifiAdb() {
        if (Build.VERSION.SDK_INT >= 30) WirelessAdbService.begin(this)
    }

    private fun grantWithShizuku() {
        if (Build.VERSION.SDK_INT >= 24) {
            viewModel.grantWithShizuku(this)
        }
    }

    private fun renderShizukuGrantState(state: ShizukuGrantState) {
        when (state) {
            ShizukuGrantState.Idle -> {
                if (permissionDialogDelegate.isInitialized()) {
                    permissionRequiredDialog.setGrantInProgress(false)
                }
            }
            ShizukuGrantState.InProgress -> {
                permissionRequiredDialog.show()
                permissionRequiredDialog.setGrantInProgress(true)
            }
            is ShizukuGrantState.Completed -> {
                if (!viewModel.consumeShizukuGrantResult(state)) return
                viewModel.refreshPermission(this)
                val message = when (state.result) {
                    GrantResult.GRANTED -> R.string.shizukuGrantSuccess
                    GrantResult.UNAVAILABLE -> R.string.shizukuUnavailable
                    GrantResult.DENIED -> R.string.shizukuDenied
                    GrantResult.FAILED -> R.string.shizukuGrantFailed
                }
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                if (permissionDialogDelegate.isInitialized()) {
                    permissionRequiredDialog.setGrantInProgress(false)
                    if (state.result == GrantResult.GRANTED) permissionRequiredDialog.dismiss()
                }
            }
        }
    }

    private fun initSections() {
        initSupportActionBar()
        initViewPage()
        initStateSectionPermissionBarView()
    }

    private fun initViewPage() {
        regionsCollectionAdapter = RegionsCollectionAdapter(supportFragmentManager, lifecycle)
        viewPager = binding.pager
        viewPager.adapter = regionsCollectionAdapter
        TabLayoutMediator(binding.tabs, viewPager) { tab, position ->
            tab.text = when(position) {
                0 -> getString(R.string.all)
                1 -> getString(R.string.favorite)
                else -> ""
            }
        }.attach()
    }

    private fun initSearchView() {
        searchView.queryHint = getString(R.string.search_hint)
        searchView.setOnQueryTextListener(onSearchQueryTextListener)
    }

    private fun initSupportActionBar() {
        setSupportActionBar(binding.toolbar)
    }

    private fun initStateSectionPermissionBarView() {
        binding.tips.setOnClickListener {
            viewModel.showPermissionRequiredDialog(true)
        }
    }

    private fun setupFlows() {
        collectOnLifecycle(viewModel.viewStateFlow) { renderState(it) }
        collectOnLifecycle(viewModel.viewEventFlow) { onEvent(it) }
        collectOnLifecycle(viewModel.shizukuGrantState) { renderShizukuGrantState(it) }
        collectOnLifecycle(updateViewModel.state, Lifecycle.State.RESUMED) { renderUpdateCheckState(it) }
    }

    private fun renderUpdateCheckState(state: UpdateCheckState) {
        updateMenuItem?.isEnabled = (state as? UpdateCheckState.Checking)?.manual != true
        if (state is UpdateCheckState.Completed) {
            if (state.manual || state.result is UpdateResult.Available) {
                if (supportFragmentManager.isStateSaved) return
                if (supportFragmentManager.findFragmentByTag(UpdateResultDialog.TAG) == null) {
                    UpdateResultDialog.create(state.result).show(supportFragmentManager, UpdateResultDialog.TAG)
                }
            }
            updateViewModel.consume(state)
        }
    }

    private fun onEvent(event: RegionsViewEvent) {
        when(event) {
            is RegionsViewEvent.ShowPermissionRequiredDialog -> {
                if (event.show) {
                    permissionRequiredDialog.show()
                    permissionRequiredDialog.setGrantInProgress(viewModel.shizukuGrantState.value == ShizukuGrantState.InProgress)
                } else {
                    permissionRequiredDialog.dismiss()
                }
            }
        }
    }

    private fun renderState(state: RegionsViewState) {
        Log.d(TAG, "render state")
        updateStateSectionPermissionBarView(state.permissionGranted)
    }

    private fun updateStateSectionPermissionBarView(permissionGranted: Boolean) {
        binding.permissionBarView.isVisible = !permissionGranted
        if (permissionGranted && permissionDialogDelegate.isInitialized()) {
            permissionRequiredDialog.dismiss()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menu?.let {
            menuInflater.inflate(R.menu.options_menu, it)
            searchView = it.findItem(R.id.search).actionView as SearchView
            initSearchView()
            updateMenuItem = it.findItem(R.id.check_for_updates)
            updateMenuItem?.isEnabled = (updateViewModel.state.value as? UpdateCheckState.Checking)?.manual != true
        }
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.how_to_do -> {
                viewModel.showPermissionRequiredDialog(true)
                true
            }
            R.id.check_for_updates -> {
                Toast.makeText(this, R.string.checkingForUpdates, Toast.LENGTH_SHORT).show()
                updateViewModel.check(manual = true)
                true
            }
            R.id.license -> {
                startActivity(Intent(this, LicenseActivity::class.java))
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    companion object {
        private const val TAG = "MainActivity"
    }
}