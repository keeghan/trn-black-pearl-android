package com.example.trnblackpearl.domain.model

import kotlinx.serialization.Serializable

enum class FilterType(val code: Int, val label: String) {
    PK(0x02, "PK"),
    LS(0x03, "LS"),
    HS(0x04, "HS");

    companion object {
        fun fromCode(code: Int): FilterType =
            entries.firstOrNull { it.code == code } ?: PK

        fun fromLabel(label: String): FilterType = when (label.uppercase()) {
            "LS", "LSC", "LSQ" -> LS
            "HS", "HSC", "HSQ" -> HS
            else -> PK
        }
    }
}

enum class DigitalFilter(val code: Int, val label: String, val description: String) {
    FAST_LL(
        code = 0x01,
        label = "FAST-LL",
        description = "Fast roll-off, Low Latency. Best for gaming."
    ),
    FAST_PC(
        code = 0x02,
        label = "Fast-PC (BEST)",
        description = "Fast roll-off, Phase Compensated. Recommended for general listening."
    ),
    SLOW_LL(
        code = 0x03,
        label = "Slow-LL",
        description = "Slow roll-off, Low Latency. Smoother treble transients."
    ),
    SLOW_PC(
        code = 0x04,
        label = "SLOW-PC",
        description = "Slow roll-off, Phase Compensated. Natural transient response."
    ),
    NOS(
        code = 0x05,
        label = "NOS",
        description = "Non-Oversampling. Purest signal path, high frequency roll-off."
    );

    companion object {
        fun fromCode(code: Int): DigitalFilter? =
            entries.firstOrNull { it.code == code }
    }
}

enum class GainMode(val code: Int, val label: String) {
    LOW(0x00, "LOW"),
    HIGH(0x01, "HIGH");

    companion object {
        fun fromCode(code: Int): GainMode? =
            entries.firstOrNull { it.code == code }
    }
}

enum class AmpTopology(val code: Int, val label: String) {
    CLASS_H(0x00, "CLASS H"),
    CLASS_AB(0x01, "CLASS AB");

    companion object {
        fun fromCode(code: Int): AmpTopology? =
            entries.firstOrNull { it.code == code }
    }
}

val DEFAULT_FREQS: List<Double> = listOf(
    31.0, 63.0, 125.0, 250.0, 500.0,
    1000.0, 2000.0, 4000.0, 8000.0, 20000.0
)

@Serializable
data class EqBand(
    val type: FilterType = FilterType.PK,
    val freq: Double = 1000.0,
    val q: Double = 1.0,
    val gain: Double = 0.0,
    val enabled: Boolean = true,
    val lockFreq: Boolean = false,
    val lockGain: Boolean = false,
    val lockQ: Boolean = false
)

fun defaultEqBands(): List<EqBand> =
    DEFAULT_FREQS.map { EqBand(freq = it) }

@Serializable
data class EqPreset(
    val name: String,
    val preamp: Double = 0.0,
    val filters: List<EqBand> = defaultEqBands()
) {
    companion object {
        const val NONE_PRESET_NAME = "None"

        fun createNone(): EqPreset = EqPreset(
            name = NONE_PRESET_NAME,
            preamp = 0.0,
            filters = defaultEqBands()
        )
    }
}

@Serializable
data class AppSettings(
    val balance: Int = 0,
    val lastPreset: Int = 0,
    val presets: List<EqPreset> = listOf(EqPreset.createNone())
)

data class HardwareInfo(
    val manufacturer: String = "N/A",
    val product: String = "N/A",
    val firmware: String = "N/A",
    val serialNumber: String = "Disconnected"
)

data class CurvePoint(
    val freqHz: Double,
    val db: Double
)

data class CurveVisibility(
    val eq: Boolean = true,
    val eqMeas: Boolean = true,
    val raw: Boolean = true,
    val target: Boolean = true,
    val ceiling: Boolean = true
)

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data class PermissionRequired(val deviceName: String) : ConnectionState
    data object Connecting : ConnectionState
    data object Syncing : ConnectionState
    data object Connected : ConnectionState
    data class Error(val message: String) : ConnectionState
}
