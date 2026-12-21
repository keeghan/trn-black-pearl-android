package com.example.trnblackpearl.data.repository

import com.example.trnblackpearl.data.protocol.BlackPearlProtocol
import com.example.trnblackpearl.data.protocol.DeviceResponse
import com.example.trnblackpearl.data.usb.BlackPearlTransport
import com.example.trnblackpearl.domain.model.AmpTopology
import com.example.trnblackpearl.domain.model.ConnectionState
import com.example.trnblackpearl.domain.model.DigitalFilter
import com.example.trnblackpearl.domain.model.EqBand
import com.example.trnblackpearl.domain.model.GainMode
import com.example.trnblackpearl.domain.model.defaultEqBands
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

data class DeviceSyncSnapshot(
    val firmware: String,
    val digitalFilter: DigitalFilter?,
    val gainMode: GainMode?,
    val ampTopology: AmpTopology?,
    val rawVolume: Int?,
    val preampByte: Int?,
    val micGainDb: Int?,
    val balance: Int,
    val peqBands: Map<Int, EqBand>,
    val activeSlot: Int
)

class BlackPearlRepository(
    private val transport: BlackPearlTransport,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val writeCoalesceMs: Long = 40L,
    private val autoFlashDelayMs: Long = 3000L,
    private val flashCommitWaitMs: Long = 200L,
    private val balanceGapMs: Long = 10L,
    private val syncTimeoutMs: Long = 150L,
    private val pollIntervalMs: Long = 350L
) {
    private val _parsedResponses = MutableSharedFlow<DeviceResponse>(extraBufferCapacity = 64)
    private val _hardwareVolumeChanges = MutableSharedFlow<Int>(extraBufferCapacity = 16)
    val hardwareVolumeChanges: SharedFlow<Int> = _hardwareVolumeChanges.asSharedFlow()

    private val queueMutex = Mutex()
    private val dirtyBands = LinkedHashMap<Int, EqBand>()
    private var dirtyVolume: Int? = null
    private var activeSlot: Int = 0

    @Volatile
    private var isSyncing: Boolean = false

    @Volatile
    private var lastRawVolume: Int? = null

    @Volatile
    private var flushJob: Job? = null
    private var autoFlashJob: Job? = null
    private var pollJob: Job? = null
    private var isForeground: Boolean = false

    init {
        scope.launch {
            transport.incomingPackets.collect { raw ->
                val response = BlackPearlProtocol.parseResponse(raw) ?: return@collect
                if (response is DeviceResponse.GlobalGainState) {
                    val prev = lastRawVolume
                    if (isSyncing) {
                        lastRawVolume = response.rawVolume
                    } else if (flushJob?.isActive != true && dirtyVolume == null) {
                        if (prev != null && response.rawVolume != prev) {
                            lastRawVolume = response.rawVolume
                            _hardwareVolumeChanges.tryEmit(response.rawVolume)
                        } else if (prev == null) {
                            lastRawVolume = response.rawVolume
                        }
                    }
                }
                _parsedResponses.tryEmit(response)
            }
        }

        scope.launch {
            transport.connectionState.collect { state ->
                if (state is ConnectionState.Connected) {
                    updatePollingState()
                } else {
                    pollJob?.cancel()
                    pollJob = null
                    autoFlashJob?.cancel()
                    autoFlashJob = null
                    queueMutex.withLock {
                        dirtyBands.clear()
                        dirtyVolume = null
                    }
                }
            }
        }
    }

    suspend fun syncAll(): DeviceSyncSnapshot? {
        if (transport.connectionState.value !is ConnectionState.Connected) return null
        isSyncing = true
        return try {
            val firmware = sendAndWait(BlackPearlProtocol.buildReadVersion()) {
                it is DeviceResponse.FirmwareVersion
            } as? DeviceResponse.FirmwareVersion

            val filter = sendAndWait(BlackPearlProtocol.buildReadDigitalFilter()) {
                it is DeviceResponse.DigitalFilterState
            } as? DeviceResponse.DigitalFilterState

            val gain = sendAndWait(BlackPearlProtocol.buildReadGainMode()) {
                it is DeviceResponse.GainModeState
            } as? DeviceResponse.GainModeState

            val amp = sendAndWait(BlackPearlProtocol.buildReadAmpTopology()) {
                it is DeviceResponse.AmpTopologyState
            } as? DeviceResponse.AmpTopologyState

            val globalGain = sendAndWait(BlackPearlProtocol.buildReadGlobalGain()) {
                it is DeviceResponse.GlobalGainState
            } as? DeviceResponse.GlobalGainState
            if (globalGain != null) {
                lastRawVolume = globalGain.rawVolume
            }

            val micGain = sendAndWait(BlackPearlProtocol.buildReadMicGain()) {
                it is DeviceResponse.MicGainState
            } as? DeviceResponse.MicGainState

            val balL = sendAndWait(BlackPearlProtocol.buildReadBalanceLeft()) {
                it is DeviceResponse.BalanceState && it.isLeftChannel
            } as? DeviceResponse.BalanceState

            val balR = sendAndWait(BlackPearlProtocol.buildReadBalanceRight()) {
                it is DeviceResponse.BalanceState && !it.isLeftChannel
            } as? DeviceResponse.BalanceState

            val lVal = balL?.value ?: 0
            val rVal = balR?.value ?: 0
            var combinedBalance = if (abs(lVal) > abs(rVal)) lVal else rVal
            if (abs(combinedBalance) <= 1) combinedBalance = 0

            val bands = LinkedHashMap<Int, EqBand>()
            var slot = activeSlot
            for (i in 0 until 10) {
                val resp = sendAndWait(BlackPearlProtocol.buildReadPeqBand(i)) {
                    it is DeviceResponse.PeqBandState && it.bandIndex == i
                } as? DeviceResponse.PeqBandState
                if (resp != null) {
                    bands[i] = resp.band
                    slot = resp.activeSlot
                }
            }
            activeSlot = slot

            DeviceSyncSnapshot(
                firmware = firmware?.version ?: "Unknown",
                digitalFilter = filter?.filter,
                gainMode = gain?.mode,
                ampTopology = amp?.topology,
                rawVolume = globalGain?.rawVolume,
                preampByte = globalGain?.preampByte,
                micGainDb = micGain?.gainDb,
                balance = combinedBalance,
                peqBands = bands,
                activeSlot = slot
            )
        } finally {
            isSyncing = false
        }
    }

    private suspend fun sendAndWait(
        packet: ByteArray,
        attempts: Int = 2,
        predicate: (DeviceResponse) -> Boolean
    ): DeviceResponse? {
        repeat(attempts) {
            val waiter = scope.async(start = CoroutineStart.UNDISPATCHED) {
                withTimeoutOrNull(syncTimeoutMs) {
                    _parsedResponses.first(predicate)
                }
            }
            val sent = transport.sendPacket(packet)
            if (!sent) {
                waiter.cancel()
                return@repeat
            }
            val result = waiter.await()
            if (result != null) return result
        }
        return null
    }

    fun queueBandWrite(index: Int, band: EqBand) {
        if (isSyncing || index !in 0..9) return
        scope.launch {
            queueMutex.withLock {
                dirtyBands[index] = band
            }
            scheduleFlush()
            scheduleAutoFlash()
        }
    }

    fun queueVolumeWrite(rawVol: Int) {
        if (isSyncing) return
        lastRawVolume = rawVol
        scope.launch {
            queueMutex.withLock {
                dirtyVolume = rawVol
            }
            scheduleFlush()
            scheduleAutoFlash()
        }
    }

    private fun scheduleFlush() {
        if (flushJob?.isActive == true) return
        flushJob = scope.launch {
            while (isActive) {
                delay(writeCoalesceMs)
                val bandsToWrite: List<Pair<Int, EqBand>>
                val volumeToWrite: Int?
                queueMutex.withLock {
                    bandsToWrite = dirtyBands.entries.map { it.key to it.value }
                    dirtyBands.clear()
                    volumeToWrite = dirtyVolume
                    dirtyVolume = null
                }

                if (bandsToWrite.isEmpty() && volumeToWrite == null) break

                for ((idx, band) in bandsToWrite) {
                    transport.sendPacket(
                        BlackPearlProtocol.buildWritePeqBand(idx, band, activeSlot)
                    )
                }
                if (volumeToWrite != null) {
                    transport.sendPacket(
                        BlackPearlProtocol.buildWriteGlobalGain(volumeToWrite)
                    )
                }
                transport.sendPacket(BlackPearlProtocol.buildTempLatch())

                val hasMore = queueMutex.withLock {
                    dirtyBands.isNotEmpty() || dirtyVolume != null
                }
                if (!hasMore) break
            }
        }
    }

    private fun scheduleAutoFlash() {
        autoFlashJob?.cancel()
        autoFlashJob = scope.launch {
            delay(autoFlashDelayMs)
            commitToFlash()
        }
    }

    suspend fun commitToFlash() {
        if (isSyncing) return
        transport.sendPacket(BlackPearlProtocol.buildCommitFlash())
        delay(flashCommitWaitMs)
    }

    suspend fun writeBalance(balance: Int) {
        if (isSyncing) return
        val (left, right) = BlackPearlProtocol.buildWriteBalance(balance)
        transport.sendPacket(left)
        delay(balanceGapMs)
        transport.sendPacket(right)
        scheduleAutoFlash()
    }

    suspend fun writeMicGain(gainDb: Int) {
        if (isSyncing) return
        transport.sendPacket(BlackPearlProtocol.buildWriteMicGain(gainDb))
        scheduleAutoFlash()
    }

    suspend fun writeDigitalFilter(filter: DigitalFilter) {
        if (isSyncing) return
        transport.sendPacket(BlackPearlProtocol.buildWriteDigitalFilter(filter))
        scheduleAutoFlash()
    }

    suspend fun writeGainMode(mode: GainMode) {
        if (isSyncing) return
        transport.sendPacket(BlackPearlProtocol.buildWriteGainMode(mode))
        scheduleAutoFlash()
    }

    suspend fun writeAmpTopology(topology: AmpTopology) {
        if (isSyncing) return
        transport.sendPacket(BlackPearlProtocol.buildWriteAmpTopology(topology))
        scheduleAutoFlash()
    }

    suspend fun factoryReset() {
        if (isSyncing) return
        autoFlashJob?.cancel()
        queueMutex.withLock {
            dirtyBands.clear()
            dirtyVolume = null
        }

        val (left, right) = BlackPearlProtocol.buildWriteBalance(0)
        transport.sendPacket(left)
        delay(balanceGapMs)
        transport.sendPacket(right)
        transport.sendPacket(BlackPearlProtocol.buildWriteDigitalFilter(DigitalFilter.FAST_PC))
        transport.sendPacket(BlackPearlProtocol.buildWriteGainMode(GainMode.LOW))
        transport.sendPacket(BlackPearlProtocol.buildWriteAmpTopology(AmpTopology.CLASS_H))
        transport.sendPacket(BlackPearlProtocol.buildWriteMicGain(0))

        val flatBands = defaultEqBands()
        flatBands.forEachIndexed { idx, band ->
            transport.sendPacket(
                BlackPearlProtocol.buildWritePeqBand(idx, band, activeSlot)
            )
        }
        transport.sendPacket(BlackPearlProtocol.buildTempLatch())
        commitToFlash()
    }

    fun setForegroundPolling(enabled: Boolean) {
        isForeground = enabled
        updatePollingState()
    }

    private fun updatePollingState() {
        val shouldPoll = isForeground && transport.connectionState.value is ConnectionState.Connected
        if (!shouldPoll) {
            pollJob?.cancel()
            pollJob = null
            return
        }
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            while (isActive) {
                delay(pollIntervalMs)
                val busy = isSyncing || flushJob?.isActive == true ||
                    queueMutex.withLock { dirtyBands.isNotEmpty() || dirtyVolume != null }
                if (!busy && transport.connectionState.value is ConnectionState.Connected) {
                    transport.sendPacket(BlackPearlProtocol.buildReadGlobalGain())
                }
            }
        }
    }

    fun close() {
        pollJob?.cancel()
        flushJob?.cancel()
        autoFlashJob?.cancel()
        scope.cancel()
    }
}
