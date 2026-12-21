package com.example.trnblackpearl

import com.example.trnblackpearl.domain.dsp.AutoEqParser
import com.example.trnblackpearl.domain.dsp.PresetMatcher
import com.example.trnblackpearl.domain.dsp.RewCurveParser
import com.example.trnblackpearl.domain.model.EqBand
import com.example.trnblackpearl.domain.model.EqPreset
import com.example.trnblackpearl.domain.model.FilterType
import com.example.trnblackpearl.domain.model.defaultEqBands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParsersAndMatcherTest {

    @Test
    fun autoEqParseAndExportRoundTripWithClamping() {
        val sample = """
            Preamp: -4.2 dB
            Filter 1: ON LS Fc 105 Hz Gain 14.0 dB Q 0.71
            Filter 2: ON PK Fc 1000 Hz Gain -2.5 dB Q 2.00
            Filter 3: OFF HS Fc 10000 Hz Gain 3.0 dB Q 0.80
        """.trimIndent()

        val parsed = AutoEqParser.parse(sample)
        assertEquals(-4.2, parsed.preamp, 1e-6)
        assertEquals(3, parsed.parsedFilterCount)
        assertEquals(FilterType.LS, parsed.filters[0].type)
        assertEquals(10.0, parsed.filters[0].gain, 1e-6) // clamped from 14.0
        assertEquals(true, parsed.filters[0].enabled)
        assertEquals(FilterType.PK, parsed.filters[1].type)
        assertEquals(-2.5, parsed.filters[1].gain, 1e-6)
        assertEquals(false, parsed.filters[2].enabled)

        val exported = AutoEqParser.export(EqPreset("Test", parsed.preamp, parsed.filters))
        assertTrue(exported.contains("Preamp: -4.2 dB"))
        assertTrue(exported.contains("Filter 1: ON LS Fc 105.0 Hz Gain 10.0 dB Q 0.71"))
        assertTrue(exported.contains("Filter 3: OFF HS Fc 10000.0 Hz Gain 3.0 dB Q 0.80"))
    }

    @Test
    fun rewCurveParserSkipsCommentsNormalizesAt1kAndDownsamples() {
        val sb = StringBuilder()
        sb.appendLine("* REW Measurement")
        sb.appendLine("; Comment line")
        sb.appendLine("# Hash comment")
        for (i in 1..600) {
            val freq = 20.0 + i * 33.0
            val db = if (kotlin.math.abs(freq - 1000.0) < 20.0) 80.0 else 75.0
            sb.appendLine("$freq,$db")
        }

        val curve = RewCurveParser.parseAndNormalize(sb.toString(), maxPoints = 300)
        assertNotNull(curve)
        assertTrue(curve!!.size <= 302)
        val near1k = curve.minByOrNull { kotlin.math.abs(it.freqHz - 1000.0) }!!
        assertEquals(0.0, near1k.db, 5.1)
    }

    @Test
    fun presetMatcherSkipsNoneAndMatchesActiveBands() {
        val bassBands = defaultEqBands().toMutableList()
        bassBands[0] = EqBand(type = FilterType.LS, freq = 105.0, q = 0.71, gain = 4.0, enabled = true)
        bassBands[1] = EqBand(type = FilterType.PK, freq = 250.0, q = 1.0, gain = 5.0, enabled = false) // disabled = 0 dB

        val presets = listOf(
            EqPreset.createNone(),
            EqPreset("Bass Boost", 0.0, bassBands)
        )

        val hwBands = defaultEqBands().mapIndexed { idx, band ->
            idx to if (idx == 0) {
                EqBand(type = FilterType.LS, freq = 105.0, q = 0.72, gain = 4.0, enabled = true)
            } else {
                band.copy(gain = 0.0)
            }
        }.toMap()

        assertEquals(1, PresetMatcher.findMatchingPresetIndex(hwBands, presets))
        assertEquals(-1, PresetMatcher.findMatchingPresetIndex(emptyMap(), presets))
    }
}
