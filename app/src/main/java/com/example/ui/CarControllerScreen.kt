package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.example.R
import com.example.model.ControllerUiState
import com.example.ui.components.AuxiliaryActionButton
import com.example.ui.components.BluetoothDevicePickerDialog
import com.example.ui.components.BluetoothNotEnabledDialog
import com.example.ui.components.BluetoothPermissionDialog
import com.example.ui.components.FunctionKeyDock
import com.example.ui.components.MomentaryHornButton
import com.example.ui.components.SettingsDrawerOverlay
import com.example.ui.components.SpeedControllerPanel
import com.example.ui.components.SteeringGlowPad
import com.example.ui.components.TerminalAndCommandsDialog
import com.example.ui.components.ThrottleGlowPad
import com.example.ui.components.TopLeftControlCluster
import com.example.ui.components.TopRightControlCluster

/**
 * Full edge-to-edge responsive landscape RC Car Controller HUD.
 */
@Composable
fun CarControllerScreen(
    state: ControllerUiState,
    viewModel: ControllerViewModel,
    onRequestBluetoothPermissions: () -> Unit,
    onRequestEnableBluetooth: () -> Unit,
    onScanWithPermissions: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val strings = remember(state.language) { localizedStrings(state.language) }
    val view = LocalView.current

    // Respect Keep Screen On preference while driving
    DisposableEffect(state.keepScreenOn, view) {
        view.keepScreenOn = state.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            // Dynamically compute large thumb pad diameter for phones, foldables, and tablets
            val padSize = min(maxHeight * 0.62f, maxWidth * 0.255f).coerceIn(136.dp, 236.dp)

            // 1. TOP-LEFT: Rear beam, Headlights, P, Hazard, and ⇄ S badge
            TopLeftControlCluster(
                rearLightOn = state.rearLightOn,
                headlightsOn = state.headlightsOn,
                parkingBrakeOn = state.parkingBrakeOn,
                hazardOn = state.hazardOn,
                hazardBlinkVisible = state.hazardBlinkVisible,
                activeCommand = state.activeCommand,
                lastSentToken = state.lastSentToken,
                hapticsEnabled = state.hapticsEnabled,
                onRearLightClick = viewModel::toggleRearLight,
                onHeadlightsClick = viewModel::toggleHeadlights,
                onParkClick = viewModel::toggleParkingBrake,
                onHazardClick = viewModel::toggleHazard,
                onCommandBadgeClick = { viewModel.setTerminalDialogVisible(true) },
                modifier = Modifier.align(Alignment.TopStart),
            )

            // 2. TOP-CENTER: Transient feedback toast only (keeps header clean like reference)
            AnimatedVisibility(
                visible = state.statusMessage != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.primaryContainer.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.5f)),
                ) {
                    Text(
                        text = state.statusMessage.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 3. TOP-RIGHT: BT Plug status, Menu hamburger, and </> Code Terminal
            TopRightControlCluster(
                connectionStatus = state.connectionStatus,
                hapticsEnabled = state.hapticsEnabled,
                onConnectionClick = viewModel::onConnectionIconTapped,
                onMenuClick = { viewModel.setDrawerOpen(true) },
                onTerminalClick = { viewModel.setTerminalDialogVisible(true) },
                modifier = Modifier.align(Alignment.TopEnd),
            )

            // 4. LEFT SIDE: Drift/Boost aux button + Throttle Glow Pad (Up / Down)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 6.dp, start = 4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Box(contentAlignment = Alignment.TopEnd) {
                    ThrottleGlowPad(
                        size = padSize,
                        forwardPressed = state.forwardPressed,
                        backwardPressed = state.backwardPressed,
                        hapticsEnabled = state.hapticsEnabled,
                        onForwardChanged = viewModel::setForwardPressed,
                        onBackwardChanged = viewModel::setBackwardPressed,
                        modifier = Modifier.padding(top = 26.dp, end = 24.dp),
                    )
                    AuxiliaryActionButton(
                        iconType = "drift",
                        active = state.driftBoostOn,
                        hapticsEnabled = state.hapticsEnabled,
                        contentDescription = stringResource(R.string.cd_drift_boost),
                        testTag = "drift_boost_button",
                        onClick = viewModel::toggleDriftBoost,
                        modifier = Modifier.align(Alignment.TopEnd),
                    )
                }
            }

            // 5. CENTER COCKPIT: Dual 0-255 PWM / 0-10 Scrollable Motor Speed Controller
            val centerMaxWidth = (maxWidth - (padSize * 2f) - 116.dp).coerceIn(180.dp, 316.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                SpeedControllerPanel(
                    strings = strings,
                    speedScaleMode = state.speedScaleMode,
                    speedPwm = state.speedPwm,
                    speedLevel10 = state.speedLevel10,
                    controllerMode = state.mode,
                    leftMotorPwm = state.leftMotorPwmPreview,
                    rightMotorPwm = state.rightMotorPwmPreview,
                    hapticsEnabled = state.hapticsEnabled,
                    driftBoostOn = state.driftBoostOn,
                    onScaleModeChanged = viewModel::setSpeedScaleMode,
                    onPwmChanged = viewModel::setSpeedPwm,
                    onLevel10Changed = viewModel::setSpeedLevel10,
                    onStepSpeed = viewModel::stepSpeed,
                    modifier = Modifier.width(centerMaxWidth),
                )
            }

            // 6. RIGHT SIDE: Horn + Gyro tilt aux buttons + Steering Glow Pad (Left / Right)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 6.dp, end = 4.dp),
            ) {
                SteeringGlowPad(
                    size = padSize,
                    leftPressed = state.effectiveLeftPressed,
                    rightPressed = state.effectiveRightPressed,
                    gyroEnabled = state.gyroEnabled,
                    tiltAngleDeg = state.tiltAngleDeg,
                    hapticsEnabled = state.hapticsEnabled,
                    onLeftChanged = viewModel::setLeftPressed,
                    onRightChanged = viewModel::setRightPressed,
                    modifier = Modifier.padding(top = 26.dp, start = 44.dp),
                )

                // Horn button tucked above-left of steering pad
                MomentaryHornButton(
                    pressed = state.hornPressed,
                    hapticsEnabled = state.hapticsEnabled,
                    onPressedChange = viewModel::setHornPressed,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 24.dp),
                )

                // Gyro 3D tilt button tucked left-center of steering pad
                AuxiliaryActionButton(
                    iconType = "gyro",
                    active = state.gyroEnabled,
                    hapticsEnabled = state.hapticsEnabled,
                    contentDescription = stringResource(R.string.cd_tilt_steering),
                    testTag = "gyro_steering_button",
                    onClick = viewModel::toggleGyroSteering,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(top = 8.dp),
                )
            }

            // 7. BOTTOM CENTER: Collapsible F1–F4 function dock
            FunctionKeyDock(
                expanded = state.isDockExpanded,
                f1On = state.f1On,
                f2On = state.f2On,
                f3On = state.f3On,
                f4On = state.f4On,
                hapticsEnabled = state.hapticsEnabled,
                onToggleExpand = viewModel::toggleDockExpanded,
                onFunctionToggle = viewModel::toggleFunctionKey,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        // Slide-in left Settings Drawer overlay (Screenshot 2)
        SettingsDrawerOverlay(
            visible = state.isDrawerOpen,
            state = state,
            strings = strings,
            onClose = { viewModel.setDrawerOpen(false) },
            onModeChange = viewModel::setMode,
            onVibrationChange = viewModel::setVibrationEnabled,
            onHapticsChange = viewModel::setHapticsEnabled,
            onDarkModeChange = viewModel::setDarkMode,
            onLanguageChange = viewModel::setLanguage,
            onToggleMoreSettings = viewModel::toggleMoreSettings,
            onSensitivityChange = viewModel::setSteerSensitivity,
            onAutoStopChange = viewModel::setAutoStopOnRelease,
            onKeepScreenOnChange = viewModel::setKeepScreenOn,
            onAutoReconnectChange = viewModel::setAutoReconnect,
            onSimulationModeChange = viewModel::setSimulationMode,
        )

        // Dialogs
        if (state.showBtPermissionDialog) {
            BluetoothPermissionDialog(
                strings = strings,
                permanentlyDenied = state.btPermissionPermanentlyDenied,
                onCancel = viewModel::dismissBtPermissionDialog,
                onAllowOrSettings = {
                    if (state.btPermissionPermanentlyDenied) {
                        onOpenAppSettings()
                    } else {
                        onRequestBluetoothPermissions()
                    }
                },
            )
        }

        if (state.showBtNotEnabledDialog) {
            BluetoothNotEnabledDialog(
                strings = strings,
                onCancel = viewModel::dismissBtNotEnabledDialog,
                onEnable = onRequestEnableBluetooth,
            )
        }

        if (state.showDevicePickerDialog) {
            BluetoothDevicePickerDialog(
                state = state,
                strings = strings,
                onDismiss = viewModel::dismissDevicePickerDialog,
                onScan = onScanWithPermissions,
                onOpenBtSettings = onOpenBluetoothSettings,
                onReconnectLast = viewModel::reconnectLastDevice,
                onSelectDevice = viewModel::connectToDevice,
                onDisconnect = viewModel::disconnectDevice,
            )
        }

        if (state.showTerminalDialog) {
            TerminalAndCommandsDialog(
                state = state,
                strings = strings,
                onDismiss = { viewModel.setTerminalDialogVisible(false) },
                onTabChange = viewModel::setTerminalTab,
                onSendManual = viewModel::sendManualCommand,
                onClearLogs = viewModel::clearLogs,
                onSaveConfig = viewModel::saveCommandConfig,
                onResetConfig = viewModel::resetCommandConfig,
            )
        }
    }
}
