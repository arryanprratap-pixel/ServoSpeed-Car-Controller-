package com.example.ui

import android.app.Application
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BluetoothSppManager
import com.example.data.PreferencesManager
import com.example.data.TiltSensorManager
import com.example.model.AppLanguage
import com.example.model.BluetoothDeviceUi
import com.example.model.CommandConfig
import com.example.model.ConnectionStatus
import com.example.model.ControllerMode
import com.example.model.ControllerUiState
import com.example.model.DriveCommand
import com.example.model.LogEntry
import com.example.model.SpeedScaleMode
import com.example.model.level10ToPwm
import com.example.model.pwmToLevel10
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ControllerViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = PreferencesManager(application)
    val bluetoothManager = BluetoothSppManager(application)

    private val vibrator: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            application.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            application.getSystemService(Vibrator::class.java)
        }
    }.getOrNull()

    private val tiltSensorManager = TiltSensorManager(application) { direction, angle ->
        handleTiltUpdate(direction, angle)
    }

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)
    private var logCounter = 1L
    private var hazardBlinkJob: Job? = null
    private var speedDebounceJob: Job? = null
    private var statusClearJob: Job? = null

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<ControllerUiState> = _uiState.asStateFlow()

    private var launchOnboardingStarted = false

    init {
        tiltSensorManager.setSensitivity(_uiState.value.steerSensitivity)
        observeBluetooth()
        appendLog("SYS", "ApexRC ready • Speed ${_uiState.value.speedPwm}/255 (Lv ${_uiState.value.speedLevel10}/10)")
    }

    private fun buildInitialState(): ControllerUiState {
        val saved = prefs.load()
        return ControllerUiState(
            mode = saved.mode,
            vibrationEnabled = saved.vibrationEnabled,
            hapticsEnabled = saved.hapticsEnabled,
            darkMode = saved.darkMode,
            language = saved.language,
            steerSensitivity = saved.steerSensitivity,
            autoStopOnRelease = saved.autoStopOnRelease,
            keepScreenOn = saved.keepScreenOn,
            autoReconnect = saved.autoReconnect,
            lastDeviceName = saved.lastDeviceName,
            lastDeviceAddress = saved.lastDeviceAddress,
            speedScaleMode = saved.speedScaleMode,
            speedPwm = saved.speedPwm,
            speedLevel10 = pwmToLevel10(saved.speedPwm),
            commandConfig = saved.commandConfig,
            isBluetoothSupported = bluetoothManager.isBluetoothSupported(),
            isBluetoothEnabled = bluetoothManager.isBluetoothEnabled(),
            hasBluetoothPermissions = bluetoothManager.hasRequiredPermissions(),
        )
    }

    /**
     * Called once when MainActivity starts so the real Android Bluetooth permission
     * prompt (Android 12+) appears FIRST, followed by Enable Bluetooth if BT is OFF,
     * and finally auto-reconnect to the last RC car or show the device picker.
     */
    fun onFirstLaunchCheck(requestSystemPermissions: () -> Unit) {
        if (launchOnboardingStarted) return
        launchOnboardingStarted = true
        refreshBluetoothState()

        if (!bluetoothManager.isBluetoothSupported()) {
            appendLog("SYS", "Bluetooth radio unavailable on this device")
            return
        }

        if (!bluetoothManager.hasRequiredPermissions()) {
            // Immediately invoke Android's Bluetooth Allow permission prompt first
            requestSystemPermissions()
        } else if (!bluetoothManager.isBluetoothEnabled()) {
            _uiState.update { it.copy(showBtNotEnabledDialog = true) }
        } else {
            bluetoothManager.refreshPairedDevices()
            maybeAutoReconnect()
        }
    }

    fun onPermissionsResult(granted: Boolean, permanentlyDenied: Boolean) {
        refreshBluetoothState()
        if (granted) {
            _uiState.update {
                it.copy(
                    showBtPermissionDialog = false,
                    btPermissionPermanentlyDenied = false,
                )
            }
            if (!bluetoothManager.isBluetoothEnabled()) {
                _uiState.update { it.copy(showBtNotEnabledDialog = true) }
            } else {
                bluetoothManager.refreshPairedDevices()
                if (!maybeAutoReconnect()) {
                    _uiState.update { it.copy(showDevicePickerDialog = true) }
                }
            }
        } else {
            _uiState.update {
                it.copy(
                    showBtPermissionDialog = true,
                    btPermissionPermanentlyDenied = permanentlyDenied,
                )
            }
            appendLog("SYS", "Bluetooth permission denied")
        }
    }

    private fun maybeAutoReconnect(): Boolean {
        val s = _uiState.value
        if (!s.autoReconnect || s.lastDeviceAddress.isNullOrBlank()) return false
        if (s.connectionStatus == ConnectionStatus.CONNECTED || s.connectionStatus == ConnectionStatus.CONNECTING) {
            return true
        }
        val target = BluetoothDeviceUi(
            name = s.lastDeviceName ?: "RC Car",
            address = s.lastDeviceAddress,
            isBonded = true,
        )
        bluetoothManager.connectTo(target)
        return true
    }

    private fun observeBluetooth() {
        viewModelScope.launch {
            bluetoothManager.connectionStatus.collect { status ->
                _uiState.update { state ->
                    if (state.simulationMode && status == ConnectionStatus.DISCONNECTED) {
                        state.copy(connectionStatus = ConnectionStatus.SIMULATED)
                    } else {
                        state.copy(
                            connectionStatus = status,
                            simulationMode = if (status == ConnectionStatus.CONNECTED) false else state.simulationMode,
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            bluetoothManager.connectedName.collect { name ->
                _uiState.update { it.copy(connectedDeviceName = name) }
            }
        }
        viewModelScope.launch {
            bluetoothManager.connectedAddress.collect { addr ->
                _uiState.update { it.copy(connectedDeviceAddress = addr) }
            }
        }
        viewModelScope.launch {
            bluetoothManager.connectionStage.collect { stage ->
                _uiState.update { it.copy(connectionStage = stage) }
            }
        }
        viewModelScope.launch {
            bluetoothManager.connectingAddress.collect { addr ->
                _uiState.update { it.copy(connectingAddress = addr) }
            }
        }
        viewModelScope.launch {
            bluetoothManager.connectedSinceMs.collect { since ->
                _uiState.update { it.copy(connectedSinceMs = since, connectedDurationSec = 0) }
            }
        }
        // Live 1-second session timer while actively connected
        viewModelScope.launch {
            while (true) {
                delay(1000L)
                val since = _uiState.value.connectedSinceMs
                if (since != null && _uiState.value.connectionStatus == ConnectionStatus.CONNECTED) {
                    val secs = ((System.currentTimeMillis() - since) / 1000L).toInt().coerceAtLeast(0)
                    _uiState.update { it.copy(connectedDurationSec = secs) }
                }
            }
        }
        viewModelScope.launch {
            bluetoothManager.pairedDevices.collect { list ->
                _uiState.update { it.copy(pairedDevices = list) }
            }
        }
        viewModelScope.launch {
            bluetoothManager.discoveredDevices.collect { list ->
                _uiState.update { it.copy(discoveredDevices = list) }
            }
        }
        viewModelScope.launch {
            bluetoothManager.isScanning.collect { scanning ->
                _uiState.update { it.copy(isScanning = scanning) }
            }
        }
        viewModelScope.launch {
            bluetoothManager.adapterEnabled.collect { enabled ->
                _uiState.update { it.copy(isBluetoothEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            bluetoothManager.connectedEvent.collect { device ->
                prefs.saveLastDevice(device.name, device.address)
                _uiState.update {
                    it.copy(
                        lastDeviceName = device.name,
                        lastDeviceAddress = device.address,
                    )
                }
            }
        }
        viewModelScope.launch {
            bluetoothManager.rxMessages.collect { msg ->
                _uiState.update { it.copy(rxPacketCount = it.rxPacketCount + 1) }
                appendLog("RX", msg)
            }
        }
        viewModelScope.launch {
            bluetoothManager.systemEvents.collect { msg ->
                appendLog("SYS", msg)
                showTransientStatus(msg)
            }
        }
    }

    fun refreshBluetoothState() {
        val supported = bluetoothManager.isBluetoothSupported()
        val enabled = bluetoothManager.isBluetoothEnabled()
        val perms = bluetoothManager.hasRequiredPermissions()
        _uiState.update {
            it.copy(
                isBluetoothSupported = supported,
                isBluetoothEnabled = enabled,
                hasBluetoothPermissions = perms,
            )
        }
        if (enabled && perms) {
            bluetoothManager.refreshPairedDevices()
        }
    }

    // --- Driving inputs (multi-touch safe) ---

    fun setForwardPressed(pressed: Boolean) {
        if (_uiState.value.forwardPressed == pressed) return
        if (pressed) pulseVibration(22)
        _uiState.update {
            it.copy(
                forwardPressed = pressed,
                backwardPressed = if (pressed) false else it.backwardPressed,
                parkingBrakeOn = if (pressed) false else it.parkingBrakeOn,
            )
        }
        recomputeDriveCommand()
    }

    fun setBackwardPressed(pressed: Boolean) {
        if (_uiState.value.backwardPressed == pressed) return
        if (pressed) pulseVibration(22)
        _uiState.update {
            it.copy(
                backwardPressed = pressed,
                forwardPressed = if (pressed) false else it.forwardPressed,
                parkingBrakeOn = if (pressed) false else it.parkingBrakeOn,
            )
        }
        recomputeDriveCommand()
    }

    fun setLeftPressed(pressed: Boolean) {
        if (_uiState.value.leftPressed == pressed) return
        if (pressed) pulseVibration(18)
        _uiState.update {
            it.copy(
                leftPressed = pressed,
                rightPressed = if (pressed) false else it.rightPressed,
            )
        }
        recomputeDriveCommand()
    }

    fun setRightPressed(pressed: Boolean) {
        if (_uiState.value.rightPressed == pressed) return
        if (pressed) pulseVibration(18)
        _uiState.update {
            it.copy(
                rightPressed = pressed,
                leftPressed = if (pressed) false else it.leftPressed,
            )
        }
        recomputeDriveCommand()
    }

    private fun handleTiltUpdate(direction: Int, angleDeg: Float) {
        val state = _uiState.value
        if (!state.gyroEnabled) return
        val dirChanged = state.tiltSteerDirection != direction
        _uiState.update { it.copy(tiltSteerDirection = direction, tiltAngleDeg = angleDeg) }
        if (dirChanged) {
            recomputeDriveCommand()
        }
    }

    private fun recomputeDriveCommand() {
        val s = _uiState.value
        val cfg = s.commandConfig
        val fwd = s.forwardPressed
        val back = s.backwardPressed
        val left = s.effectiveLeftPressed
        val right = s.effectiveRightPressed

        if (s.parkingBrakeOn) {
            val prev = s.activeCommand
            _uiState.update {
                it.copy(
                    activeCommand = DriveCommand.STOP,
                    lastSentToken = cfg.stop,
                    leftMotorPwmPreview = 0,
                    rightMotorPwmPreview = 0,
                )
            }
            if (prev != DriveCommand.STOP) {
                transmitPacket(cfg.stop)
            }
            return
        }

        val cmd = when {
            fwd && left -> DriveCommand.FORWARD_LEFT
            fwd && right -> DriveCommand.FORWARD_RIGHT
            back && left -> DriveCommand.BACKWARD_LEFT
            back && right -> DriveCommand.BACKWARD_RIGHT
            fwd -> DriveCommand.FORWARD
            back -> DriveCommand.BACKWARD
            left -> DriveCommand.LEFT
            right -> DriveCommand.RIGHT
            else -> DriveCommand.STOP
        }

        if (cmd == DriveCommand.STOP && !s.autoStopOnRelease && !s.parkingBrakeOn) {
            return
        }

        val token = when (cmd) {
            DriveCommand.FORWARD -> cfg.forward
            DriveCommand.BACKWARD -> cfg.backward
            DriveCommand.LEFT -> cfg.left
            DriveCommand.RIGHT -> cfg.right
            DriveCommand.FORWARD_LEFT -> cfg.forwardLeft
            DriveCommand.FORWARD_RIGHT -> cfg.forwardRight
            DriveCommand.BACKWARD_LEFT -> cfg.backwardLeft
            DriveCommand.BACKWARD_RIGHT -> cfg.backwardRight
            DriveCommand.STOP -> cfg.stop
        }

        val (leftM, rightM) = computeDifferentialPwm(cmd, s.speedPwm, s.driftBoostOn)
        val changed = cmd != s.activeCommand || token != s.lastSentToken

        _uiState.update {
            it.copy(
                activeCommand = cmd,
                lastSentToken = token,
                leftMotorPwmPreview = leftM,
                rightMotorPwmPreview = rightM,
            )
        }
        if (changed) {
            transmitPacket(token)
        }
    }

    private fun computeDifferentialPwm(cmd: DriveCommand, basePwm: Int, boost: Boolean): Pair<Int, Int> {
        val eff = if (boost) ((basePwm * 1.15f).toInt().coerceAtMost(255)) else basePwm
        val turn = (eff * 0.45f).toInt()
        return when (cmd) {
            DriveCommand.STOP -> 0 to 0
            DriveCommand.FORWARD -> eff to eff
            DriveCommand.BACKWARD -> -eff to -eff
            DriveCommand.LEFT -> -eff to eff
            DriveCommand.RIGHT -> eff to -eff
            DriveCommand.FORWARD_LEFT -> turn to eff
            DriveCommand.FORWARD_RIGHT -> eff to turn
            DriveCommand.BACKWARD_LEFT -> -turn to -eff
            DriveCommand.BACKWARD_RIGHT -> -eff to -turn
        }
    }

    // --- Dual Speed Controller (0-255 PWM & 0-10 Scale) ---

    fun setSpeedScaleMode(mode: SpeedScaleMode) {
        if (_uiState.value.speedScaleMode == mode) return
        pulseVibration(14)
        prefs.saveString("speed_mode", mode.name)
        _uiState.update { it.copy(speedScaleMode = mode) }
        transmitSpeed(immediate = true)
    }

    fun setSpeedPwm(rawPwm: Int) {
        val clamped = rawPwm.coerceIn(0, 255)
        if (clamped == _uiState.value.speedPwm) return
        val mapped10 = pwmToLevel10(clamped)
        _uiState.update { s ->
            val (l, r) = computeDifferentialPwm(s.activeCommand, clamped, s.driftBoostOn)
            s.copy(
                speedPwm = clamped,
                speedLevel10 = mapped10,
                leftMotorPwmPreview = l,
                rightMotorPwmPreview = r,
            )
        }
        prefs.saveInt("speed_pwm", clamped)
        transmitSpeed(immediate = false)
    }

    fun setSpeedLevel10(rawLevel: Int) {
        val clamped = rawLevel.coerceIn(0, 10)
        val mappedPwm = level10ToPwm(clamped)
        if (clamped == _uiState.value.speedLevel10 && mappedPwm == _uiState.value.speedPwm) return
        pulseVibration(16)
        _uiState.update { s ->
            val (l, r) = computeDifferentialPwm(s.activeCommand, mappedPwm, s.driftBoostOn)
            s.copy(
                speedLevel10 = clamped,
                speedPwm = mappedPwm,
                leftMotorPwmPreview = l,
                rightMotorPwmPreview = r,
            )
        }
        prefs.saveInt("speed_pwm", mappedPwm)
        transmitSpeed(immediate = false)
    }

    fun stepSpeed(delta: Int) {
        val s = _uiState.value
        if (s.speedScaleMode == SpeedScaleMode.SCALE_0_10) {
            setSpeedLevel10(s.speedLevel10 + delta)
        } else {
            setSpeedPwm(s.speedPwm + delta)
        }
    }

    private fun transmitSpeed(immediate: Boolean) {
        speedDebounceJob?.cancel()
        val sendBlock: () -> Unit = {
            val s = _uiState.value
            val cfg = s.commandConfig
            val packet = when (s.speedScaleMode) {
                SpeedScaleMode.SCALE_0_10 -> {
                    if (cfg.useClassicScale10Chars) {
                        if (s.speedLevel10 >= 10) "q" else s.speedLevel10.toString()
                    } else {
                        val suffix = if (cfg.appendNewlineForPwm) "\n" else ""
                        "${cfg.pwmPrefix}${s.speedPwm}$suffix"
                    }
                }
                SpeedScaleMode.PWM_0_255 -> {
                    val suffix = if (cfg.appendNewlineForPwm) "\n" else ""
                    "${cfg.pwmPrefix}${s.speedPwm}$suffix"
                }
            }
            transmitPacket(packet)
        }
        if (immediate) {
            sendBlock()
        } else {
            speedDebounceJob = viewModelScope.launch {
                delay(45L)
                sendBlock()
            }
        }
    }

    // --- Top bar & Auxiliary Controls ---

    fun toggleRearLight() {
        pulseVibration(18)
        val next = !_uiState.value.rearLightOn
        val cfg = _uiState.value.commandConfig
        _uiState.update { it.copy(rearLightOn = next) }
        transmitPacket(if (next) cfg.rearLightOn else cfg.rearLightOff)
    }

    fun toggleHeadlights() {
        pulseVibration(18)
        val next = !_uiState.value.headlightsOn
        val cfg = _uiState.value.commandConfig
        _uiState.update { it.copy(headlightsOn = next) }
        transmitPacket(if (next) cfg.headlightsOn else cfg.headlightsOff)
    }

    fun toggleParkingBrake() {
        pulseVibration(35)
        val next = !_uiState.value.parkingBrakeOn
        val cfg = _uiState.value.commandConfig
        _uiState.update {
            it.copy(
                parkingBrakeOn = next,
                forwardPressed = if (next) false else it.forwardPressed,
                backwardPressed = if (next) false else it.backwardPressed,
            )
        }
        transmitPacket(if (next) cfg.parkToggle else cfg.stop)
        recomputeDriveCommand()
    }

    fun toggleHazard() {
        pulseVibration(25)
        val next = !_uiState.value.hazardOn
        val cfg = _uiState.value.commandConfig
        _uiState.update { it.copy(hazardOn = next, hazardBlinkVisible = next) }
        transmitPacket(if (next) cfg.hazardOn else cfg.hazardOff)

        hazardBlinkJob?.cancel()
        if (next) {
            hazardBlinkJob = viewModelScope.launch {
                while (true) {
                    delay(480L)
                    _uiState.update { it.copy(hazardBlinkVisible = !it.hazardBlinkVisible) }
                }
            }
        }
    }

    fun setHornPressed(pressed: Boolean) {
        if (_uiState.value.hornPressed == pressed) return
        if (pressed) pulseVibration(40)
        val cfg = _uiState.value.commandConfig
        _uiState.update { it.copy(hornPressed = pressed) }
        transmitPacket(if (pressed) cfg.hornOn else cfg.hornOff)
    }

    fun toggleDriftBoost() {
        pulseVibration(32)
        val next = !_uiState.value.driftBoostOn
        val cfg = _uiState.value.commandConfig
        _uiState.update { s ->
            val (l, r) = computeDifferentialPwm(s.activeCommand, s.speedPwm, next)
            s.copy(driftBoostOn = next, leftMotorPwmPreview = l, rightMotorPwmPreview = r)
        }
        transmitPacket(if (next) cfg.driftBoostOn else cfg.driftBoostOff)
    }

    fun toggleGyroSteering() {
        pulseVibration(22)
        val next = !_uiState.value.gyroEnabled
        if (next && !tiltSensorManager.isAvailable) {
            showTransientStatus("Accelerometer sensor unavailable on this device.")
            appendLog("SYS", "Tilt steering unavailable (no accelerometer)")
            return
        }
        _uiState.update {
            it.copy(
                gyroEnabled = next,
                tiltSteerDirection = if (!next) 0 else it.tiltSteerDirection,
                tiltAngleDeg = if (!next) 0f else it.tiltAngleDeg,
            )
        }
        if (next) {
            tiltSensorManager.start()
            showTransientStatus("Gyro tilt steering enabled")
        } else {
            tiltSensorManager.stop()
            recomputeDriveCommand()
        }
    }

    fun toggleFunctionKey(index: Int) {
        pulseVibration(20)
        val cfg = _uiState.value.commandConfig
        val (token, label) = when (index) {
            1 -> {
                val n = !_uiState.value.f1On
                _uiState.update { it.copy(f1On = n) }
                cfg.f1 to "F1 ${if (n) "ON" else "OFF"}"
            }
            2 -> {
                val n = !_uiState.value.f2On
                _uiState.update { it.copy(f2On = n) }
                cfg.f2 to "F2 ${if (n) "ON" else "OFF"}"
            }
            3 -> {
                val n = !_uiState.value.f3On
                _uiState.update { it.copy(f3On = n) }
                cfg.f3 to "F3 ${if (n) "ON" else "OFF"}"
            }
            else -> {
                val n = !_uiState.value.f4On
                _uiState.update { it.copy(f4On = n) }
                cfg.f4 to "F4 ${if (n) "ON" else "OFF"}"
            }
        }
        transmitPacket(token)
        showTransientStatus(label)
    }

    fun toggleDockExpanded() {
        _uiState.update { it.copy(isDockExpanded = !it.isDockExpanded) }
    }

    // --- Settings drawer ---

    fun setDrawerOpen(open: Boolean) {
        _uiState.update { it.copy(isDrawerOpen = open) }
    }

    fun setMode(mode: ControllerMode) {
        prefs.saveString("mode", mode.name)
        _uiState.update { it.copy(mode = mode) }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        prefs.saveBoolean("vibration", enabled)
        _uiState.update { it.copy(vibrationEnabled = enabled) }
        if (enabled) pulseVibration(45)
    }

    fun setHapticsEnabled(enabled: Boolean) {
        prefs.saveBoolean("haptics", enabled)
        _uiState.update { it.copy(hapticsEnabled = enabled) }
    }

    fun setDarkMode(enabled: Boolean) {
        prefs.saveBoolean("dark_mode", enabled)
        _uiState.update { it.copy(darkMode = enabled) }
    }

    fun setLanguage(language: AppLanguage) {
        prefs.saveString("language", language.name)
        _uiState.update { it.copy(language = language) }
    }

    fun toggleMoreSettings() {
        _uiState.update { it.copy(moreSettingsExpanded = !it.moreSettingsExpanded) }
    }

    fun setSteerSensitivity(value: Float) {
        val clamped = value.coerceIn(0.2f, 1.0f)
        prefs.saveFloat("steer_sensitivity", clamped)
        tiltSensorManager.setSensitivity(clamped)
        _uiState.update { it.copy(steerSensitivity = clamped) }
    }

    fun setAutoStopOnRelease(enabled: Boolean) {
        prefs.saveBoolean("auto_stop", enabled)
        _uiState.update { it.copy(autoStopOnRelease = enabled) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        prefs.saveBoolean("keep_screen_on", enabled)
        _uiState.update { it.copy(keepScreenOn = enabled) }
    }

    fun setAutoReconnect(enabled: Boolean) {
        prefs.saveBoolean("auto_reconnect", enabled)
        _uiState.update { it.copy(autoReconnect = enabled) }
    }

    fun dismissBtPermissionDialog() {
        _uiState.update { it.copy(showBtPermissionDialog = false) }
    }

    fun reconnectLastDevice() {
        val s = _uiState.value
        val addr = s.lastDeviceAddress ?: return
        val name = s.lastDeviceName ?: "RC Car"
        _uiState.update { it.copy(showDevicePickerDialog = false) }
        bluetoothManager.connectTo(BluetoothDeviceUi(name = name, address = addr, isBonded = true))
    }

    fun setSimulationMode(enabled: Boolean) {
        if (enabled) {
            bluetoothManager.disconnect(silent = true)
            _uiState.update {
                it.copy(
                    simulationMode = true,
                    connectionStatus = ConnectionStatus.SIMULATED,
                    connectedDeviceName = "Local Preview",
                    connectedDeviceAddress = "TX MONITOR",
                )
            }
            appendLog("SYS", "Local Preview Mode enabled (packets logged only)")
        } else {
            _uiState.update {
                it.copy(
                    simulationMode = false,
                    connectionStatus = ConnectionStatus.DISCONNECTED,
                    connectedDeviceName = null,
                    connectedDeviceAddress = null,
                )
            }
            appendLog("SYS", "Local Preview Mode disabled")
        }
    }

    // --- Dialogs & Bluetooth Actions ---

    fun onConnectionIconTapped() {
        refreshBluetoothState()
        val s = _uiState.value
        if (!s.isBluetoothSupported) {
            _uiState.update { it.copy(showDevicePickerDialog = true) }
            showTransientStatus("Bluetooth hardware unavailable on this device")
        } else if (!s.hasBluetoothPermissions) {
            _uiState.update { it.copy(showBtPermissionDialog = true) }
        } else if (!s.isBluetoothEnabled) {
            _uiState.update { it.copy(showBtNotEnabledDialog = true) }
        } else {
            bluetoothManager.refreshPairedDevices()
            _uiState.update { it.copy(showDevicePickerDialog = true) }
        }
    }

    fun dismissBtNotEnabledDialog() {
        _uiState.update { it.copy(showBtNotEnabledDialog = false) }
    }

    fun dismissDevicePickerDialog() {
        bluetoothManager.stopScan()
        _uiState.update { it.copy(showDevicePickerDialog = false) }
    }

    fun onBluetoothEnableResult(enabled: Boolean) {
        refreshBluetoothState()
        _uiState.update { it.copy(showBtNotEnabledDialog = false) }
        if (enabled) {
            appendLog("SYS", "Bluetooth enabled")
            bluetoothManager.refreshPairedDevices()
            _uiState.update { it.copy(showDevicePickerDialog = true) }
        } else {
            appendLog("SYS", "Bluetooth enable declined")
        }
    }

    fun startDeviceScan() {
        bluetoothManager.startScan()
    }

    fun connectToDevice(device: BluetoothDeviceUi) {
        _uiState.update { it.copy(showDevicePickerDialog = false) }
        bluetoothManager.connectTo(device)
    }

    fun disconnectDevice() {
        if (_uiState.value.simulationMode) {
            setSimulationMode(false)
        } else {
            bluetoothManager.disconnect("Disconnected by user")
        }
    }

    // --- Terminal & Command Config ---

    fun setTerminalDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showTerminalDialog = visible) }
    }

    fun setTerminalTab(tabIndex: Int) {
        _uiState.update { it.copy(activeTerminalTab = tabIndex) }
    }

    fun sendManualCommand(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        transmitPacket(clean)
    }

    fun clearLogs() {
        _uiState.update { it.copy(logs = emptyList(), txPacketCount = 0) }
    }

    fun saveCommandConfig(config: CommandConfig) {
        prefs.saveCommandConfig(config)
        _uiState.update { it.copy(commandConfig = config) }
        appendLog("SYS", "Command protocol saved (PWM prefix='${config.pwmPrefix}')")
        showTransientStatus("Command map saved")
    }

    fun resetCommandConfig() {
        val defaults = CommandConfig()
        saveCommandConfig(defaults)
    }

    // --- Packet TX & Utilities ---

    private fun transmitPacket(raw: String) {
        val displayToken = raw.replace("\n", "\\n").replace("\r", "")
        appendLog("TX", displayToken)
        _uiState.update { it.copy(txPacketCount = it.txPacketCount + 1) }
        if (_uiState.value.connectionStatus == ConnectionStatus.CONNECTED) {
            bluetoothManager.send(raw)
        }
    }

    private fun appendLog(direction: String, payload: String) {
        val entry = LogEntry(
            id = logCounter++,
            timestamp = timeFormat.format(Date()),
            direction = direction,
            payload = payload,
        )
        _uiState.update { state ->
            val updated = (state.logs + entry).takeLast(80)
            state.copy(logs = updated)
        }
    }

    private fun showTransientStatus(message: String) {
        statusClearJob?.cancel()
        _uiState.update { it.copy(statusMessage = message) }
        statusClearJob = viewModelScope.launch {
            delay(2600L)
            _uiState.update { it.copy(statusMessage = null) }
        }
    }

    private fun pulseVibration(durationMs: Long) {
        if (!_uiState.value.vibrationEnabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(durationMs)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        hazardBlinkJob?.cancel()
        speedDebounceJob?.cancel()
        statusClearJob?.cancel()
        tiltSensorManager.stop()
        bluetoothManager.release()
    }
}
