package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.BluetoothDeviceUi
import com.example.model.CommandConfig
import com.example.model.ConnectionStatus
import com.example.model.ControllerUiState
import com.example.ui.UiStrings
import com.example.ui.theme.LocalControllerColors

/**
 * Exact recreation of reference Screenshot 1: "Bluetooth Not Enabled!" modal dialog.
 */
@Composable
fun BluetoothNotEnabledDialog(
    strings: UiStrings,
    onCancel: () -> Unit,
    onEnable: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val accent = LocalControllerColors.current

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 520.dp)
                .fillMaxWidth(0.68f)
                .testTag("bt_not_enabled_dialog"),
            shape = RoundedCornerShape(10.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, accent.panelBorder),
            shadowElevation = 20.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bluetooth,
                        contentDescription = null,
                        tint = Color(0xFF061B18),
                        modifier = Modifier.size(30.dp),
                    )
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = strings.btNotEnabledTitle,
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 20.sp),
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(6.dp))

                Text(
                    text = strings.btNotEnabledBody,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(22.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("bt_dialog_cancel_button"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, accent.panelBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.primary),
                    ) {
                        Text(
                            text = strings.cancel,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }

                    Button(
                        onClick = onEnable,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("bt_dialog_enable_button"),
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text(
                            text = strings.enable,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Permission rationale / retry dialog styled to match Screenshot 1.
 */
@Composable
fun BluetoothPermissionDialog(
    strings: UiStrings,
    permanentlyDenied: Boolean,
    onCancel: () -> Unit,
    onAllowOrSettings: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val accent = LocalControllerColors.current

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 520.dp)
                .fillMaxWidth(0.68f)
                .testTag("bt_permission_dialog"),
            shape = RoundedCornerShape(10.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, accent.panelBorder),
            shadowElevation = 20.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BluetoothSearching,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(30.dp),
                    )
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = strings.btPermissionTitle,
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 20.sp),
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(6.dp))

                Text(
                    text = strings.btPermissionBody,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(22.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("bt_perm_cancel_button"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, accent.panelBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.primary),
                    ) {
                        Text(
                            text = strings.cancel,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }

                    Button(
                        onClick = onAllowOrSettings,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("bt_perm_allow_button"),
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text(
                            text = if (permanentlyDenied) strings.openSettings else strings.allow,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Bluetooth SPP Device Picker & Scanner (HC-05 / HC-06 / ESP32) with Reconnect & System BT Settings.
 */
@Composable
fun BluetoothDevicePickerDialog(
    state: ControllerUiState,
    strings: UiStrings,
    onDismiss: () -> Unit,
    onScan: () -> Unit,
    onOpenBtSettings: () -> Unit,
    onReconnectLast: () -> Unit,
    onSelectDevice: (BluetoothDeviceUi) -> Unit,
    onDisconnect: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val accent = LocalControllerColors.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 340.dp, max = 560.dp)
                .fillMaxWidth(0.76f)
                .heightIn(max = 360.dp)
                .testTag("bt_device_picker_dialog"),
            shape = RoundedCornerShape(16.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, accent.panelBorder),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.BluetoothSearching,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.selectDevice,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = strings.cancel,
                            tint = colors.onSurfaceVariant,
                        )
                    }
                }

                // Active link / connecting stage banner with live timer + TX/RX stats
                if (state.isConnectedOrSim || state.connectionStatus == ConnectionStatus.CONNECTING) {
                    val isLinking = state.connectionStatus == ConnectionStatus.CONNECTING
                    val mins = state.connectedDurationSec / 60
                    val secs = state.connectedDurationSec % 60
                    val timerStr = "%02d:%02d".format(mins, secs)

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isLinking) accent.warning.copy(alpha = 0.14f) else colors.primary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, if (isLinking) accent.warning.copy(alpha = 0.6f) else colors.primary.copy(alpha = 0.6f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (isLinking) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(12.dp),
                                            strokeWidth = 2.dp,
                                            color = accent.warning,
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(colors.primary),
                                        )
                                    }
                                    Text(
                                        text = state.connectedDeviceName ?: "Active",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (isLinking) accent.warning else colors.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = if (isLinking) {
                                        state.connectionStage ?: "Opening RFCOMM…"
                                    } else {
                                        "$timerStr  •  TX ${state.txPacketCount}  •  RX ${state.rxPacketCount}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = onDisconnect,
                                border = BorderStroke(1.dp, accent.danger),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = accent.danger),
                            ) {
                                Text(strings.disconnect, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                            }
                        }
                    }
                } else if (!state.lastDeviceAddress.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surfaceVariant,
                        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = state.lastDeviceName ?: "Last RC Car",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${state.lastDeviceAddress}  •  Last paired",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            Button(
                                onClick = onReconnectLast,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.primary,
                                    contentColor = Color.White,
                                ),
                            ) {
                                Text(
                                    text = strings.reconnectLast,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                )
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .heightIn(min = 90.dp, max = 185.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (state.pairedDevices.isEmpty() && state.discoveredDevices.isEmpty()) {
                        item {
                            Text(
                                text = if (state.isScanning) {
                                    "Searching nearby radio for HC-05 / HC-06 / ESP32 modules…"
                                } else {
                                    strings.noPairedDevices
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp),
                            )
                        }
                    } else {
                        if (state.pairedDevices.isNotEmpty()) {
                            item {
                                Text(
                                    text = strings.pairedDevices,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = colors.primary,
                                )
                            }
                            items(state.pairedDevices, key = { "p_${it.address}" }) { device ->
                                DeviceRowItem(
                                    device = device,
                                    isConnecting = state.connectingAddress == device.address,
                                    isConnected = state.connectedDeviceAddress == device.address && state.connectionStatus == ConnectionStatus.CONNECTED,
                                    onClick = { onSelectDevice(device) },
                                )
                            }
                        }
                        if (state.discoveredDevices.isNotEmpty()) {
                            item {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = strings.nearbyDevices,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = colors.primary,
                                )
                            }
                            items(state.discoveredDevices, key = { "d_${it.address}" }) { device ->
                                DeviceRowItem(
                                    device = device,
                                    isConnecting = state.connectingAddress == device.address,
                                    isConnected = state.connectedDeviceAddress == device.address && state.connectionStatus == ConnectionStatus.CONNECTED,
                                    onClick = { onSelectDevice(device) },
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onOpenBtSettings,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("bt_system_settings_button"),
                        border = BorderStroke(1.dp, accent.panelBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bluetooth,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = strings.btSettings,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                    }

                    Button(
                        onClick = onScan,
                        enabled = state.isBluetoothEnabled && !state.isScanning,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("bt_scan_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = Color.White,
                        ),
                    ) {
                        if (state.isScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(strings.scanning, style = MaterialTheme.typography.labelLarge)
                        } else {
                            Text(strings.scan, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceRowItem(
    device: BluetoothDeviceUi,
    isConnecting: Boolean,
    isConnected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val accent = LocalControllerColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isConnecting, onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (isConnected) colors.primary.copy(alpha = 0.14f) else colors.surfaceVariant,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isConnected -> colors.primary
                device.chipTag != null -> colors.primary.copy(alpha = 0.45f)
                else -> accent.panelBorder
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                if (isConnecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = colors.primary,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = device.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (device.chipTag != null) {
                        Text(
                            text = device.chipTag,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.sp),
                            color = colors.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(colors.primary.copy(alpha = 0.16f))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
                Text(
                    text = device.address,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }

            // Real RSSI signal bars (when discovered) + status label
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (device.rssi != null) {
                    RssiSignalBars(rssiDbm = device.rssi)
                    Text(
                        text = "${device.rssi} dBm",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = colors.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = when {
                            isConnected -> "LINKED"
                            device.isBonded -> "PAIRED"
                            else -> "TAP TO PAIR"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.sp),
                        color = if (isConnected || device.isBonded) colors.primary else accent.warning,
                    )
                }
            }
        }
    }
}

@Composable
private fun RssiSignalBars(rssiDbm: Int) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.outlineVariant
    val level = when {
        rssiDbm >= -58 -> 4
        rssiDbm >= -70 -> 3
        rssiDbm >= -82 -> 2
        else -> 1
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        for (i in 1..4) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height((4 + i * 3).dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(if (i <= level) activeColor else inactiveColor.copy(alpha = 0.45f)),
            )
        }
    }
}

/**
 * </> Code & Protocol Terminal dialog: Live TX/RX stream + editable Arduino/ESP32 command mapping.
 */
@Composable
fun TerminalAndCommandsDialog(
    state: ControllerUiState,
    strings: UiStrings,
    onDismiss: () -> Unit,
    onTabChange: (Int) -> Unit,
    onSendManual: (String) -> Unit,
    onClearLogs: () -> Unit,
    onSaveConfig: (CommandConfig) -> Unit,
    onResetConfig: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val accent = LocalControllerColors.current
    var draftCmd by remember(state.commandConfig) { mutableStateOf(state.commandConfig) }
    var manualInput by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(state.logs.size) {
        if (state.logs.isNotEmpty()) {
            listState.animateScrollToItem(state.logs.lastIndex)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 360.dp, max = 660.dp)
                .fillMaxWidth(0.84f)
                .heightIn(max = 365.dp)
                .testTag("terminal_dialog"),
            shape = RoundedCornerShape(16.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, accent.panelBorder),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Header + tab switcher + close
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = strings.terminalTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, accent.panelBorder, RoundedCornerShape(8.dp)),
                    ) {
                        TabPill(
                            text = strings.liveLog,
                            selected = state.activeTerminalTab == 0,
                            onClick = { onTabChange(0) },
                        )
                        TabPill(
                            text = strings.commandMap,
                            selected = state.activeTerminalTab == 1,
                            onClick = { onTabChange(1) },
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = strings.cancel,
                            tint = colors.onSurfaceVariant,
                        )
                    }
                }

                if (state.activeTerminalTab == 0) {
                    // Live TX/RX log console
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .height(175.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.background)
                            .border(1.dp, accent.panelBorder, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                    ) {
                        LazyColumn(
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            items(state.logs, key = { it.id }) { entry ->
                                val tagColor = when (entry.direction) {
                                    "TX" -> colors.primary
                                    "RX" -> accent.warning
                                    else -> colors.onSurfaceVariant
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = entry.timestamp,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant.copy(alpha = 0.65f),
                                    )
                                    Text(
                                        text = entry.direction,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = tagColor,
                                    )
                                    Text(
                                        text = entry.payload,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.onSurface,
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = manualInput,
                            onValueChange = { manualInput = it },
                            placeholder = { Text("e.g. F, M200, q", style = MaterialTheme.typography.bodyMedium) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.primary,
                                unfocusedBorderColor = accent.panelBorder,
                                focusedTextColor = colors.onSurface,
                                unfocusedTextColor = colors.onSurface,
                            ),
                        )
                        IconButton(onClick = onClearLogs) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = strings.clear,
                                tint = colors.onSurfaceVariant,
                            )
                        }
                        Button(
                            onClick = {
                                onSendManual(manualInput)
                                manualInput = ""
                            },
                            modifier = Modifier.height(48.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = Color.White,
                            ),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.send, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                } else {
                    // Editable Command Map
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(max = 185.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CommandField("FWD", draftCmd.forward, { draftCmd = draftCmd.copy(forward = it) }, Modifier.weight(1f))
                            CommandField("BACK", draftCmd.backward, { draftCmd = draftCmd.copy(backward = it) }, Modifier.weight(1f))
                            CommandField("LEFT", draftCmd.left, { draftCmd = draftCmd.copy(left = it) }, Modifier.weight(1f))
                            CommandField("RIGHT", draftCmd.right, { draftCmd = draftCmd.copy(right = it) }, Modifier.weight(1f))
                            CommandField("STOP", draftCmd.stop, { draftCmd = draftCmd.copy(stop = it) }, Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CommandField("FWD-L", draftCmd.forwardLeft, { draftCmd = draftCmd.copy(forwardLeft = it) }, Modifier.weight(1f))
                            CommandField("FWD-R", draftCmd.forwardRight, { draftCmd = draftCmd.copy(forwardRight = it) }, Modifier.weight(1f))
                            CommandField("BK-L", draftCmd.backwardLeft, { draftCmd = draftCmd.copy(backwardLeft = it) }, Modifier.weight(1f))
                            CommandField("BK-R", draftCmd.backwardRight, { draftCmd = draftCmd.copy(backwardRight = it) }, Modifier.weight(1f))
                            CommandField("PWM Pre", draftCmd.pwmPrefix, { draftCmd = draftCmd.copy(pwmPrefix = it) }, Modifier.weight(1f))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Classic 0–10 chars (0..9, q for 10)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                            Switch(
                                checked = draftCmd.useClassicScale10Chars,
                                onCheckedChange = { draftCmd = draftCmd.copy(useClassicScale10Chars = it) },
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Append newline (\\n) on 0–255 PWM packets",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                            Switch(
                                checked = draftCmd.appendNewlineForPwm,
                                onCheckedChange = { draftCmd = draftCmd.copy(appendNewlineForPwm = it) },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                onResetConfig()
                                draftCmd = CommandConfig()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            border = BorderStroke(1.dp, accent.panelBorder),
                        ) {
                            Text(strings.resetDefaults, color = colors.onSurfaceVariant)
                        }
                        Button(
                            onClick = {
                                onSaveConfig(draftCmd)
                                onDismiss()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = Color.White,
                            ),
                        ) {
                            Text(strings.save, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .background(if (selected) colors.primary.copy(alpha = 0.22f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (selected) colors.primary else colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun CommandField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val accent = LocalControllerColors.current
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= 4) onValueChange(it) },
        label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
        singleLine = true,
        modifier = modifier,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = colors.primary,
            unfocusedBorderColor = accent.panelBorder,
            focusedTextColor = colors.onSurface,
            unfocusedTextColor = colors.onSurface,
        ),
    )
}
