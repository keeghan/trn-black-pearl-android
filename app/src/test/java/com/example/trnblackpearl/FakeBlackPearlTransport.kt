package com.example.trnblackpearl

import com.example.trnblackpearl.data.protocol.BlackPearlProtocol
import com.example.trnblackpearl.data.usb.BlackPearlTransport
import com.example.trnblackpearl.domain.dsp.BiquadMath
import com.example.trnblackpearl.domain.model.AmpTopology
import com.example.trnblackpearl.domain.model.ConnectionState
import com.example.trnblackpearl.domain.model.DigitalFilter
import com.example.trnblackpearl.domain.model.EqBand
import com.example.trnblackpearl.domain.model.FilterType
import com.example.trnblackpearl.domain.model.GainMode
import com.example.trnblackpearl.domain.model.HardwareInfo
import com.example.trnblackpearl.domain.model.defaultEqBands
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.roundToInt

/**
 * Test-only in-memory TRN Black Pearl protocol simulator.
 * Lives exclusively in app/src/test/ and is never shipped in production APKs.
 */
class FakeBlackPearlTransport : BlackPearlTransport {
    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Connected)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _hardwareInfo = MutableStateFlow<HardwareInfo?>(
        HardwareInfo(
            manufacturer = "TRN",
            product = "Black Pearl(TE-C)",
            firmware = "0.6",
            serialNumber = "TEST1234"
        )
    )
    override val hardwareInfo: StateFlow<HardwareInfo?> = _hardwareInfo.asStateFlow()

    private val _incomingPackets = MutableSharedFlow<ByteArray>(extraBufferCapacity = 128)
    override val incomingPackets: SharedFlow<ByteArray> = _incomingPackets.asSharedFlow()

    val sentPackets: MutableList<ByteArray> = CopyOnWriteArrayList()

    var firmwareVersion: String = "0.6"
    var digitalFilter: DigitalFilter = DigitalFilter.FAST_PC
    var gainMode: GainMode = GainMode.HIGH
    var ampTopology: AmpTopology = AmpTopology.CLASS_AB
    var rawVolume: Int = BiquadMath.percentToRawVol(65)
    var preampByte: Int = 0
    var micGainDb: Int = -3
    var balance: Int = 2
    var activeSlot: Int = 0
    val bands: MutableList<EqBand> = defaultEqBands().toMutableList()

    override fun scanAndConnect() {
        _connectionState.value = ConnectionState.Connected
    }

    override fun requestPermission() {
        _connectionState.value = ConnectionState.Connected
    }

    override fun disconnect() {
        _connectionState.value = ConnectionState.Disconnected
    }

    override suspend fun sendPacket(packet: ByteArray): Boolean {
        sentPackets.add(packet.copyOf())
        if (packet.size < 4) return false
        if (packet[0] != BlackPearlProtocol.REPORT_ID) return false

        val op = packet[1].toInt() and 0xFF
        val cmd = packet[2].toInt() and 0xFF

        when (op) {
            0x80 -> handleRead(cmd, packet)
            0x01 -> handleWrite(cmd, packet)
        }
        return true
    }

    private fun handleRead(cmd: Int, packet: ByteArray) {
        val resp = ByteArray(BlackPearlProtocol.PACKET_SIZE)
        resp[0] = BlackPearlProtocol.REPORT_ID
        resp[1] = BlackPearlProtocol.OP_READ
        resp[2] = cmd.toByte()

        when (cmd) {
            BlackPearlProtocol.CMD_VERSION -> {
                val bytes = firmwareVersion.toByteArray(Charsets.US_ASCII)
                bytes.copyInto(resp, destinationOffset = 4, startIndex = 0, endIndex = minOf(bytes.size, 56))
            }
            BlackPearlProtocol.CMD_DIGITAL_FILTER -> {
                resp[4] = digitalFilter.code.toByte()
            }
            BlackPearlProtocol.CMD_GAIN_MODE -> {
                resp[4] = gainMode.code.toByte()
            }
            BlackPearlProtocol.CMD_AMP_TOPOLOGY -> {
                resp[4] = ampTopology.code.toByte()
            }
            BlackPearlProtocol.CMD_GLOBAL_GAIN -> {
                ByteBuffer.wrap(resp, 4, 2).order(ByteOrder.LITTLE_ENDIAN).putShort(rawVolume.toShort())
                resp[6] = preampByte.toByte()
            }
            BlackPearlProtocol.CMD_MIC_GAIN -> {
                resp[3] = 0x02
                resp[5] = micGainDb.toByte()
            }
            BlackPearlProtocol.CMD_BALANCE -> {
                val sf = packet[4].toInt() and 0xFF
                resp[4] = sf.toByte()
                if (sf == 0x01) {
                    resp[6] = (if (balance < 0) 256 + balance else 0).toByte()
                } else {
                    resp[6] = (if (balance > 0) 256 - balance else 0).toByte()
                }
            }
            BlackPearlProtocol.CMD_PEQ_VALUES -> {
                val idx = packet[5].toInt() and 0xFF
                if (idx !in 0..9) return
                val band = bands[idx]
                resp[5] = idx.toByte()
                val bb = ByteBuffer.wrap(resp).order(ByteOrder.LITTLE_ENDIAN)
                bb.position(28)
                bb.putShort(band.freq.roundToInt().toShort())
                bb.putShort((band.q * 256.0).toInt().toShort())
                bb.putShort(((if (band.enabled) band.gain else 0.0) * 256.0).toInt().toShort())
                resp[34] = band.type.code.toByte()
                resp[36] = activeSlot.toByte()
            }
            else -> return
        }

        _incomingPackets.tryEmit(resp)
    }

    private fun handleWrite(cmd: Int, packet: ByteArray) {
        when (cmd) {
            BlackPearlProtocol.CMD_DIGITAL_FILTER -> {
                DigitalFilter.fromCode(packet[4].toInt() and 0xFF)?.let { digitalFilter = it }
            }
            BlackPearlProtocol.CMD_GAIN_MODE -> {
                GainMode.fromCode(packet[4].toInt() and 0xFF)?.let { gainMode = it }
            }
            BlackPearlProtocol.CMD_AMP_TOPOLOGY -> {
                AmpTopology.fromCode(packet[4].toInt() and 0xFF)?.let { ampTopology = it }
            }
            BlackPearlProtocol.CMD_GLOBAL_GAIN -> {
                rawVolume = ByteBuffer.wrap(packet, 4, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
            }
            BlackPearlProtocol.CMD_MIC_GAIN -> {
                micGainDb = packet[5].toInt()
            }
            BlackPearlProtocol.CMD_BALANCE -> {
                val sf = packet[4].toInt() and 0xFF
                val mag = packet[6].toInt() and 0xFF
                if (sf == 0x01) {
                    balance = if (mag > 0) mag - 256 else if (balance < 0) 0 else balance
                } else if (sf == 0x00) {
                    balance = if (mag > 0) 256 - mag else if (balance > 0) 0 else balance
                }
            }
            BlackPearlProtocol.CMD_PEQ_VALUES -> {
                val idx = packet[5].toInt() and 0xFF
                if (idx !in 0..9) return
                val freq = (packet[28].toInt() and 0xFF) or ((packet[29].toInt() and 0xFF) shl 8)
                val qRaw = (packet[30].toInt() and 0xFF) or ((packet[31].toInt() and 0xFF) shl 8)
                val gRaw = ByteBuffer.wrap(packet, 32, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
                val g = ((gRaw / 256.0) * 10.0).roundToInt() / 10.0
                bands[idx] = EqBand(
                    type = FilterType.fromCode(packet[34].toInt() and 0xFF),
                    freq = freq.toDouble(),
                    q = ((qRaw / 256.0) * 100.0).roundToInt() / 100.0,
                    gain = g,
                    enabled = g != 0.0
                )
            }
        }
    }

    override fun release() {
        _connectionState.value = ConnectionState.Disconnected
    }
}
