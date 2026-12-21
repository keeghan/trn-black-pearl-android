package com.example.trnblackpearl.data.protocol

import com.example.trnblackpearl.domain.dsp.BiquadMath
import com.example.trnblackpearl.domain.model.AmpTopology
import com.example.trnblackpearl.domain.model.DigitalFilter
import com.example.trnblackpearl.domain.model.EqBand
import com.example.trnblackpearl.domain.model.FilterType
import com.example.trnblackpearl.domain.model.GainMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt

sealed interface DeviceResponse {
    data class FirmwareVersion(val version: String) : DeviceResponse
    data class DigitalFilterState(val filter: DigitalFilter) : DeviceResponse
    data class GainModeState(val mode: GainMode) : DeviceResponse
    data class AmpTopologyState(val topology: AmpTopology) : DeviceResponse
    data class GlobalGainState(val rawVolume: Int, val preampByte: Int) : DeviceResponse
    data class MicGainState(val gainDb: Int) : DeviceResponse
    data class BalanceState(val isLeftChannel: Boolean, val value: Int) : DeviceResponse
    data class PeqBandState(
        val bandIndex: Int,
        val band: EqBand,
        val activeSlot: Int
    ) : DeviceResponse
}

object BlackPearlProtocol {
    const val VID = 0x3302
    const val PID = 0x43E8
    const val PACKET_SIZE = 64

    const val REPORT_ID: Byte = 0x4B
    const val OP_WRITE: Byte = 0x01
    const val OP_READ: Byte = 0x80.toByte()
    const val END: Byte = 0x00

    const val CMD_FLASH_EQ = 0x01
    const val CMD_MIC_GAIN = 0x02
    const val CMD_GLOBAL_GAIN = 0x03
    const val CMD_PEQ_VALUES = 0x09
    const val CMD_TEMP_WRITE = 0x0A
    const val CMD_VERSION = 0x0C
    const val CMD_DIGITAL_FILTER = 0x11
    const val CMD_BALANCE = 0x16
    const val CMD_GAIN_MODE = 0x19
    const val CMD_AMP_TOPOLOGY = 0x1D

    private fun packet(vararg bytes: Byte): ByteArray {
        val buf = ByteArray(PACKET_SIZE)
        bytes.copyInto(buf, destinationOffset = 0, startIndex = 0, endIndex = minOf(bytes.size, PACKET_SIZE))
        return buf
    }

    fun buildReadVersion(): ByteArray =
        packet(REPORT_ID, OP_READ, CMD_VERSION.toByte(), END)

    fun buildReadDigitalFilter(): ByteArray =
        packet(REPORT_ID, OP_READ, CMD_DIGITAL_FILTER.toByte(), END)

    fun buildReadGainMode(): ByteArray =
        packet(REPORT_ID, OP_READ, CMD_GAIN_MODE.toByte(), END)

    fun buildReadAmpTopology(): ByteArray =
        packet(REPORT_ID, OP_READ, CMD_AMP_TOPOLOGY.toByte(), END)

    fun buildReadGlobalGain(): ByteArray =
        packet(REPORT_ID, OP_READ, CMD_GLOBAL_GAIN.toByte(), END)

    fun buildReadMicGain(): ByteArray =
        packet(REPORT_ID, OP_READ, CMD_MIC_GAIN.toByte(), 0x02)

    fun buildReadBalanceLeft(): ByteArray =
        packet(REPORT_ID, OP_READ, CMD_BALANCE.toByte(), 0x04, 0x01, 0x00, 0x00)

    fun buildReadBalanceRight(): ByteArray =
        packet(REPORT_ID, OP_READ, CMD_BALANCE.toByte(), 0x04, 0x00, 0x00, 0x00)

    fun buildReadPeqBand(bandIndex: Int): ByteArray =
        packet(REPORT_ID, OP_READ, CMD_PEQ_VALUES.toByte(), 0x00, 0x00, bandIndex.toByte(), END)

