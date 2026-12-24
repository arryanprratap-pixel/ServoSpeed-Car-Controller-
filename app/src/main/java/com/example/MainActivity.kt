package com.example

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.app.ActivityCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.CarControllerScreen
import com.example.ui.ControllerViewModel
import com.example.ui.theme.ApexRCTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ControllerViewModel by viewModels()

    @SuppressLint("MissingPermission")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // True fullscreen immersive cockpit (hide both status and navigation bars)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        applyImmersiveFullscreen()

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(state.darkMode) {
                enableEdgeToEdge(
                    statusBarStyle = if (state.darkMode) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (state.darkMode) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                )
                applyImmersiveFullscreen()
            }

            // Launcher to turn on Bluetooth adapter
            val enableBtLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult(),
            ) {
                viewModel.onBluetoothEnableResult(viewModel.bluetoothManager.isBluetoothEnabled())
            }

            // Launcher for first-launch Bluetooth runtime permissions (Android 12+ Nearby Devices)
            val btPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions(),
            ) { result ->
                val granted = viewModel.bluetoothManager.hasRequiredPermissions()
                val deniedPerms = result.filterValues { !it }.keys
                val permanentlyDenied = !granted && deniedPerms.any { perm ->
                    !ActivityCompat.shouldShowRequestPermissionRationale(this@MainActivity, perm)
                }
                viewModel.onPermissionsResult(
                    granted = granted,
                    permanentlyDenied = permanentlyDenied,
                )
            }

            // Launcher for device discovery scan permissions (includes API 24-30 legacy location)
            val scanPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions(),
            ) {
                viewModel.refreshBluetoothState()
                if (viewModel.bluetoothManager.hasScanPermissions()) {
                    viewModel.startDeviceScan()
                }
            }

            val requestBluetoothPermissions: () -> Unit = {
                val needed = viewModel.bluetoothManager.requiredRuntimePermissions()
                if (needed.isNotEmpty() && !viewModel.bluetoothManager.hasRequiredPermissions()) {
                    btPermissionLauncher.launch(needed)
                } else {
                    viewModel.onPermissionsResult(granted = true, permanentlyDenied = false)
                }
            }

            val requestEnableBluetooth: () -> Unit = {
                val needed = viewModel.bluetoothManager.requiredRuntimePermissions()
                if (needed.isNotEmpty() && !viewModel.bluetoothManager.hasRequiredPermissions()) {
                    btPermissionLauncher.launch(needed)
                } else if (!viewModel.bluetoothManager.isBluetoothEnabled()) {
                    runCatching {
                        enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                    }.onFailure {
                        viewModel.onBluetoothEnableResult(false)
                    }
                } else {
                    viewModel.onBluetoothEnableResult(true)
                }
            }

            val scanWithPermissions: () -> Unit = {
                val needed = viewModel.bluetoothManager.requiredScanPermissions()
                if (needed.isNotEmpty() && !viewModel.bluetoothManager.hasScanPermissions()) {
                    scanPermissionLauncher.launch(needed)
                } else {
                    viewModel.startDeviceScan()
                }
            }

            val openBluetoothSettings: () -> Unit = {
                runCatching {
                    startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                }
            }

            val openAppSettings: () -> Unit = {
                runCatching {
                    startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", packageName, null),
                        ),
                    )
                }
            }

            // Trigger real Bluetooth permission prompt FIRST on app startup
            LaunchedEffect(Unit) {
                viewModel.onFirstLaunchCheck(requestSystemPermissions = requestBluetoothPermissions)
            }

            // Close active drawer/dialog cleanly on system back gesture
            BackHandler(
                enabled = state.isDrawerOpen ||
                    state.showTerminalDialog ||
                    state.showDevicePickerDialog ||
                    state.showBtNotEnabledDialog ||
                    state.showBtPermissionDialog,
            ) {
                when {
                    state.showTerminalDialog -> viewModel.setTerminalDialogVisible(false)
                    state.showDevicePickerDialog -> viewModel.dismissDevicePickerDialog()
                    state.showBtNotEnabledDialog -> viewModel.dismissBtNotEnabledDialog()
                    state.showBtPermissionDialog -> viewModel.dismissBtPermissionDialog()
                    state.isDrawerOpen -> viewModel.setDrawerOpen(false)
                }
            }

            ApexRCTheme(darkTheme = state.darkMode) {
                CarControllerScreen(
                    state = state,
                    viewModel = viewModel,
                    onRequestBluetoothPermissions = requestBluetoothPermissions,
                    onRequestEnableBluetooth = requestEnableBluetooth,
                    onScanWithPermissions = scanWithPermissions,
                    onOpenBluetoothSettings = openBluetoothSettings,
                    onOpenAppSettings = openAppSettings,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshBluetoothState()
        applyImmersiveFullscreen()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveFullscreen()
        }
    }

    private fun applyImmersiveFullscreen() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
