package com.example.trnblackpearl

import com.example.trnblackpearl.data.protocol.BlackPearlProtocol
import com.example.trnblackpearl.data.protocol.DeviceResponse
import com.example.trnblackpearl.domain.dsp.BiquadMath
import com.example.trnblackpearl.domain.model.AmpTopology
import com.example.trnblackpearl.domain.model.DigitalFilter
import com.example.trnblackpearl.domain.model.EqBand
import com.example.trnblackpearl.domain.model.FilterType
import com.example.trnblackpearl.domain.model.GainMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BlackPearlProtocolTest {

    @Test
    fun allPacketsAre64BytesAndStartWithReportId() {
        val packets = listOf(
            BlackPearlProtocol.buildReadVersion(),
            BlackPearlProtocol.buildReadDigitalFilter(),
            BlackPearlProtocol.buildReadGainMode(),
            BlackPearlProtocol.buildReadAmpTopology(),
            BlackPearlProtocol.buildReadGlobalGain(),
            BlackPearlProtocol.buildReadMicGain(),
            BlackPearlProtocol.buildReadBalanceLeft(),
            BlackPearlProtocol.buildReadBalanceRight(),
            BlackPearlProtocol.buildReadPeqBand(0),
            BlackPearlProtocol.buildTempLatch(),
            BlackPearlProtocol.buildCommitFlash()
        )
        packets.forEach { pkt ->
            assertEquals(64, pkt.size)
            assertEquals(0x4B.toByte(), pkt[0])
        }
    }

    @Test
    fun writePeqBandEncodesOffsetsBiquadsFreqQGainTypeAndSlot() {
        val band = EqBand(
            type = FilterType.LS,
            freq = 120.0,
            q = 0.71,
            gain = -4.5,
            enabled = true
        )
        val pkt = BlackPearlProtocol.buildWritePeqBand(bandIndex = 3, band = band, activeSlot = 2)

        assertEquals(0x4B.toByte(), pkt[0])
        assertEquals(0x01.toByte(), pkt[1])
        assertEquals(0x09.toByte(), pkt[2])
        assertEquals(0x18.toByte(), pkt[3])
        assertEquals(3.toByte(), pkt[5])

        val bb = ByteBuffer.wrap(pkt).order(ByteOrder.LITTLE_ENDIAN)
        val expected = BiquadMath.calculateCoeffs(FilterType.LS, 120.0, 0.71, -4.5)
        assertEquals(expected.b0.toFloat(), bb.getFloat(8), 1e-6f)
        assertEquals(expected.b1.toFloat(), bb.getFloat(12), 1e-6f)
        assertEquals(expected.b2.toFloat(), bb.getFloat(16), 1e-6f)
        assertEquals(expected.a1.toFloat(), bb.getFloat(20), 1e-6f)
        assertEquals(expected.a2.toFloat(), bb.getFloat(24), 1e-6f)

        assertEquals(120, bb.getShort(28).toInt() and 0xFFFF)
        assertEquals((0.71 * 256.0).toInt(), bb.getShort(30).toInt() and 0xFFFF)
        assertEquals((-4.5 * 256.0).toInt(), bb.getShort(32).toInt())
        assertEquals(FilterType.LS.code.toByte(), pkt[34])
        assertEquals(2.toByte(), pkt[36])
    }

    @Test
    fun disabledPeqBandEncodesZeroGain() {
        val band = EqBand(type = FilterType.PK, freq = 1000.0, q = 1.0, gain = 7.5, enabled = false)
        val pkt = BlackPearlProtocol.buildWritePeqBand(0, band)
        val bb = ByteBuffer.wrap(pkt).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0, bb.getShort(32).toInt())
    }

    @Test
    fun peqDecodeSnapsGhostGainsBelowQuarterDb() {
        val resp = ByteArray(64)
        resp[0] = 0x4B
        resp[1] = 0x80.toByte()
        resp[2] = 0x09
        resp[5] = 4
        val bb = ByteBuffer.wrap(resp).order(ByteOrder.LITTLE_ENDIAN)
        bb.putShort(28, 1000)
        bb.putShort(30, 256)
        bb.putShort(32, 50) // ~0.2 dB -> should snap to 0.0
        resp[34] = FilterType.PK.code.toByte()
        resp[36] = 1

        val parsed = BlackPearlProtocol.parseResponse(resp) as DeviceResponse.PeqBandState
        assertEquals(4, parsed.bandIndex)
        assertEquals(0.0, parsed.band.gain, 1e-6)
        assertEquals(1, parsed.activeSlot)
    }

    @Test
    fun balanceEncodingAndDecodingMatchesReferenceMath() {
        val (leftNeg, rightNeg) = BlackPearlProtocol.buildWriteBalance(-15)
        assertEquals(0x01.toByte(), leftNeg[4])
        assertEquals(0xF1.toByte(), leftNeg[6])
        assertEquals(0x00.toByte(), rightNeg[4])
        assertEquals(0x00.toByte(), rightNeg[6])

        val (leftPos, rightPos) = BlackPearlProtocol.buildWriteBalance(15)
        assertEquals(0x01.toByte(), leftPos[4])
        assertEquals(0x00.toByte(), leftPos[6])
        assertEquals(0x00.toByte(), rightPos[4])
        assertEquals(0xF1.toByte(), rightPos[6])

        val (leftZero, rightZero) = BlackPearlProtocol.buildWriteBalance(0)
        assertEquals(0x00.toByte(), leftZero[6])
        assertEquals(0x00.toByte(), rightZero[6])

        // Decode Left -15
        val rxL = leftNeg.copyOf().apply { this[1] = 0x80.toByte() }
        val parsedL = BlackPearlProtocol.parseResponse(rxL) as DeviceResponse.BalanceState
        assertTrue(parsedL.isLeftChannel)
        assertEquals(-15, parsedL.value)

        // Decode Right +15
        val rxR = rightPos.copyOf().apply { this[1] = 0x80.toByte() }
        val parsedR = BlackPearlProtocol.parseResponse(rxR) as DeviceResponse.BalanceState
        assertEquals(false, parsedR.isLeftChannel)
        assertEquals(15, parsedR.value)
    }

    @Test
    fun volumeMicAndDacSettingsRoundTrip() {
        val volPkt = BlackPearlProtocol.buildWriteGlobalGain(BiquadMath.VOL_MIN_RAW)
        val volRx = volPkt.copyOf().apply { this[1] = 0x80.toByte() }
        val volResp = BlackPearlProtocol.parseResponse(volRx) as DeviceResponse.GlobalGainState
        assertEquals(BiquadMath.VOL_MIN_RAW, volResp.rawVolume)

        val micPkt = BlackPearlProtocol.buildWriteMicGain(-12)
        val micRx = micPkt.copyOf().apply { this[1] = 0x80.toByte() }
        val micResp = BlackPearlProtocol.parseResponse(micRx) as DeviceResponse.MicGainState
        assertEquals(-12, micResp.gainDb)

        val filterRx = BlackPearlProtocol.buildWriteDigitalFilter(DigitalFilter.NOS).apply { this[1] = 0x80.toByte() }
        assertEquals(DigitalFilter.NOS, (BlackPearlProtocol.parseResponse(filterRx) as DeviceResponse.DigitalFilterState).filter)

        val gainRx = BlackPearlProtocol.buildWriteGainMode(GainMode.HIGH).apply { this[1] = 0x80.toByte() }
        assertEquals(GainMode.HIGH, (BlackPearlProtocol.parseResponse(gainRx) as DeviceResponse.GainModeState).mode)

        val ampRx = BlackPearlProtocol.buildWriteAmpTopology(AmpTopology.CLASS_AB).apply { this[1] = 0x80.toByte() }
        assertEquals(AmpTopology.CLASS_AB, (BlackPearlProtocol.parseResponse(ampRx) as DeviceResponse.AmpTopologyState).topology)

        val verRx = ByteArray(64).apply {
            this[0] = 0x4B
            this[1] = 0x80.toByte()
            this[2] = BlackPearlProtocol.CMD_VERSION.toByte()
            "0.6".toByteArray(Charsets.US_ASCII).copyInto(this, 4)
        }
        assertEquals("0.6", (BlackPearlProtocol.parseResponse(verRx) as DeviceResponse.FirmwareVersion).version)
    }
}