    fun buildWritePeqBand(
        bandIndex: Int,
        band: EqBand,
        activeSlot: Int = 0
    ): ByteArray {
        val effGain = if (band.enabled) band.gain else 0.0
        val freqInt = band.freq.roundToInt().coerceIn(20, 20000)
        val qClamped = band.q.coerceIn(0.01, 18.0)
        val coeffs = BiquadMath.calculateCoeffs(
            type = band.type,
            freqHz = freqInt.toDouble(),
            q = qClamped,
            gainDb = effGain
        )

        val buf = ByteArray(PACKET_SIZE)
        val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(REPORT_ID)
        bb.put(OP_WRITE)
        bb.put(CMD_PEQ_VALUES.toByte())
        bb.put(0x18.toByte())
        bb.put(0x00.toByte())
        bb.put(bandIndex.toByte())
        bb.put(0x00.toByte())
        bb.put(0x00.toByte())

        // Bytes 8..27: 5 IEEE-754 little-endian floats (b0, b1, b2, a1, a2)
        bb.putFloat(coeffs.b0.toFloat())
        bb.putFloat(coeffs.b1.toFloat())
        bb.putFloat(coeffs.b2.toFloat())
        bb.putFloat(coeffs.a1.toFloat())
        bb.putFloat(coeffs.a2.toFloat())

        // Bytes 28..29: uint16 LE frequency (Hz)
        bb.putShort(freqInt.toShort())
        // Bytes 30..31: uint16 LE Q * 256
        bb.putShort((qClamped * 256.0).toInt().toShort())
        // Bytes 32..33: int16 LE gain * 256
        bb.putShort((effGain * 256.0).toInt().toShort())

        // Bytes 34..37: type code, 0x00, activeSlot, END
        bb.put(band.type.code.toByte())
        bb.put(0x00.toByte())
        bb.put(activeSlot.toByte())
        bb.put(END)

        return buf
    }

    fun buildWriteGlobalGain(rawVol: Int): ByteArray {
        val clamped = rawVol.coerceIn(BiquadMath.VOL_MIN_RAW, BiquadMath.VOL_MAX_RAW)
        val buf = ByteArray(PACKET_SIZE)
        val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(REPORT_ID)
        bb.put(OP_WRITE)
        bb.put(CMD_GLOBAL_GAIN.toByte())
        bb.put(0x03.toByte())
        bb.putShort(clamped.toShort())
        bb.put(0x00.toByte())
        return buf
    }

    fun buildTempLatch(): ByteArray = packet(
        REPORT_ID,
        OP_WRITE,
        CMD_TEMP_WRITE.toByte(),
        0x04,
        0xFF.toByte(),
        0xFF.toByte(),
        0xFF.toByte(),
        0xFF.toByte(),
        END
    )

    fun buildCommitFlash(): ByteArray =
        packet(REPORT_ID, OP_WRITE, CMD_FLASH_EQ.toByte(), 0x01, END)

    fun buildWriteMicGain(gainDb: Int): ByteArray {
        val clamped = gainDb.coerceIn(-15, 15)
        return packet(
            REPORT_ID,
            OP_WRITE,
            CMD_MIC_GAIN.toByte(),
            0x02,
            0x80.toByte(),
            (clamped and 0xFF).toByte()
        )
    }

    fun buildWriteBalance(balance: Int): Pair<ByteArray, ByteArray> {
        val v = balance.coerceIn(-15, 15)
        val magL = if (v < 0) 256 + v else 0
        val magR = if (v > 0) 256 - v else 0
        val left = packet(
            REPORT_ID,
            OP_WRITE,
            CMD_BALANCE.toByte(),
            0x04,
            0x01,
            0x00,
            (magL and 0xFF).toByte()
        )
        val right = packet(
            REPORT_ID,
            OP_WRITE,
            CMD_BALANCE.toByte(),
            0x04,
            0x00,
            0x00,
            (magR and 0xFF).toByte()
        )
        return left to right
    }

    fun buildWriteDigitalFilter(filter: DigitalFilter): ByteArray =
        packet(REPORT_ID, OP_WRITE, CMD_DIGITAL_FILTER.toByte(), 0x01, filter.code.toByte())

