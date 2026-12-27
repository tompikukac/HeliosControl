package com.tompi.helioscontrol

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.tompi.helioscontrol.ui.HeliosScreen
import com.tompi.helioscontrol.ui.theme.HeliosControlTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: HeliosViewModel by viewModels()

    // Az engedélykérő ablak bezárása után az onResume frissít.
    private val localNetworkPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A piros fejlécen világos és sötét módban is fehér állapotsor-ikonok kellenek.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        // Android 17-től a helyi hálózat eléréséhez is a felhasználó engedélye kell.
        if (savedInstanceState == null && Build.VERSION.SDK_INT >= 37 &&
            checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED
        ) {
            localNetworkPermission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                snapshotFlow { viewModel.ui.booster.value?.running == true }.collectLatest { running ->
                    while (running) {
                        delay(BOOSTER_POLL_MS)
                        viewModel.pollBooster()
                    }
                }
            }
        }
        setContent {
            HeliosControlTheme {
                HeliosScreen(
                    ui = viewModel.ui,
                    onRefresh = viewModel::refresh,
                    onRefreshLevel = viewModel::refreshLevel,
                    onRefreshBooster = viewModel::refreshBooster,
                    onRefreshTemperatures = viewModel::refreshTemperatures,
                    onRefreshFilter = viewModel::refreshFilter,
                    onRefreshBypass = viewModel::refreshBypass,
                    onHideSdCardWarning = viewModel::hideSdCardWarning,
                    onRestartFilterTimer = viewModel::restartFilterTimer,
                    onRefreshErrors = viewModel::refreshErrors,
                    onClearErrors = viewModel::clearErrors,
                    onRefreshStatus = viewModel::refreshStatus,
                    onLevel = viewModel::setLevel,
                    onStartBooster = viewModel::startBooster,
                    onStopBooster = viewModel::stopBooster,
                    onAddress = viewModel::saveAddress,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }

    private companion object {
        const val BOOSTER_POLL_MS = 60_000L
    }
}
