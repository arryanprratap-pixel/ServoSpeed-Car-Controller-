package com.example.model

enum class ControllerMode { BASIC, ADVANCED }

enum class SpeedScaleMode { SCALE_0_10, PWM_0_255 }

enum class AppLanguage(val displayName: String, val code: String) {
    ENGLISH("English", "en"),
    HINDI("हिन्दी", "hi"),
    SPANISH("Español", "es"),
    FRENCH("Français", "fr"),
}

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    SIMULATED,
}

enum class DriveCommand(val label: String) {
    STOP("Stop"),
    FORWARD("Forward"),
    BACKWARD("Backward"),
    LEFT("Left"),
    RIGHT("Right"),
    FORWARD_LEFT("Fwd-Left"),
    FORWARD_RIGHT("Fwd-Right"),
    BACKWARD_LEFT("Back-Left"),
    BACKWARD_RIGHT("Back-Right"),
}

data class CommandConfig(
    val forward: String = "F",
    val backward: String = "B",
    val left: String = "L",
    val right: String = "R",
    val forwardLeft: String = "G",
    val forwardRight: String = "I",
    val backwardLeft: String = "H",
    val backwardRight: String = "J",
    val stop: String = "S",
    val headlightsOn: String = "W",
    val headlightsOff: String = "w",
    val rearLightOn: String = "U",
    val rearLightOff: String = "u",
    val hazardOn: String = "X",
    val hazardOff: String = "x",
    val hornOn: String = "V",
    val hornOff: String = "v",
    val parkToggle: String = "P",
    val driftBoostOn: String = "D",
    val driftBoostOff: String = "d",
    val f1: String = "1",
    val f2: String = "2",
    val f3: String = "3",
    val f4: String = "4",
    /** Prefix for 0-255 PWM speed packets, e.g. "M" sends "M180\n". Empty sends raw "180\n". */
    val pwmPrefix: String = "M",
    val appendNewlineForPwm: Boolean = true,
    /** Classic HC-05 mapping for 0-10 scale: 0..9 -> "0".."9", 10 -> "q". */
    val useClassicScale10Chars: Boolean = true,
)

data class BluetoothDeviceUi(
    val name: String,
    val address: String,
    val isBonded: Boolean,
    val rssi: Int? = null,
    val chipTag: String? = null,
)

data class LogEntry(
    val id: Long,
    val timestamp: String,
    val direction: String, // "TX", "RX", "SYS"
    val payload: String,
)

data class ControllerUiState(
    // Driving inputs
    val forwardPressed: Boolean = false,
    val backwardPressed: Boolean = false,
    val leftPressed: Boolean = false,
    val rightPressed: Boolean = false,
    val tiltSteerDirection: Int = 0, // -1 left, 0 center, +1 right
    val tiltAngleDeg: Float = 0f,
    val activeCommand: DriveCommand = DriveCommand.STOP,
    val lastSentToken: String = "S",

    // Motor speed controller (synchronized 0-255 PWM and 0-10 scale)
    val speedScaleMode: SpeedScaleMode = SpeedScaleMode.PWM_0_255,
    val speedPwm: Int = 180, // 0..255
    val speedLevel10: Int = 7, // 0..10
    val leftMotorPwmPreview: Int = 0,
    val rightMotorPwmPreview: Int = 0,

    // Vehicle toggles & auxiliaries
    val rearLightOn: Boolean = false,
    val headlightsOn: Boolean = false,
    val parkingBrakeOn: Boolean = false,
    val hazardOn: Boolean = false,
    val hazardBlinkVisible: Boolean = false,
    val hornPressed: Boolean = false,
    val driftBoostOn: Boolean = false,
    val gyroEnabled: Boolean = false,
    val f1On: Boolean = false,
    val f2On: Boolean = false,
    val f3On: Boolean = false,
    val f4On: Boolean = false,
    val isDockExpanded: Boolean = true,

    // Settings
    val mode: ControllerMode = ControllerMode.BASIC,
    val vibrationEnabled: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val darkMode: Boolean = true,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val moreSettingsExpanded: Boolean = false,
    val steerSensitivity: Float = 0.55f, // 0.2..1.0
    val autoStopOnRelease: Boolean = true,
    val keepScreenOn: Boolean = true,
    val autoReconnect: Boolean = true,
    val simulationMode: Boolean = false,
    val commandConfig: CommandConfig = CommandConfig(),

    // UI overlays
    val isDrawerOpen: Boolean = false,
    val showBtPermissionDialog: Boolean = false,
    val btPermissionPermanentlyDenied: Boolean = false,
    val showBtNotEnabledDialog: Boolean = false,
    val showDevicePickerDialog: Boolean = false,
    val showTerminalDialog: Boolean = false,
    val activeTerminalTab: Int = 0, // 0 = Live Terminal, 1 = Command Map

    // Bluetooth connection
    val isBluetoothSupported: Boolean = true,
    val isBluetoothEnabled: Boolean = false,
    val hasBluetoothPermissions: Boolean = false,
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val connectionStage: String? = null,
    val connectedDeviceName: String? = null,
    val connectedDeviceAddress: String? = null,
    val connectedSinceMs: Long? = null,
    val connectedDurationSec: Int = 0,
    val lastDeviceName: String? = null,
    val lastDeviceAddress: String? = null,
    val connectingAddress: String? = null,
    val pairedDevices: List<BluetoothDeviceUi> = emptyList(),
    val discoveredDevices: List<BluetoothDeviceUi> = emptyList(),
    val isScanning: Boolean = false,
    val statusMessage: String? = null,

    // Logs
    val logs: List<LogEntry> = emptyList(),
    val txPacketCount: Int = 0,
    val rxPacketCount: Int = 0,
) {
    val effectiveLeftPressed: Boolean get() = leftPressed || (gyroEnabled && tiltSteerDirection < 0)
    val effectiveRightPressed: Boolean get() = rightPressed || (gyroEnabled && tiltSteerDirection > 0)
    val isConnectedOrSim: Boolean
        get() = connectionStatus == ConnectionStatus.CONNECTED || connectionStatus == ConnectionStatus.SIMULATED
}

fun pwmToLevel10(pwm: Int): Int = ((pwm.coerceIn(0, 255) / 255f) * 10f).let { kotlin.math.round(it).toInt() }.coerceIn(0, 10)

fun level10ToPwm(level: Int): Int = ((level.coerceIn(0, 10) / 10f) * 255f).let { kotlin.math.round(it).toInt() }.coerceIn(0, 255)