    fun buildWriteGainMode(mode: GainMode): ByteArray =
        packet(REPORT_ID, OP_WRITE, CMD_GAIN_MODE.toByte(), 0x01, mode.code.toByte())

    fun buildWriteAmpTopology(topology: AmpTopology): ByteArray =
        packet(REPORT_ID, OP_WRITE, CMD_AMP_TOPOLOGY.toByte(), 0x01, topology.code.toByte())

    fun parseResponse(data: ByteArray): DeviceResponse? {
        if (data.size < 7) return null
        if ((data[0].toInt() and 0xFF) != (REPORT_ID.toInt() and 0xFF)) return null
        if ((data[1].toInt() and 0xFF) != (OP_READ.toInt() and 0xFF)) return null

        val cmd = data[2].toInt() and 0xFF
        return when (cmd) {
            CMD_VERSION -> {
                val endIdx = (4 until data.size).firstOrNull { data[it] == 0.toByte() } ?: data.size
                val raw = String(data, 4, endIdx - 4, Charsets.US_ASCII).trim()
                DeviceResponse.FirmwareVersion(raw.ifEmpty { "Unknown" })
            }

            CMD_PEQ_VALUES -> {
                if (data.size < 37) return null
                val idx = data[5].toInt() and 0xFF
                if (idx !in 0..9) return null

                val freq = (data[28].toInt() and 0xFF) or ((data[29].toInt() and 0xFF) shl 8)
                val qRaw = (data[30].toInt() and 0xFF) or ((data[31].toInt() and 0xFF) shl 8)
                val q = ((qRaw / 256.0) * 100.0).roundToInt() / 100.0

                val gRaw = ByteBuffer.wrap(data, 32, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
                var g = ((gRaw / 256.0) * 10.0).roundToInt() / 10.0
                if (abs(g) < 0.25) g = 0.0

                val type = FilterType.fromCode(data[34].toInt() and 0xFF)
                val activeSlot = data[36].toInt() and 0xFF

                DeviceResponse.PeqBandState(
                    bandIndex = idx,
                    band = EqBand(
                        type = type,
                        freq = freq.toDouble().coerceIn(BiquadMath.MIN_FREQ, BiquadMath.MAX_FREQ),
                        q = q.coerceIn(BiquadMath.MIN_Q, BiquadMath.MAX_Q),
                        gain = g.coerceIn(BiquadMath.MIN_GAIN_DB, BiquadMath.MAX_GAIN_DB),
                        enabled = g != 0.0
                    ),
                    activeSlot = activeSlot
                )
            }

            CMD_GLOBAL_GAIN -> {
                val rawVol = ByteBuffer.wrap(data, 4, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
                val preampByte = data[6].toInt() // signed int8
                DeviceResponse.GlobalGainState(rawVolume = rawVol, preampByte = preampByte)
            }

            CMD_BALANCE -> {
                val sf = data[4].toInt() and 0xFF
                val mag = data[6].toInt() and 0xFF
                if (sf == 0x01) {
                    val balL = if (mag > 0) mag - 256 else 0
                    DeviceResponse.BalanceState(isLeftChannel = true, value = balL)
                } else {
                    val balR = if (mag > 0) 256 - mag else 0
                    DeviceResponse.BalanceState(isLeftChannel = false, value = balR)
                }
            }

            CMD_MIC_GAIN -> {
                if ((data[3].toInt() and 0xFF) != 0x02) return null
                val gainDb = data[5].toInt() // signed int8
                DeviceResponse.MicGainState(gainDb = gainDb)
            }

            CMD_DIGITAL_FILTER -> {
                DigitalFilter.fromCode(data[4].toInt() and 0xFF)?.let {
                    DeviceResponse.DigitalFilterState(it)
                }
            }

            CMD_GAIN_MODE -> {
                GainMode.fromCode(data[4].toInt() and 0xFF)?.let {
                    DeviceResponse.GainModeState(it)
                }
            }

            CMD_AMP_TOPOLOGY -> {
                AmpTopology.fromCode(data[4].toInt() and 0xFF)?.let {
                    DeviceResponse.AmpTopologyState(it)
                }
            }

            else -> null
        }
    }
}
