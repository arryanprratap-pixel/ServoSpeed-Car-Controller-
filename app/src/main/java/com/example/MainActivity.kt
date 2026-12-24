package com.example

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Bundle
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

            val enableBtLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult(),
            ) {
                viewModel.onBluetoothEnableResult(viewModel.bluetoothManager.isBluetoothEnabled())
            }

            val btPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions(),
            ) {
                viewModel.refreshBluetoothState()
                if (viewModel.bluetoothManager.hasRequiredPermissions()) {
                    if (!viewModel.bluetoothManager.isBluetoothEnabled()) {
                        runCatching {
                            enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                        }.onFailure {
                            viewModel.onBluetoothEnableResult(false)
                        }
                    } else {
                        viewModel.onBluetoothEnableResult(true)
                    }
                } else {
                    viewModel.onBluetoothEnableResult(false)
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

            // Close active drawer/dialog cleanly on system back gesture
            BackHandler(enabled = state.isDrawerOpen || state.showTerminalDialog || state.showDevicePickerDialog || state.showBtNotEnabledDialog) {
                when {
                    state.showTerminalDialog -> viewModel.setTerminalDialogVisible(false)
                    state.showDevicePickerDialog -> viewModel.dismissDevicePickerDialog()
                    state.showBtNotEnabledDialog -> viewModel.dismissBtNotEnabledDialog()
                    state.isDrawerOpen -> viewModel.setDrawerOpen(false)
                }
            }

            ApexRCTheme(darkTheme = state.darkMode) {
                CarControllerScreen(
                    state = state,
                    viewModel = viewModel,
                    onRequestEnableBluetooth = requestEnableBluetooth,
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
