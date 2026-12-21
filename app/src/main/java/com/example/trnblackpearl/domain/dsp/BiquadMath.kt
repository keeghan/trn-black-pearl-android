package com.example.trnblackpearl.domain.dsp

import com.example.trnblackpearl.domain.model.EqBand
import com.example.trnblackpearl.domain.model.FilterType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class BiquadCoeffs(
    val b0: Double,
    val b1: Double,
    val b2: Double,
    val a1: Double,
    val a2: Double
)

data class HeadroomResult(
    val ceilingDb: Double,
    val maxEqBoostDb: Double,
    val safeMaxRawVol: Int,
    val isClipping: Boolean
)

object BiquadMath {
    const val DEFAULT_SAMPLE_RATE = 48000.0
    const val VOL_MIN_RAW = -9472
    const val VOL_MAX_RAW = 6440
    const val UNITS_PER_DB = 256
    const val MIN_FREQ = 20.0
    const val MAX_FREQ = 20000.0
    const val MIN_GAIN_DB = -10.0
    const val MAX_GAIN_DB = 10.0
    const val MIN_Q = 0.1
    const val MAX_Q = 18.0

    private val STANDARD_CHECK_FREQS = listOf(
        31.0, 63.0, 125.0, 250.0, 500.0,
        1000.0, 2000.0, 4000.0, 8000.0, 16000.0
    )

    private val LOG_SWEEP_FREQS: List<Double> = List(64) { index ->
        MIN_FREQ * (MAX_FREQ / MIN_FREQ).pow(index.toDouble() / 63.0)
    }

    fun calculateCoeffs(
        type: FilterType,
        freqHz: Double,
        q: Double,
        gainDb: Double,
        sampleRate: Double = DEFAULT_SAMPLE_RATE
    ): BiquadCoeffs {
        val f = freqHz.coerceAtLeast(1.0)
        val qv = q.coerceAtLeast(0.01)
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * f / sampleRate
        val sn = sin(w0)
        val cs = cos(w0)
        val alpha = sn / (2.0 * qv)

        val b0: Double
        val b1: Double
        val b2: Double
        val a0: Double
        val a1: Double
        val a2: Double

        when (type) {
            FilterType.PK -> {
                b0 = 1.0 + alpha * a
                b1 = -2.0 * cs
                b2 = 1.0 - alpha * a
                a0 = 1.0 + alpha / a
                a1 = -2.0 * cs
                a2 = 1.0 - alpha / a
            }
            FilterType.LS, FilterType.HS -> {
                val sqA = sqrt(a)
                val s = if (type == FilterType.HS) 1.0 else -1.0
                b0 = a * ((a + 1.0) + s * (a - 1.0) * cs + 2.0 * sqA * alpha)
                b1 = -s * 2.0 * a * ((a - 1.0) + s * (a + 1.0) * cs)
                b2 = a * ((a + 1.0) + s * (a - 1.0) * cs - 2.0 * sqA * alpha)
                a0 = (a + 1.0) - s * (a - 1.0) * cs + 2.0 * sqA * alpha
                a1 = s * 2.0 * ((a - 1.0) - s * (a + 1.0) * cs)
                a2 = (a + 1.0) - s * (a - 1.0) * cs - 2.0 * sqA * alpha
            }
        }

        return BiquadCoeffs(
            b0 = b0 / a0,
            b1 = b1 / a0,
            b2 = b2 / a0,
            a1 = a1 / a0,
            a2 = a2 / a0
        )
    }

    fun magnitudeDb(
        coeffs: BiquadCoeffs,
        freqHz: Double,
        sampleRate: Double = DEFAULT_SAMPLE_RATE
    ): Double {
        val w = 2.0 * PI * freqHz / sampleRate
        val cosW = cos(w)
        val sinW = sin(w)
        val cos2W = cos(2.0 * w)
        val sin2W = sin(2.0 * w)

        val numRe = coeffs.b0 + coeffs.b1 * cosW + coeffs.b2 * cos2W
        val numIm = -coeffs.b1 * sinW - coeffs.b2 * sin2W
        val denRe = 1.0 + coeffs.a1 * cosW + coeffs.a2 * cos2W
        val denIm = -coeffs.a1 * sinW - coeffs.a2 * sin2W

        val denMag2 = denRe * denRe + denIm * denIm
        if (denMag2 == 0.0) return 0.0
        val mag2 = (numRe * numRe + numIm * numIm) / denMag2
        return if (mag2 > 0.0) 10.0 * log10(mag2) else 0.0
    }

    fun combinedResponseDb(
        coeffsList: List<BiquadCoeffs>,
        freqHz: Double,
        preampDb: Double = 0.0
    ): Double {
        var total = preampDb
        for (c in coeffsList) {
            total += magnitudeDb(c, freqHz)
        }
        return total
    }

    fun calculateHeadroom(rawVol: Int, bands: List<EqBand>): HeadroomResult {
        val ceilingDb = (VOL_MAX_RAW - rawVol).toDouble() / UNITS_PER_DB
        val activeBands = bands.filter { it.enabled }
        val activeCoeffs = activeBands.map {
            calculateCoeffs(it.type, it.freq, it.q, it.gain)
        }

        var maxDb = 0.0
        if (activeCoeffs.isNotEmpty()) {
            val freqsToCheck = buildList {
                addAll(STANDARD_CHECK_FREQS)
                for (band in activeBands) {
                    add(band.freq.coerceIn(MIN_FREQ, MAX_FREQ))
                }
                addAll(LOG_SWEEP_FREQS)
            }
            for (freq in freqsToCheck) {
                val db = combinedResponseDb(activeCoeffs, freq)
                if (db > maxDb) maxDb = db
            }
        }

        val maxEqBoostDb = max(0.0, maxDb)
        val safeMaxRawVol = (VOL_MAX_RAW - (maxEqBoostDb * UNITS_PER_DB).toInt())
            .coerceIn(VOL_MIN_RAW, VOL_MAX_RAW)
        val isClipping = rawVol > safeMaxRawVol

        return HeadroomResult(
            ceilingDb = ceilingDb,
            maxEqBoostDb = maxEqBoostDb,
            safeMaxRawVol = safeMaxRawVol,
            isClipping = isClipping
        )
    }

    fun rawVolToPercent(rawVol: Int): Int {
        val normalized = (rawVol - VOL_MIN_RAW).toDouble() / (VOL_MAX_RAW - VOL_MIN_RAW)
        return (normalized * 100.0).toInt().coerceIn(0, 100)
    }

    fun percentToRawVol(percent: Int): Int {
        val clamped = percent.coerceIn(0, 100)
        val raw = VOL_MIN_RAW + (clamped / 100.0) * (VOL_MAX_RAW - VOL_MIN_RAW)
        return raw.toInt().coerceIn(VOL_MIN_RAW, VOL_MAX_RAW)
    }
}
