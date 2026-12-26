package com.tompi.helioscontrol

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.tompi.helioscontrol.ui.HeliosScreen
import com.tompi.helioscontrol.ui.theme.HeliosControlTheme

class MainActivity : ComponentActivity() {
    private val viewModel: HeliosViewModel by viewModels()

    // Az engedélykérő ablak bezárása után az onResume frissít.
    private val localNetworkPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Android 17-től a helyi hálózat eléréséhez is a felhasználó engedélye kell.
        if (savedInstanceState == null && Build.VERSION.SDK_INT >= 37 &&
            checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED
        ) {
            localNetworkPermission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
        setContent {
            HeliosControlTheme {
                HeliosScreen(
                    ui = viewModel.ui,
                    onRefresh = viewModel::refresh,
                    onRefreshTemperatures = viewModel::refreshTemperatures,
                    onLevel = viewModel::setLevel,
                    onManual = viewModel::setManual,
                    onParty = viewModel::setParty,
                    onAddress = viewModel::saveAddress,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }
}
