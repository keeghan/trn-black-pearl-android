package com.example.trnblackpearl.data.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.trnblackpearl.data.protocol.BlackPearlProtocol
import com.example.trnblackpearl.domain.model.ConnectionState
import com.example.trnblackpearl.domain.model.HardwareInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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

class AndroidUsbBlackPearlTransport(
    context: Context
) : BlackPearlTransport {

    private val appContext = context.applicationContext
    private val usbManager = appContext.getSystemService(Context.USB_SERVICE) as UsbManager
    private val permissionAction = "${appContext.packageName}.USB_PERMISSION"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()
    private val connectionLock = Any()

    private var activeDevice: UsbDevice? = null
    private var activeConnection: UsbDeviceConnection? = null
    private var activeInterface: UsbInterface? = null
    private var inEndpoint: UsbEndpoint? = null
    private var outEndpoint: UsbEndpoint? = null
    private var readerJob: Job? = null
    private var receiversRegistered = false

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _hardwareInfo = MutableStateFlow<HardwareInfo?>(null)
    override val hardwareInfo: StateFlow<HardwareInfo?> = _hardwareInfo.asStateFlow()

    private val _incomingPackets = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)
    override val incomingPackets: SharedFlow<ByteArray> = _incomingPackets.asSharedFlow()

    private val permissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != permissionAction) return
            val device = intent.usbDeviceExtra()
                ?: findTargetDevice()
                ?: run {
                    _connectionState.value = ConnectionState.Disconnected
                    return
                }
            if (!isTargetDevice(device)) return

            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            if (granted) {
                openDevice(device)
            } else {
                _connectionState.value = ConnectionState.Error("USB permission denied")
            }
        }
    }

    private val usbLifecycleReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val device = intent.usbDeviceExtra() ?: return
            if (!isTargetDevice(device)) return

            when (intent.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> scanAndConnect()
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val currentId = synchronized(connectionLock) { activeDevice?.deviceId }
                    if (currentId == null || currentId == device.deviceId) {
                        disconnect()
                    }
                }
            }
        }
    }

    init {
        registerReceivers()
    }

    private fun registerReceivers() {
        if (receiversRegistered) return
        ContextCompat.registerReceiver(
            appContext,
            permissionReceiver,
            IntentFilter(permissionAction),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        ContextCompat.registerReceiver(
            appContext,
            usbLifecycleReceiver,
            IntentFilter().apply {
                addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
                addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            },
            ContextCompat.RECEIVER_EXPORTED
        )
        receiversRegistered = true
    }

    override fun scanAndConnect() {
        val device = findTargetDevice()
        if (device == null) {
            if (_connectionState.value !is ConnectionState.Disconnected) {
                disconnect()
            } else {
                _hardwareInfo.value = null
            }
            return
        }

        val alreadyOpen = synchronized(connectionLock) {
            activeConnection != null && activeDevice?.deviceId == device.deviceId
        }
        if (alreadyOpen && _connectionState.value is ConnectionState.Connected) {
            return
        }

        if (usbManager.hasPermission(device)) {
            openDevice(device)
        } else {
            val displayName = runCatching { device.productName }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: "TRN Black Pearl"
            _connectionState.value = ConnectionState.PermissionRequired(displayName)
        }
    }

    override fun requestPermission() {
        val device = findTargetDevice() ?: run {
            _connectionState.value = ConnectionState.Disconnected
            return
        }
        if (usbManager.hasPermission(device)) {
            openDevice(device)
            return
        }

        val explicitIntent = Intent(permissionAction).apply {
            setPackage(appContext.packageName)
        }
        val mutableFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            0,
            explicitIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or mutableFlag
        )
        usbManager.requestPermission(device, pendingIntent)
    }

    private fun openDevice(device: UsbDevice) {
        disconnectInternal(emitDisconnected = false)
        _connectionState.value = ConnectionState.Connecting

        val candidate = selectHidInterface(device)
        if (candidate == null) {
            _connectionState.value = ConnectionState.Error(
                "No compatible HID control interface found on TRN Black Pearl"
            )
            return
        }

        val connection = usbManager.openDevice(device)
        if (connection == null) {
            _connectionState.value = ConnectionState.Error("Failed to open USB device")
            return
        }

        // Claim ONLY the HID control interface so USB Audio playback remains uninterrupted.
        if (!connection.claimInterface(candidate.usbInterface, true)) {
            runCatching { connection.close() }
            _connectionState.value = ConnectionState.Error("Failed to claim USB HID interface")
            return
        }

        val manufacturer = runCatching { device.manufacturerName }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: "TRN"
        val product = runCatching { device.productName }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: "Black Pearl(TE-C)"
        val serial = runCatching { device.serialNumber ?: connection.serial }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: "Unknown"

        synchronized(connectionLock) {
            activeDevice = device
            activeConnection = connection
            activeInterface = candidate.usbInterface
            inEndpoint = candidate.inEndpoint
            outEndpoint = candidate.outEndpoint
        }

        _hardwareInfo.value = HardwareInfo(
            manufacturer = manufacturer,
            product = product,
            firmware = "Loading...",
            serialNumber = serial
        )
        _connectionState.value = ConnectionState.Connected
        startReaderLoop(connection, candidate.inEndpoint)
    }

    private fun startReaderLoop(connection: UsbDeviceConnection, endpoint: UsbEndpoint) {
        readerJob?.cancel()
        val bufferSize = endpoint.maxPacketSize.coerceAtLeast(BlackPearlProtocol.PACKET_SIZE)
        readerJob = scope.launch {
            val readBuf = ByteArray(bufferSize)
            var consecutiveErrors = 0
            while (isActive) {
                val stillCurrent = synchronized(connectionLock) { activeConnection === connection }
                if (!stillCurrent) break

                val bytesRead = runCatching {
                    connection.bulkTransfer(endpoint, readBuf, bufferSize, READ_TIMEOUT_MS)
                }.getOrElse {
                    consecutiveErrors++
                    if (consecutiveErrors >= MAX_CONSECUTIVE_READ_ERRORS) {
                        disconnect()
                        break
                    }
                    delay(20)
                    continue
                }

                if (bytesRead > 0) {
                    consecutiveErrors = 0
                    if ((readBuf[0].toInt() and 0xFF) == (BlackPearlProtocol.REPORT_ID.toInt() and 0xFF)) {
                        val packet = ByteArray(maxOf(bytesRead, BlackPearlProtocol.PACKET_SIZE))
                        readBuf.copyInto(packet, destinationOffset = 0, startIndex = 0, endIndex = bytesRead)
                        _incomingPackets.tryEmit(packet)
                    }
                } else if (bytesRead < 0) {
                    // Timeout typically returns -1 on Android UsbDeviceConnection; confirm device still attached.
                    if (findTargetDevice() == null) {
                        disconnect()
                        break
                    }
                }
            }
        }
    }

    override suspend fun sendPacket(packet: ByteArray): Boolean = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            val connection: UsbDeviceConnection
            val hidInterface: UsbInterface
            val outEp: UsbEndpoint?

            synchronized(connectionLock) {
                connection = activeConnection ?: return@withContext false
                hidInterface = activeInterface ?: return@withContext false
                outEp = outEndpoint
            }

            val payload = if (packet.size == BlackPearlProtocol.PACKET_SIZE) {
                packet
            } else {
                ByteArray(BlackPearlProtocol.PACKET_SIZE).also { dst ->
                    packet.copyInto(dst, destinationOffset = 0, startIndex = 0, endIndex = minOf(packet.size, dst.size))
                }
            }

            // Primary path: Interrupt OUT endpoint transfer.
            if (outEp != null) {
                val transferred = runCatching {
                    connection.bulkTransfer(outEp, payload, payload.size, WRITE_TIMEOUT_MS)
                }.getOrDefault(-1)
                if (transferred >= 0) {
                    return@withContext true
                }
            }

            // Fallback path: HID Class Control Transfer SET_REPORT (Output report, ID 0x4B).
            val controlResult = runCatching {
                connection.controlTransfer(
                    HID_SET_REPORT_REQUEST_TYPE,
                    HID_SET_REPORT_REQUEST,
                    HID_SET_REPORT_VALUE_OUTPUT_4B,
                    hidInterface.id,
                    payload,
                    payload.size,
                    WRITE_TIMEOUT_MS
                )
            }.getOrDefault(-1)

            controlResult >= 0
        }
    }

    override fun disconnect() {
        disconnectInternal(emitDisconnected = true)
    }

    private fun disconnectInternal(emitDisconnected: Boolean) {
        readerJob?.cancel()
        readerJob = null

        val connection: UsbDeviceConnection?
        val hidInterface: UsbInterface?
        synchronized(connectionLock) {
            connection = activeConnection
            hidInterface = activeInterface
            activeDevice = null
            activeConnection = null
            activeInterface = null
            inEndpoint = null
            outEndpoint = null
        }

        if (connection != null) {
            if (hidInterface != null) {
                runCatching { connection.releaseInterface(hidInterface) }
            }
            runCatching { connection.close() }
        }

        if (emitDisconnected) {
            _hardwareInfo.value = null
            _connectionState.value = ConnectionState.Disconnected
        }
    }

    override fun release() {
        disconnectInternal(emitDisconnected = true)
        if (receiversRegistered) {
            runCatching { appContext.unregisterReceiver(permissionReceiver) }
            runCatching { appContext.unregisterReceiver(usbLifecycleReceiver) }
            receiversRegistered = false
        }
        scope.cancel()
    }

    private fun findTargetDevice(): UsbDevice? =
        usbManager.deviceList.values.firstOrNull { isTargetDevice(it) }

    private fun isTargetDevice(device: UsbDevice): Boolean =
        device.vendorId == BlackPearlProtocol.VID && device.productId == BlackPearlProtocol.PID

    @Suppress("DEPRECATION")
    private fun Intent.usbDeviceExtra(): UsbDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }

    private data class HidCandidate(
        val usbInterface: UsbInterface,
        val inEndpoint: UsbEndpoint,
        val outEndpoint: UsbEndpoint?,
        val priority: Int
    )

    private fun selectHidInterface(device: UsbDevice): HidCandidate? {
        var best: HidCandidate? = null
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            if (intf.interfaceClass != UsbConstants.USB_CLASS_HID) continue

            var intIn: UsbEndpoint? = null
            var intOut: UsbEndpoint? = null
            for (e in 0 until intf.endpointCount) {
                val ep = intf.getEndpoint(e)
                if (ep.type == UsbConstants.USB_ENDPOINT_XFER_INT) {
                    if (ep.direction == UsbConstants.USB_DIR_IN && intIn == null) {
                        intIn = ep
                    } else if (ep.direction == UsbConstants.USB_DIR_OUT && intOut == null) {
                        intOut = ep
                    }
                }
            }

            if (intIn == null) continue
            val priority = when {
                intOut != null && intIn.maxPacketSize >= 64 && intOut.maxPacketSize >= 64 -> 3
                intIn.maxPacketSize >= 64 -> 2
                else -> 1
            }

            if (best == null || priority > best.priority) {
                best = HidCandidate(intf, intIn, intOut, priority)
            }
        }
        return best
    }

    companion object {
        private const val READ_TIMEOUT_MS = 150
        private const val WRITE_TIMEOUT_MS = 500
        private const val MAX_CONSECUTIVE_READ_ERRORS = 10
        private const val HID_SET_REPORT_REQUEST_TYPE = 0x21
        private const val HID_SET_REPORT_REQUEST = 0x09
        private const val HID_SET_REPORT_VALUE_OUTPUT_4B = (0x02 shl 8) or 0x4B
    }
}
