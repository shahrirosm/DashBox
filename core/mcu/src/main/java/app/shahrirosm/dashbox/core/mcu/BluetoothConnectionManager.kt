package app.shahrirosm.dashbox.core.mcu

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import app.shahrirosm.dashbox.core.model.BluetoothBridge
import app.shahrirosm.dashbox.core.model.BtConnectionState
import app.shahrirosm.dashbox.core.model.BtDeviceInfo
import app.shahrirosm.dashbox.core.model.BtMode
import app.shahrirosm.dashbox.core.model.McuProfile
import app.shahrirosm.dashbox.core.model.MediaCommand
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Full In-App Bluetooth Connection Manager:
 * - Toggle Bluetooth ON/OFF (natively on API 24–32)
 * - Scan/discover nearby Bluetooth devices in-app
 * - Pair (createBond), Unpair (removeBond), Connect & Disconnect A2DP devices in-app
 * - Full Mock Simulator mode for testing the entire flow on an emulator
 * - Graceful MCU fallback when Allwinner T3 P1 hides BT behind proprietary UART firmware
 */
class BluetoothConnectionManager(
    private val context: Context,
    private val profileProvider: () -> McuProfile,
    private val isMockEnabled: () -> Boolean,
    private val dispatchToMock: (MediaCommand) -> Boolean,
    private val dispatchToMediaSession: (MediaCommand) -> Boolean,
    private val dispatchToTopwayTwUtil: (MediaCommand) -> Boolean = { false }
) : BluetoothBridge {

    private val appContext = context.applicationContext
    private val _connectionState = MutableStateFlow(BtConnectionState())
    override val connectionState: StateFlow<BtConnectionState> = _connectionState.asStateFlow()

    private val discoveredMap = LinkedHashMap<String, BtDeviceInfo>()
    private var receiverRegistered = false

    // Mock state for emulator testing
    private var mockAdapterEnabled = true
    private var mockPaired = mutableListOf(
        BtDeviceInfo("Pixel 9 Pro (A2DP)", "AA:BB:CC:DD:EE:01", isConnected = true),
        BtDeviceInfo("Passenger iPhone", "AA:BB:CC:DD:EE:02", isConnected = false)
    )
    private var mockNearby = mutableListOf(
        BtDeviceInfo("Galaxy S25", "AA:BB:CC:DD:EE:03", isConnected = false),
        BtDeviceInfo("OBD-II ELM327", "AA:BB:CC:DD:EE:04", isConnected = false)
    )

    private val btReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    if (device != null && hasConnectPermission()) {
                        val addr = device.address ?: return
                        val name = device.name?.takeIf { it.isNotBlank() } ?: return
                        val alreadyPaired = _connectionState.value.pairedDevices.any { it.address == addr }
                        if (!alreadyPaired) {
                            discoveredMap[addr] = BtDeviceInfo(name = name, address = addr, isConnected = false)
                            _connectionState.value = _connectionState.value.copy(
                                discoveredDevices = discoveredMap.values.toList()
                            )
                        }
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _connectionState.value = _connectionState.value.copy(
                        isScanning = false,
                        statusDetail = if (discoveredMap.isEmpty()) "Scan finished — no new devices" else "Found ${discoveredMap.size} device(s)"
                    )
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED,
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    refreshState()
                }
            }
        }
    }

    init {
        refreshState()
    }

    @SuppressLint("MissingPermission")
    override fun refreshState() {
        val profile = profileProvider()

        if (isMockEnabled()) {
            val active = if (mockAdapterEnabled) mockPaired.firstOrNull { it.isConnected } else null
            _connectionState.value = BtConnectionState(
                mode = BtMode.MOCK,
                isConnected = active != null,
                isAdapterAvailable = true,
                isAdapterEnabled = mockAdapterEnabled,
                isScanning = false,
                deviceName = active?.name ?: if (mockAdapterEnabled) "Not Connected" else "Bluetooth Off",
                deviceAddress = active?.address,
                stockBtPackage = profile.stockBtPackage,
                pairedDevices = if (mockAdapterEnabled) mockPaired.toList() else emptyList(),
                discoveredDevices = if (mockAdapterEnabled) discoveredMap.values.toList() else emptyList(),
                statusDetail = when {
                    !mockAdapterEnabled -> "Bluetooth Off (Mock)"
                    active != null -> "Connected to ${active.name}"
                    else -> "Ready — tap a paired device or Scan"
                }
            )
            return
        }

        val adapter = getAdapter()
        if (adapter == null) {
            setMcuFallbackState(profile, adapterAvailable = false, adapterEnabled = false, detail = "No Android BT adapter — MCU BT Mode")
            return
        }

        if (!hasConnectPermission()) {
            setMcuFallbackState(profile, adapterAvailable = true, adapterEnabled = false, detail = "Bluetooth permission required")
            return
        }

        val isEnabled = try {
            adapter.isEnabled
        } catch (_: SecurityException) {
            false
        }

        if (!isEnabled) {
            _connectionState.value = BtConnectionState(
                mode = BtMode.STANDARD_ANDROID,
                isConnected = false,
                isAdapterAvailable = true,
                isAdapterEnabled = false,
                isScanning = false,
                stockBtPackage = profile.stockBtPackage,
                pairedDevices = emptyList(),
                discoveredDevices = emptyList(),
                statusDetail = "Bluetooth is OFF — toggle ON above"
            )
            return
        }

        val bonded = try {
            adapter.bondedDevices.orEmpty()
        } catch (_: SecurityException) {
            emptySet()
        }

        val a2dpState = try {
            adapter.getProfileConnectionState(BluetoothProfile.A2DP)
        } catch (_: Exception) {
            BluetoothProfile.STATE_DISCONNECTED
        }
        val isConnected = a2dpState == BluetoothProfile.STATE_CONNECTED
        val devices = bonded.mapIndexed { idx, device ->
            BtDeviceInfo(
                name = device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth Device",
                address = device.address,
                isConnected = isConnected && idx == 0
            )
        }
        val primaryDevice = devices.firstOrNull()

        _connectionState.value = BtConnectionState(
            mode = if (devices.isEmpty() && !profile.stockBtPackage.isNullOrBlank()) BtMode.MCU_FALLBACK else BtMode.STANDARD_ANDROID,
            isConnected = isConnected,
            isAdapterAvailable = true,
            isAdapterEnabled = true,
            isScanning = try { adapter.isDiscovering } catch (_: Exception) { false },
            deviceName = primaryDevice?.name ?: "No Device",
            deviceAddress = primaryDevice?.address,
            stockBtPackage = profile.stockBtPackage,
            pairedDevices = devices,
            discoveredDevices = discoveredMap.values.toList(),
            statusDetail = when {
                isConnected -> "A2DP Connected (${devices.size} paired)"
                devices.isNotEmpty() -> "${devices.size} paired — tap Connect"
                else -> "No paired devices — tap Scan Nearby"
            }
        )
    }

    @SuppressLint("MissingPermission")
    override fun setBluetoothEnabled(enable: Boolean): Boolean {
        if (isMockEnabled()) {
            mockAdapterEnabled = enable
            if (!enable) discoveredMap.clear()
            refreshState()
            return true
        }

        val adapter = getAdapter() ?: return false
        if (!hasConnectPermission()) return false
        ensureReceiverRegistered()

        // Direct enable/disable works natively on API 24–32 (including all Allwinner T3 P1 head units)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            @Suppress("DEPRECATION")
            val ok = if (enable) adapter.enable() else adapter.disable()
            _connectionState.value = _connectionState.value.copy(
                statusDetail = if (enable) "Turning Bluetooth ON..." else "Turning Bluetooth OFF..."
            )
            return ok
        }
        // Android 13+ restricts silent toggling; prompt system request or settings
        return openAndroidBluetoothSettings()
    }

    @SuppressLint("MissingPermission")
    override fun startDiscovery(): Boolean {
        if (isMockEnabled()) {
            if (!mockAdapterEnabled) return false
            discoveredMap.clear()
            mockNearby.forEach { discoveredMap[it.address] = it }
            _connectionState.value = _connectionState.value.copy(
                isScanning = false,
                discoveredDevices = discoveredMap.values.toList(),
                statusDetail = "Found ${discoveredMap.size} nearby device(s)"
            )
            return true
        }

        val adapter = getAdapter() ?: return false
        if (!hasScanPermission() || !hasConnectPermission()) return false
        if (!adapter.isEnabled) return false

        ensureReceiverRegistered()
        discoveredMap.clear()
        if (adapter.isDiscovering) adapter.cancelDiscovery()

        val started = try {
            adapter.startDiscovery()
        } catch (_: SecurityException) {
            false
        }
        _connectionState.value = _connectionState.value.copy(
            isScanning = started,
            discoveredDevices = emptyList(),
            statusDetail = if (started) "Scanning for nearby Bluetooth devices..." else "Unable to start scan"
        )
        return started
    }

    @SuppressLint("MissingPermission")
    override fun stopDiscovery() {
        if (isMockEnabled()) {
            _connectionState.value = _connectionState.value.copy(isScanning = false)
            return
        }
        val adapter = getAdapter() ?: return
        if (hasScanPermission()) {
            try {
                if (adapter.isDiscovering) adapter.cancelDiscovery()
            } catch (_: SecurityException) {
            }
        }
        _connectionState.value = _connectionState.value.copy(isScanning = false)
    }

    @SuppressLint("MissingPermission")
    override fun pairDevice(address: String): Boolean {
        if (isMockEnabled()) {
            val found = mockNearby.firstOrNull { it.address == address } ?: return false
            mockNearby.remove(found)
            discoveredMap.remove(address)
            mockPaired.add(0, found.copy(isConnected = false))
            refreshState()
            return true
        }

        val adapter = getAdapter() ?: return false
        if (!hasConnectPermission()) return false
        ensureReceiverRegistered()
        stopDiscovery()

        return try {
            val device = adapter.getRemoteDevice(address)
            val started = device.createBond()
            _connectionState.value = _connectionState.value.copy(
                statusDetail = if (started) "Pairing with ${device.name ?: address}..." else "Pairing failed"
            )
            started
        } catch (_: Exception) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    override fun unpairDevice(address: String): Boolean {
        if (isMockEnabled()) {
            val removed = mockPaired.firstOrNull { it.address == address } ?: return false
            mockPaired.remove(removed)
            mockNearby.add(removed.copy(isConnected = false))
            refreshState()
            return true
        }

        val adapter = getAdapter() ?: return false
        if (!hasConnectPermission()) return false
        ensureReceiverRegistered()

        return try {
            val device = adapter.getRemoteDevice(address)
            val removeBond = device.javaClass.getMethod("removeBond")
            val ok = (removeBond.invoke(device) as? Boolean) ?: true
            refreshState()
            ok
        } catch (_: Exception) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    override fun connectDevice(address: String): Boolean {
        if (isMockEnabled()) {
            mockPaired = mockPaired.map { it.copy(isConnected = it.address == address) }.toMutableList()
            refreshState()
            return true
        }

        return invokeA2dpProxyMethod(address, "connect")
    }

    @SuppressLint("MissingPermission")
    override fun disconnectDevice(address: String): Boolean {
        if (isMockEnabled()) {
            mockPaired = mockPaired.map {
                if (it.address == address) it.copy(isConnected = false) else it
            }.toMutableList()
            refreshState()
            return true
        }

        return invokeA2dpProxyMethod(address, "disconnect")
    }

    override fun sendMediaCommand(command: MediaCommand): Boolean {
        if (isMockEnabled() && dispatchToMock(command)) return true
        if (dispatchToMediaSession(command)) return true
        if (dispatchToTopwayTwUtil(command)) return true

        val profile = profileProvider()
        val customAction = when (command) {
            MediaCommand.PLAY_PAUSE -> profile.commandPlayPauseAction
            MediaCommand.NEXT -> profile.commandNextAction
            MediaCommand.PREVIOUS -> profile.commandPrevAction
        }
        if (!customAction.isNullOrBlank()) {
            appContext.sendBroadcast(Intent(customAction))
            return true
        }

        // Topway (com.tw.*) global media control broadcast
        val topwayType = when (command) {
            MediaCommand.PLAY_PAUSE -> "pp"
            MediaCommand.NEXT -> "next"
            MediaCommand.PREVIOUS -> "prev"
        }
        try {
            appContext.sendBroadcast(
                Intent("com.unisound.unicar.broadcast.action").apply {
                    putExtra("type", topwayType)
                }
            )
        } catch (_: Exception) {
        }

        return dispatchSystemMediaKey(command)
    }

    override fun openAndroidBluetoothSettings(): Boolean {
        return try {
            val settingsIntent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(settingsIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    override fun openStockBtApp(): Boolean {
        val pkg = profileProvider().stockBtPackage
        if (!pkg.isNullOrBlank()) {
            val launchIntent = appContext.packageManager.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(launchIntent)
                return true
            }
        }
        return openAndroidBluetoothSettings()
    }

    @SuppressLint("MissingPermission")
    private fun invokeA2dpProxyMethod(address: String, methodName: String): Boolean {
        val adapter = getAdapter() ?: return false
        if (!hasConnectPermission()) return false
        val target = try {
            adapter.getRemoteDevice(address)
        } catch (_: Exception) {
            return false
        }

        return try {
            adapter.getProfileProxy(appContext, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    try {
                        val method = proxy.javaClass.getMethod(methodName, BluetoothDevice::class.java)
                        method.invoke(proxy, target)
                    } catch (_: Exception) {
                    } finally {
                        adapter.closeProfileProxy(profile, proxy)
                        refreshState()
                    }
                }

                override fun onServiceDisconnected(profile: Int) = Unit
            }, BluetoothProfile.A2DP)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun ensureReceiverRegistered() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(btReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            appContext.registerReceiver(btReceiver, filter)
        }
        receiverRegistered = true
    }

    private fun getAdapter(): BluetoothAdapter? {
        val btManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return btManager?.adapter
    }

    private fun setMcuFallbackState(
        profile: McuProfile,
        adapterAvailable: Boolean,
        adapterEnabled: Boolean,
        detail: String
    ) {
        _connectionState.value = BtConnectionState(
            mode = BtMode.MCU_FALLBACK,
            isConnected = false,
            isAdapterAvailable = adapterAvailable,
            isAdapterEnabled = adapterEnabled,
            isScanning = false,
            deviceName = profile.displayName,
            stockBtPackage = profile.stockBtPackage,
            pairedDevices = emptyList(),
            discoveredDevices = emptyList(),
            statusDetail = detail
        )
    }

    private fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun dispatchSystemMediaKey(command: MediaCommand): Boolean {
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return false
        val keyCode = when (command) {
            MediaCommand.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            MediaCommand.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            MediaCommand.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        val eventTime = SystemClock.uptimeMillis()
        audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0))
        return true
    }
}
