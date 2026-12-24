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
 * Production-grade Bluetooth Classic SPP (RFCOMM) manager for HC-05, HC-06,
 * and ESP32 Bluetooth Serial RC cars.
 *
 * Features:
 * - Secure -> Insecure -> Channel-1 RFCOMM fallback for broad HC-05/06 compatibility
 * - Thread-safe Mutex-serialized writes so PWM speed packets never interleave
 * - Live adapter state, discovery, and bond-state tracking
 * - Connection timeout guard
 */
class BluetoothSppManager(private val context: Context) {

    companion object {
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val CONNECT_TIMEOUT_MS = 9000L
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

    private val _connectionStatus = MutableStateFlow(ConnectionStatus.DISCONNECTED)
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    private val _connectedName = MutableStateFlow<String?>(null)
    val connectedName: StateFlow<String?> = _connectedName.asStateFlow()

    private val _connectedAddress = MutableStateFlow<String?>(null)
    val connectedAddress: StateFlow<String?> = _connectedAddress.asStateFlow()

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

    private val discoveryReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? = extractDevice(intent)
                    if (device != null && hasConnectPermissions()) {
                        val name = runCatching { device.name }.getOrNull()
                        val bonded = runCatching { device.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false)
                        val ui = BluetoothDeviceUi(
                            name = name?.takeIf { it.isNotBlank() } ?: "RC Module (${device.address.takeLast(5)})",
                            address = device.address,
                            isBonded = bonded,
                        )
                        val existing = _discoveredDevices.value
                        if (existing.none { it.address == ui.address }) {
                            _discoveredDevices.value = existing + ui
                        }
                    }
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val device = extractDevice(intent)
                    val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)
                    if (bondState == BluetoothDevice.BOND_BONDED && device != null) {
                        refreshPairedDevices()
                        val name = runCatching { device.name }.getOrNull() ?: device.address
                        _systemEvents.tryEmit("Paired with $name")
                        // Automatically remove from nearby list now that it is paired
                        _discoveredDevices.value = _discoveredDevices.value.filterNot { it.address == device.address }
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
                            disconnect("Bluetooth turned off")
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

    /**
     * Permissions needed to connect & scan on Android 12+ (API 31+).
     * Empty on Android 7–11 where install-time Bluetooth permissions apply.
     */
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

    /**
     * Legacy location permission needed strictly for device discovery on Android 7–11.
     */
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
                    BluetoothDeviceUi(
                        name = devName?.takeIf { n -> n.isNotBlank() } ?: "RC Module (${it.address.takeLast(5)})",
                        address = it.address,
                        isBonded = true,
                    )
                }
                ?.sortedWith(
                    compareByDescending<BluetoothDeviceUi> {
                        val lower = it.name.lowercase()
                        lower.contains("hc-") || lower.contains("esp") || lower.contains("car") || lower.contains("rc") || lower.contains("bot")
                    }.thenBy { it.name.lowercase() },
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
                _systemEvents.tryEmit("Scanning for nearby HC-05 / HC-06 / ESP32…")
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

    @SuppressLint("MissingPermission")
    fun connectTo(deviceUi: BluetoothDeviceUi) {
        if (!isBluetoothEnabled()) {
            _systemEvents.tryEmit("Enable Bluetooth to connect.")
            return
        }
        if (!hasConnectPermissions()) {
            _systemEvents.tryEmit("Bluetooth permission required.")
            return
        }
        stopScan()
        connectJob?.cancel()
        disconnect(silent = true)

        _connectionStatus.value = ConnectionStatus.CONNECTING
        _connectedName.value = deviceUi.name
        _connectedAddress.value = deviceUi.address
        _systemEvents.tryEmit("Connecting to ${deviceUi.name}…")

        connectJob = scope.launch {
            try {
                val remote = bluetoothAdapter?.getRemoteDevice(deviceUi.address)
                    ?: throw IOException("Bluetooth adapter missing")

                runCatching { bluetoothAdapter.cancelDiscovery() }

                val newSocket = withTimeout(CONNECT_TIMEOUT_MS) {
                    openRfcommSocketWithFallback(remote)
                }

                socket = newSocket
                outputStream = newSocket.outputStream
                inputStream = newSocket.inputStream
                _connectionStatus.value = ConnectionStatus.CONNECTED
                _connectedEvent.emit(deviceUi)
                _systemEvents.emit("Connected to ${deviceUi.name}")
                startReaderLoop()
            } catch (ex: Exception) {
                cleanupSocket()
                _connectionStatus.value = ConnectionStatus.DISCONNECTED
                _connectedName.value = null
                _connectedAddress.value = null
                val msg = when {
                    ex.message?.contains("Timed out", ignoreCase = true) == true -> "Connection timed out — is the RC car powered on?"
                    ex.message?.contains("read failed", ignoreCase = true) == true -> "Module refused SPP link — pair it in Bluetooth settings first."
                    else -> "Connection failed: ${ex.message ?: "Device unreachable"}"
                }
                _systemEvents.emit(msg)
            }
        }
    }

    /**
     * Attempts standard secure SPP first, then insecure SPP, then direct RFCOMM channel 1
     * for maximum compatibility with HC-05 / HC-06 / JDY-31 / ESP32 Classic modules.
     */
    @SuppressLint("MissingPermission")
    private suspend fun openRfcommSocketWithFallback(remote: BluetoothDevice): BluetoothSocket =
        withContext(Dispatchers.IO) {
            // Strategy 1: Secure SPP UUID
            runCatching {
                val s = remote.createRfcommSocketToServiceRecord(SPP_UUID)
                s.connect()
                return@withContext s
            }.onFailure {
                // ignore and try next strategy
            }

            // Strategy 2: Insecure SPP UUID (common fix for HC-05/06 on Android 12–15)
            runCatching {
                val s = remote.createInsecureRfcommSocketToServiceRecord(SPP_UUID)
                s.connect()
                return@withContext s
            }.onFailure {
                // ignore and try channel 1
            }

            // Strategy 3: Reflection RFCOMM channel 1 fallback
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
                    disconnect("Link lost while transmitting")
                }
            }
        }
    }

    fun disconnect(reason: String = "Disconnected", silent: Boolean = false) {
        connectJob?.cancel()
        connectJob = null
        readerJob?.cancel()
        readerJob = null
        cleanupSocket()
        _connectionStatus.value = ConnectionStatus.DISCONNECTED
        _connectedName.value = null
        _connectedAddress.value = null
        if (!silent) {
            _systemEvents.tryEmit(reason)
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
                if (_connectionStatus.value == ConnectionStatus.CONNECTED) {
                    disconnect("Remote device disconnected")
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
        disconnect(silent = true)
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(discoveryReceiver) }
            receiverRegistered = false
        }
    }
}
