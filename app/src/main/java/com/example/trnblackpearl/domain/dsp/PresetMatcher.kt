package com.example.trnblackpearl.domain.dsp

import com.example.trnblackpearl.domain.model.EqBand
import com.example.trnblackpearl.domain.model.EqPreset
import com.example.trnblackpearl.domain.model.FilterType
import kotlin.math.abs

object PresetMatcher {
    fun findMatchingPresetIndex(
        hardwareBands: Map<Int, EqBand>,
        presets: List<EqPreset>
    ): Int {
        for ((idx, preset) in presets.withIndex()) {
            if (preset.name == EqPreset.NONE_PRESET_NAME) continue
            if (preset.filters.size < 10) continue

            var match = true
            for (i in 0 until 10) {
                val pf = hardwareBands[i]
                val sf = preset.filters[i]

                val pg = pf?.gain ?: 0.0
                val sg = if (sf.enabled) sf.gain else 0.0

                if (abs(pg - sg) > 0.1) {
                    match = false
                    break
                }

                if (abs(pg) > 0.1 || abs(sg) > 0.1) {
                    val hwFreq = pf?.freq ?: 1000.0
                    val hwQ = pf?.q ?: 1.0
                    val hwType = pf?.type ?: FilterType.PK
                    if (abs(hwFreq - sf.freq) > 1.0) {
                        match = false
                        break
                    }
                    if (abs(hwQ - sf.q) > 0.05) {
                        match = false
                        break
                    }
                    if (hwType != sf.type) {
                        match = false
                        break
                    }
                }
            }

            if (match) return idx
        }
        return -1
    }
}
