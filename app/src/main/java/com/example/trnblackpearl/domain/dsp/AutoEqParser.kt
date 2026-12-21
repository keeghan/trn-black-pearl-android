package com.example.trnblackpearl.domain.dsp

import com.example.trnblackpearl.domain.model.EqBand
import com.example.trnblackpearl.domain.model.EqPreset
import com.example.trnblackpearl.domain.model.FilterType
import com.example.trnblackpearl.domain.model.defaultEqBands
import java.util.Locale

data class ParsedAutoEq(
    val preamp: Double,
    val filters: List<EqBand>,
    val parsedFilterCount: Int
)

object AutoEqParser {
    private val PREAMP_REGEX = Regex("""Preamp:\s*([-+]?[\d.]+)""", RegexOption.IGNORE_CASE)
    private val TYPE_REGEX = Regex("""\b(PK|LSC|LSQ|LS|HSC|HSQ|HS)\b""", RegexOption.IGNORE_CASE)
    private val FC_REGEX = Regex("""Fc\s+([\d.]+)""", RegexOption.IGNORE_CASE)
    private val GAIN_REGEX = Regex("""Gain\s+([-+.\d]+)""", RegexOption.IGNORE_CASE)
    private val Q_REGEX = Regex("""Q\s+([\d.]+)""", RegexOption.IGNORE_CASE)

    fun parse(text: String, baseBands: List<EqBand> = defaultEqBands()): ParsedAutoEq {
        var preamp = 0.0
        val bands = baseBands.toMutableList()
        while (bands.size < 10) {
            bands.add(EqBand())
        }

        var idx = 0
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            if (line.contains("Preamp:", ignoreCase = true)) {
                PREAMP_REGEX.find(line)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { value ->
                    preamp = value.coerceIn(-16.0, 6.0)
                }
                continue
            }

            if (line.contains("Filter", ignoreCase = true) && idx < 10) {
                val current = bands[idx]
                val enabled = Regex("""\bON\b""", RegexOption.IGNORE_CASE).containsMatchIn(line)
                val typeMatch = TYPE_REGEX.find(line)?.groupValues?.getOrNull(1)
                val type = typeMatch?.let { FilterType.fromLabel(it) } ?: current.type
                val freq = FC_REGEX.find(line)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                    ?.coerceIn(BiquadMath.MIN_FREQ, BiquadMath.MAX_FREQ) ?: current.freq
                val gain = GAIN_REGEX.find(line)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                    ?.coerceIn(BiquadMath.MIN_GAIN_DB, BiquadMath.MAX_GAIN_DB) ?: current.gain
                val q = Q_REGEX.find(line)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                    ?.coerceIn(BiquadMath.MIN_Q, BiquadMath.MAX_Q) ?: current.q

                bands[idx] = current.copy(
                    enabled = enabled,
                    type = type,
                    freq = freq,
                    gain = gain,
                    q = q
                )
                idx++
            }
        }

        return ParsedAutoEq(
            preamp = preamp,
            filters = bands.take(10),
            parsedFilterCount = idx
        )
    }

    fun export(preset: EqPreset): String = buildString {
        appendLine(String.format(Locale.US, "Preamp: %.1f dB", preset.preamp))
        preset.filters.take(10).forEachIndexed { index, band ->
            val state = if (band.enabled) "ON" else "OFF"
            appendLine(
                String.format(
                    Locale.US,
                    "Filter %d: %s %s Fc %.1f Hz Gain %.1f dB Q %.2f",
                    index + 1,
                    state,
                    band.type.label,
                    band.freq,
                    band.gain,
                    band.q
                )
            )
        }
    }
}
