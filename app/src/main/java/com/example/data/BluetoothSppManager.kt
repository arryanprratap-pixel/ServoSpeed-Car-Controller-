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
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Manages Bluetooth Classic SPP (RFCOMM) connections used by HC-05, HC-06,
 * and ESP32 Bluetooth Serial RC cars.
 */
class BluetoothSppManager(private val context: Context) {

    companion object {
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val bluetoothAdapter: BluetoothAdapter? = runCatching {
        val manager = context.getSystemService(BluetoothManager::class.java)
        manager?.adapter
    }.getOrNull()

    private var socket: BluetoothSocket? = null
    private var outputStream: OutputStream? = null
    private var inputStream: InputStream? = null
    private var readerJob: Job? = null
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

    private val _rxMessages = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val rxMessages: SharedFlow<String> = _rxMessages.asSharedFlow()

    private val _systemEvents = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val systemEvents: SharedFlow<String> = _systemEvents.asSharedFlow()

    private val discoveryReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                        }
                    if (device != null && hasRequiredPermissions()) {
                        val ui = BluetoothDeviceUi(
                            name = device.name ?: "Unnamed Device",
                            address = device.address,
                            isBonded = device.bondState == BluetoothDevice.BOND_BONDED,
                        )
                        val existing = _discoveredDevices.value
                        if (existing.none { it.address == ui.address }) {
                            _discoveredDevices.value = existing + ui
                        }
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _isScanning.value = false
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    if (state == BluetoothAdapter.STATE_OFF) {
                        disconnect("Bluetooth turned off")
                    }
                }
            }
        }
    }

    init {
        registerReceiverSafely()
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

    fun hasRequiredPermissions(): Boolean {
        val perms = requiredRuntimePermissions()
        return perms.all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshPairedDevices() {
        if (!hasRequiredPermissions() || !isBluetoothEnabled()) {
            _pairedDevices.value = emptyList()
            return
        }
        val list = runCatching {
            bluetoothAdapter?.bondedDevices
                ?.map {
                    BluetoothDeviceUi(
                        name = it.name ?: "RC Module",
                        address = it.address,
                        isBonded = true,
                    )
                }
                ?.sortedBy { it.name.lowercase() }
                .orEmpty()
        }.getOrDefault(emptyList())
        _pairedDevices.value = list
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        if (!hasRequiredPermissions() || !isBluetoothEnabled()) {
            _systemEvents.tryEmit("Enable Bluetooth and grant permissions to scan.")
            return
        }
        _discoveredDevices.value = emptyList()
        runCatching {
            bluetoothAdapter?.cancelDiscovery()
            val started = bluetoothAdapter?.startDiscovery() == true
            _isScanning.value = started
            if (started) {
                _systemEvents.tryEmit("Scanning for nearby HC-05 / ESP32 devices…")
            } else {
                _systemEvents.tryEmit("Unable to start Bluetooth scan.")
            }
        }.onFailure {
            _isScanning.value = false
            _systemEvents.tryEmit("Scan error: ${it.message ?: "unknown"}")
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        if (!hasRequiredPermissions()) return
        runCatching { bluetoothAdapter?.cancelDiscovery() }
        _isScanning.value = false
    }

    @SuppressLint("MissingPermission")
    fun connectTo(deviceUi: BluetoothDeviceUi) {
        if (!hasRequiredPermissions() || !isBluetoothEnabled()) {
            _systemEvents.tryEmit("Bluetooth is unavailable or permission denied.")
            return
        }
        stopScan()
        disconnect(silent = true)

        _connectionStatus.value = ConnectionStatus.CONNECTING
        _connectedName.value = deviceUi.name
        _connectedAddress.value = deviceUi.address
        _systemEvents.tryEmit("Connecting to ${deviceUi.name}…")

        scope.launch {
            try {
                val remote = bluetoothAdapter?.getRemoteDevice(deviceUi.address)
                    ?: throw IOException("Bluetooth adapter missing")
                val newSocket = remote.createRfcommSocketToServiceRecord(SPP_UUID)
                bluetoothAdapter.cancelDiscovery()
                newSocket.connect()
                socket = newSocket
                outputStream = newSocket.outputStream
                inputStream = newSocket.inputStream
                _connectionStatus.value = ConnectionStatus.CONNECTED
                _systemEvents.emit("Connected to ${deviceUi.name} (${deviceUi.address})")
                startReaderLoop()
            } catch (ex: Exception) {
                cleanupSocket()
                _connectionStatus.value = ConnectionStatus.DISCONNECTED
                _connectedName.value = null
                _connectedAddress.value = null
                _systemEvents.emit("Connection failed: ${ex.message ?: "Device unreachable"}")
            }
        }
    }

    fun send(payload: String) {
        val stream = outputStream ?: return
        scope.launch {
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

    fun disconnect(reason: String = "Disconnected", silent: Boolean = false) {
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
