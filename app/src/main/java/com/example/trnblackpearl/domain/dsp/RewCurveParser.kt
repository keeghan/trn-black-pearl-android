package com.example.trnblackpearl.domain.dsp

import com.example.trnblackpearl.domain.model.CurvePoint
import kotlin.math.abs
import kotlin.math.max

object RewCurveParser {
    private val WHITESPACE_REGEX = Regex("""\s+""")

    fun parseAndNormalize(text: String, maxPoints: Int = 300): List<CurvePoint>? {
        val rawPoints = ArrayList<CurvePoint>()
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("*") || line.startsWith(";") || line.startsWith("#")) {
                continue
            }
            val parts = line.replace(',', ' ').split(WHITESPACE_REGEX)
            if (parts.size >= 2) {
                val freq = parts[0].toDoubleOrNull()
                val db = parts[1].toDoubleOrNull()
                if (freq != null && db != null && freq.isFinite() && db.isFinite()) {
                    rawPoints.add(CurvePoint(freq, db))
                }
            }
        }

        if (rawPoints.isEmpty()) return null

        val closestTo1k = rawPoints.minByOrNull { abs(it.freqHz - 1000.0) } ?: rawPoints.first()
        val offset = closestTo1k.db
        val normalized = rawPoints.map { CurvePoint(it.freqHz, it.db - offset) }

        return downsample(normalized, maxPoints)
    }

    private fun downsample(data: List<CurvePoint>, maxPoints: Int): List<CurvePoint> {
        if (maxPoints <= 0 || data.size <= maxPoints) return data
        val step = max(1, data.size / maxPoints)
        val result = ArrayList<CurvePoint>((data.size / step) + 2)
        var i = 0
        while (i < data.size) {
            result.add(data[i])
            i += step
        }
        val last = data.last()
        if (result.last() != last) {
            result.add(last)
        }
        return result
    }
}
