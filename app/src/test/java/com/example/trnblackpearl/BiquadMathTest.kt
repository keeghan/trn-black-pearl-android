package com.example.trnblackpearl

import com.example.trnblackpearl.domain.dsp.BiquadMath
import com.example.trnblackpearl.domain.model.EqBand
import com.example.trnblackpearl.domain.model.FilterType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiquadMathTest {

    @Test
    fun peakingZeroDbIsFlatAcrossSpectrum() {
        val coeffs = BiquadMath.calculateCoeffs(FilterType.PK, 1000.0, 1.0, 0.0)
        assertEquals(0.0, BiquadMath.magnitudeDb(coeffs, 20.0), 1e-6)
        assertEquals(0.0, BiquadMath.magnitudeDb(coeffs, 1000.0), 1e-6)
        assertEquals(0.0, BiquadMath.magnitudeDb(coeffs, 10000.0), 1e-6)
    }

    @Test
    fun peakingBoostMatchesGainAtCenterFrequency() {
        val coeffs = BiquadMath.calculateCoeffs(FilterType.PK, 1000.0, 1.4, 6.0)
        assertEquals(6.0, BiquadMath.magnitudeDb(coeffs, 1000.0), 0.05)
        assertTrue(BiquadMath.magnitudeDb(coeffs, 100.0) < 0.5)
        assertTrue(BiquadMath.magnitudeDb(coeffs, 10000.0) < 0.5)
    }

    @Test
    fun lowShelfBoostsBassAndPreservesTreble() {
        val coeffs = BiquadMath.calculateCoeffs(FilterType.LS, 120.0, 0.707, 5.0)
        assertEquals(5.0, BiquadMath.magnitudeDb(coeffs, 20.0), 0.1)
        assertEquals(0.0, BiquadMath.magnitudeDb(coeffs, 8000.0), 0.1)
    }

    @Test
    fun highShelfCutsTrebleAndPreservesBass() {
        val coeffs = BiquadMath.calculateCoeffs(FilterType.HS, 4000.0, 0.707, -4.0)
        assertEquals(0.0, BiquadMath.magnitudeDb(coeffs, 100.0), 0.1)
        assertEquals(-4.0, BiquadMath.magnitudeDb(coeffs, 16000.0), 0.25)
    }

    @Test
    fun volumePercentConversionMatchesBounds() {
        assertEquals(0, BiquadMath.rawVolToPercent(BiquadMath.VOL_MIN_RAW))
        assertEquals(100, BiquadMath.rawVolToPercent(BiquadMath.VOL_MAX_RAW))
        assertEquals(BiquadMath.VOL_MIN_RAW, BiquadMath.percentToRawVol(0))
        assertEquals(BiquadMath.VOL_MAX_RAW, BiquadMath.percentToRawVol(100))
    }

    @Test
    fun headroomDetectsClippingAndComputesSafeMaxRawVol() {
        val boostBands = listOf(EqBand(type = FilterType.PK, freq = 1000.0, q = 1.0, gain = 6.0, enabled = true))

        val clipping = BiquadMath.calculateHeadroom(BiquadMath.VOL_MAX_RAW, boostBands)
        assertTrue(clipping.isClipping)
        assertEquals(6.0, clipping.maxEqBoostDb, 0.1)
        assertTrue(clipping.safeMaxRawVol < BiquadMath.VOL_MAX_RAW)

        val safe = BiquadMath.calculateHeadroom(clipping.safeMaxRawVol, boostBands)
        assertFalse(safe.isClipping)
    }
}
