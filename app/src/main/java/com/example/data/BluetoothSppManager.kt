package com.example.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.model.BluetoothDeviceUi
import com.example.model.ConnectionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * High-reliability mobile Bluetooth Classic SPP (RFCOMM) manager for HC-05, HC-06,
 * JDY-31, and ESP32 RC cars.
 *
 * Includes:
 * - Real RSSI signal strength tracking (dBm) sorted strongest-first
 * - One-tap auto-pair (`createBond`) + auto-connect on bond completion
 * - Secure -> Insecure -> Channel-1 RFCOMM fallback with live connection stages
 * - Safe failsafe STOP command flush before disconnect
 * - Mutex-serialized writes so multi-touch & 0-255 PWM packets never corrupt
 */
class BluetoothSppManager(private val context: Context) {

    companion object {
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val CONNECT_TIMEOUT_MS = 9500L
        private const val MAX_AUTO_RETRIES = 2
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()

    private val bluetoothAdapter: BluetoothAdapter? = runCatching {
        val manager = context.getSystemService(BluetoothManager::class.java)
        manager?.adapter
    }.getOrNull()

    private var socket: BluetoothSocket? = null
    private var outputStream: OutputStream? = null
    private var inputStream: InputStream? = null
    private var readerJob: Job? = null
    private var connectJob: Job? = null
    private var receiverRegistered = false
    private var pendingAutoConnectAddress: String? = null
    private var userRequestedDisconnect = false
    private var lastAttemptedDevice: BluetoothDeviceUi? = null
    private var retryCount = 0

    private val _connectionStatus = MutableStateFlow(ConnectionStatus.DISCONNECTED)
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    private val _connectionStage = MutableStateFlow<String?>(null)
    val connectionStage: StateFlow<String?> = _connectionStage.asStateFlow()

    private val _connectedName = MutableStateFlow<String?>(null)
    val connectedName: StateFlow<String?> = _connectedName.asStateFlow()

    private val _connectedAddress = MutableStateFlow<String?>(null)
    val connectedAddress: StateFlow<String?> = _connectedAddress.asStateFlow()

    private val _connectingAddress = MutableStateFlow<String?>(null)
    val connectingAddress: StateFlow<String?> = _connectingAddress.asStateFlow()

    private val _connectedSinceMs = MutableStateFlow<Long?>(null)
    val connectedSinceMs: StateFlow<Long?> = _connectedSinceMs.asStateFlow()

    private val _pairedDevices = MutableStateFlow<List<BluetoothDeviceUi>>(emptyList())
    val pairedDevices: StateFlow<List<BluetoothDeviceUi>> = _pairedDevices.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<BluetoothDeviceUi>>(emptyList())
    val discoveredDevices: StateFlow<List<BluetoothDeviceUi>> = _discoveredDevices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _adapterEnabled = MutableStateFlow(isBluetoothEnabled())
    val adapterEnabled: StateFlow<Boolean> = _adapterEnabled.asStateFlow()

    private val _rxMessages = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val rxMessages: SharedFlow<String> = _rxMessages.asSharedFlow()

    private val _systemEvents = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val systemEvents: SharedFlow<String> = _systemEvents.asSharedFlow()

    private val _connectedEvent = MutableSharedFlow<BluetoothDeviceUi>(extraBufferCapacity = 4)
    val connectedEvent: SharedFlow<BluetoothDeviceUi> = _connectedEvent.asSharedFlow()

    private fun detectChipTag(name: String): String? {
        val u = name.uppercase()
        return when {
            u.contains("HC-05") || u.contains("HC05") -> "HC-05"
            u.contains("HC-06") || u.contains("HC06") -> "HC-06"
            u.contains("ESP32") -> "ESP32"
            u.contains("JDY") -> "JDY-SPP"
            u.contains("BT04") || u.contains("BT-04") -> "BT04"
            u.contains("RC") || u.contains("CAR") || u.contains("BOT") -> "RC CAR"
            else -> null
        }
    }

    private val discoveryReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? = extractDevice(intent)
                    if (device != null && hasConnectPermissions()) {
                        val rawName = runCatching { device.name }.getOrNull()
                        val displayName = rawName?.takeIf { it.isNotBlank() }
                            ?: "RC Module (${device.address.takeLast(5)})"
                        val bonded = runCatching { device.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false)
                        val rawRssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE)
                        val rssi = if (rawRssi != Short.MIN_VALUE) rawRssi.toInt() else null

                        val ui = BluetoothDeviceUi(
                            name = displayName,
                            address = device.address,
                            isBonded = bonded,
                            rssi = rssi,
                            chipTag = detectChipTag(displayName),
                        )

                        // Update live RSSI if already seen; sort strongest signal & RC chips first
                        val mutable = _discoveredDevices.value.toMutableList()
                        val idx = mutable.indexOfFirst { it.address == ui.address }
                        if (idx >= 0) {
                            mutable[idx] = ui
                        } else {
                            mutable.add(ui)
                        }
                        mutable.sortWith(
                            compareByDescending<BluetoothDeviceUi> { it.chipTag != null }
                                .thenByDescending { it.rssi ?: -120 }
                                .thenBy { it.name.lowercase() },
                        )
                        _discoveredDevices.value = mutable
                    }
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val device = extractDevice(intent) ?: return
                    val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)
                    val devName = runCatching { device.name }.getOrNull() ?: device.address
                    when (bondState) {
                        BluetoothDevice.BOND_BONDED -> {
                            refreshPairedDevices()
                            _discoveredDevices.value = _discoveredDevices.value.filterNot { it.address == device.address }
                            _systemEvents.tryEmit("Paired with $devName")
                            if (pendingAutoConnectAddress == device.address) {
                                pendingAutoConnectAddress = null
                                connectTo(
                                    BluetoothDeviceUi(
                                        name = devName,
                                        address = device.address,
                                        isBonded = true,
                                        chipTag = detectChipTag(devName),
                                    ),
                                )
                            }
                        }
                        BluetoothDevice.BOND_NONE -> {
                            if (pendingAutoConnectAddress == device.address) {
                                pendingAutoConnectAddress = null
                                _connectingAddress.value = null
                                _connectionStage.value = null
                                _connectionStatus.value = ConnectionStatus.DISCONNECTED
                                _systemEvents.tryEmit("Pairing cancelled — check PIN (usually 1234 or 0000)")
                            }
                        }
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _isScanning.value = false
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                        BluetoothAdapter.STATE_ON -> {
                            _adapterEnabled.value = true
                            refreshPairedDevices()
                            _systemEvents.tryEmit("Bluetooth is ON")
                        }
                        BluetoothAdapter.STATE_OFF, BluetoothAdapter.STATE_TURNING_OFF -> {
                            _adapterEnabled.value = false
                            _isScanning.value = false
                            disconnect(reason = "Bluetooth turned off")
                        }
                    }
                }
            }
        }
    }

    init {
        registerReceiverSafely()
    }

    private fun extractDevice(intent: Intent): BluetoothDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
    }

    fun isBluetoothSupported(): Boolean = bluetoothAdapter != null

    fun isBluetoothEnabled(): Boolean = runCatching { bluetoothAdapter?.isEnabled == true }.getOrDefault(false)

    fun requiredRuntimePermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
            )
        } else {
            emptyArray()
        }
    }

    fun requiredScanPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun hasConnectPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun hasRequiredPermissions(): Boolean {
        return requiredRuntimePermissions().all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasScanPermissions(): Boolean {
        return requiredScanPermissions().all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshPairedDevices() {
        _adapterEnabled.value = isBluetoothEnabled()
        if (!hasConnectPermissions() || !isBluetoothEnabled()) {
            _pairedDevices.value = emptyList()
            return
        }
        val list = runCatching {
            bluetoothAdapter?.bondedDevices
                ?.map {
                    val devName = runCatching { it.name }.getOrNull()
                    val displayName = devName?.takeIf { n -> n.isNotBlank() } ?: "RC Module (${it.address.takeLast(5)})"
                    BluetoothDeviceUi(
                        name = displayName,
                        address = it.address,
                        isBonded = true,
                        chipTag = detectChipTag(displayName),
                    )
                }
                ?.sortedWith(
                    compareByDescending<BluetoothDeviceUi> { it.chipTag != null }
                        .thenBy { it.name.lowercase() },
                )
                .orEmpty()
        }.getOrDefault(emptyList())
        _pairedDevices.value = list
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        if (!isBluetoothEnabled()) {
            _systemEvents.tryEmit("Please enable Bluetooth first.")
            return
        }
        if (!hasScanPermissions()) {
            _systemEvents.tryEmit("Grant Bluetooth scan permission to find nearby cars.")
            return
        }
        _discoveredDevices.value = emptyList()
        runCatching {
            bluetoothAdapter?.cancelDiscovery()
            val started = bluetoothAdapter?.startDiscovery() == true
            _isScanning.value = started
            if (started) {
                _systemEvents.tryEmit("Scanning radio for HC-05 / HC-06 / ESP32…")
            } else {
                _systemEvents.tryEmit("Unable to start scan. Check Bluetooth & try again.")
            }
        }.onFailure {
            _isScanning.value = false
            _systemEvents.tryEmit("Scan error: ${it.message ?: "unknown"}")
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        if (!hasScanPermissions()) return
        runCatching { bluetoothAdapter?.cancelDiscovery() }
        _isScanning.value = false
    }

    /**
     * If unpaired, initiates Android bonding (`createBond`) and auto-connects the moment
     * pairing succeeds. If already paired, opens SPP RFCOMM immediately.
     */
    @SuppressLint("MissingPermission")
    fun connectTo(deviceUi: BluetoothDeviceUi, isRetry: Boolean = false) {
        if (!isBluetoothEnabled()) {
            _systemEvents.tryEmit("Enable Bluetooth to connect.")
            return
        }
        if (!hasConnectPermissions()) {
            _systemEvents.tryEmit("Bluetooth permission required.")
            return
        }
        stopScan()
        if (!isRetry) {
            retryCount = 0
            userRequestedDisconnect = false
        }
        lastAttemptedDevice = deviceUi

        val remote = runCatching { bluetoothAdapter?.getRemoteDevice(deviceUi.address) }.getOrNull()
        if (remote == null) {
            _systemEvents.tryEmit("Bluetooth device address unavailable.")
            return
        }

        // One-tap auto-pair for newly discovered HC-05/HC-06/ESP32 modules
        val bonded = runCatching { remote.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(deviceUi.isBonded)
        if (!bonded) {
            pendingAutoConnectAddress = deviceUi.address
            _connectingAddress.value = deviceUi.address
            _connectionStatus.value = ConnectionStatus.CONNECTING
            _connectionStage.value = "Pairing with ${deviceUi.name} (PIN: 1234 / 0000)…"
            _systemEvents.tryEmit("Pairing with ${deviceUi.name}…")
            val started = runCatching { remote.createBond() }.getOrDefault(false)
            if (!started) {
                pendingAutoConnectAddress = null
                _connectingAddress.value = null
                _connectionStage.value = null
                _connectionStatus.value = ConnectionStatus.DISCONNECTED
                _systemEvents.tryEmit("Tap BT SETTINGS to pair ${deviceUi.name} manually.")
            }
            return
        }

        connectJob?.cancel()
        disconnect(silent = true, sendStopToken = null)

        _connectionStatus.value = ConnectionStatus.CONNECTING
        _connectingAddress.value = deviceUi.address
        _connectedName.value = deviceUi.name
        _connectedAddress.value = deviceUi.address
        _connectionStage.value = if (isRetry) "Re-establishing RFCOMM (${retryCount}/$MAX_AUTO_RETRIES)…" else "Opening secure SPP channel…"
        _systemEvents.tryEmit(if (isRetry) "Reconnecting to ${deviceUi.name}…" else "Connecting to ${deviceUi.name}…")

        connectJob = scope.launch {
            try {
                runCatching { bluetoothAdapter?.cancelDiscovery() }
                val newSocket = withTimeout(CONNECT_TIMEOUT_MS) {
                    openRfcommSocketWithFallback(remote)
                }

                _connectionStage.value = "Handshaking serial stream…"
                socket = newSocket
                outputStream = newSocket.outputStream
                inputStream = newSocket.inputStream
                _connectedSinceMs.value = System.currentTimeMillis()
                _connectingAddress.value = null
                _connectionStage.value = "Live SPP serial link"
                _connectionStatus.value = ConnectionStatus.CONNECTED
                retryCount = 0
                _connectedEvent.emit(deviceUi)
                _systemEvents.emit("Linked to ${deviceUi.name}")
                startReaderLoop()
            } catch (ex: Exception) {
                cleanupSocket()
                _connectingAddress.value = null
                _connectedSinceMs.value = null
                _connectionStage.value = null
                _connectionStatus.value = ConnectionStatus.DISCONNECTED
                _connectedName.value = null
                _connectedAddress.value = null
                val msg = when {
                    ex.message?.contains("Timed out", ignoreCase = true) == true -> "Timed out — verify car battery & fast-blinking LED."
                    ex.message?.contains("read failed", ignoreCase = true) == true -> "Module refused SPP link — re-pair in BT SETTINGS."
                    else -> "Link failed: ${ex.message ?: "Device unreachable"}"
                }
                _systemEvents.emit(msg)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun openRfcommSocketWithFallback(remote: BluetoothDevice): BluetoothSocket =
        withContext(Dispatchers.IO) {
            // Strategy 1: Secure SPP UUID
            runCatching {
                _connectionStage.value = "Trying secure RFCOMM…"
                val s = remote.createRfcommSocketToServiceRecord(SPP_UUID)
                s.connect()
                return@withContext s
            }

            // Strategy 2: Insecure SPP UUID (fixes HC-05/06 on Android 12–15)
            runCatching {
                _connectionStage.value = "Trying insecure SPP mode…"
                val s = remote.createInsecureRfcommSocketToServiceRecord(SPP_UUID)
                s.connect()
                return@withContext s
            }

            // Strategy 3: Reflection RFCOMM channel 1 fallback
            _connectionStage.value = "Trying direct RFCOMM ch.1…"
            val method = remote.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
            val fallbackSocket = method.invoke(remote, 1) as BluetoothSocket
            try {
                fallbackSocket.connect()
                fallbackSocket
            } catch (ex: Exception) {
                runCatching { fallbackSocket.close() }
                throw ex
            }
        }

    fun send(payload: String) {
        val stream = outputStream ?: return
        scope.launch {
            writeMutex.withLock {
                try {
                    withContext(Dispatchers.IO) {
                        stream.write(payload.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    }
                } catch (_: IOException) {
                    handleUnexpectedDrop()
                }
            }
        }
    }

    fun disconnect(
        reason: String = "Disconnected",
        silent: Boolean = false,
        sendStopToken: String? = "S",
    ) {
        userRequestedDisconnect = true
        connectJob?.cancel()
        connectJob = null
        readerJob?.cancel()
        readerJob = null

        // Safety failsafe: flush a STOP packet before closing socket so RC car halts immediately
        val stream = outputStream
        if (sendStopToken != null && stream != null) {
            runCatching {
                stream.write(sendStopToken.toByteArray(Charsets.UTF_8))
                stream.flush()
            }
        }

        cleanupSocket()
        _connectingAddress.value = null
        _connectedSinceMs.value = null
        _connectionStage.value = null
        _connectionStatus.value = ConnectionStatus.DISCONNECTED
        _connectedName.value = null
        _connectedAddress.value = null
        if (!silent) {
            _systemEvents.tryEmit(reason)
        }
    }

    private fun handleUnexpectedDrop() {
        val prev = lastAttemptedDevice
        val wasConnected = _connectionStatus.value == ConnectionStatus.CONNECTED
        readerJob?.cancel()
        readerJob = null
        cleanupSocket()
        _connectedSinceMs.value = null
        _connectionStatus.value = ConnectionStatus.DISCONNECTED

        if (wasConnected && !userRequestedDisconnect && prev != null && retryCount < MAX_AUTO_RETRIES && isBluetoothEnabled()) {
            retryCount++
            scope.launch {
                _connectionStage.value = "Signal lost — auto-retrying ($retryCount/$MAX_AUTO_RETRIES)…"
                delay(1200L * retryCount)
                if (!userRequestedDisconnect && _connectionStatus.value == ConnectionStatus.DISCONNECTED) {
                    connectTo(prev, isRetry = true)
                }
            }
        } else {
            _connectingAddress.value = null
            _connectionStage.value = null
            _connectedName.value = null
            _connectedAddress.value = null
            _systemEvents.tryEmit("Link lost — move closer and tap Reconnect")
        }
    }

    private fun startReaderLoop() {
        readerJob?.cancel()
        readerJob = scope.launch {
            val stream = inputStream ?: return@launch
            val buffer = ByteArray(256)
            val lineBuilder = StringBuilder()
            try {
                while (isActive) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    val chunk = String(buffer, 0, read, Charsets.UTF_8)
                    for (ch in chunk) {
                        if (ch == '\n' || ch == '\r') {
                            if (lineBuilder.isNotEmpty()) {
                                _rxMessages.emit(lineBuilder.toString())
                                lineBuilder.clear()
                            }
                        } else {
                            lineBuilder.append(ch)
                        }
                    }
                    if (lineBuilder.length >= 64) {
                        _rxMessages.emit(lineBuilder.toString())
                        lineBuilder.clear()
                    }
                }
            } catch (_: IOException) {
                // Socket closed
            } finally {
                if (_connectionStatus.value == ConnectionStatus.CONNECTED && !userRequestedDisconnect) {
                    handleUnexpectedDrop()
                }
            }
        }
    }

    private fun cleanupSocket() {
        runCatching { inputStream?.close() }
        runCatching { outputStream?.close() }
        runCatching { socket?.close() }
        inputStream = null
        outputStream = null
        socket = null
    }

    private fun registerReceiverSafely() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        runCatching {
            ContextCompat.registerReceiver(
                context,
                discoveryReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )
            receiverRegistered = true
        }
    }

    fun release() {
        stopScan()
        disconnect(silent = true, sendStopToken = "S")
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(discoveryReceiver) }
            receiverRegistered = false
        }
    }
}
