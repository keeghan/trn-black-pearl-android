package com.example.trnblackpearl.data.repository

import com.example.trnblackpearl.domain.model.AppSettings
import com.example.trnblackpearl.domain.model.EqPreset
import com.example.trnblackpearl.domain.model.defaultEqBands
import kotlinx.serialization.json.Json
import java.io.File

interface SettingsRepository {
    fun load(): AppSettings
    fun save(settings: AppSettings)
}

class FileSettingsRepository(
    filesDir: File
) : SettingsRepository {

    private val settingsFile = File(filesDir, SETTINGS_FILE_NAME)
    private val tempFile = File(filesDir, "$SETTINGS_FILE_NAME.tmp")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    override fun load(): AppSettings {
        if (!settingsFile.exists()) return AppSettings()
        return runCatching {
            val raw = settingsFile.readText(Charsets.UTF_8)
            val parsed = json.decodeFromString(AppSettings.serializer(), raw)
            normalize(parsed)
        }.getOrElse {
            AppSettings()
        }
    }

    override fun save(settings: AppSettings) {
        val normalized = normalize(settings)
        runCatching {
            settingsFile.parentFile?.mkdirs()
            val encoded = json.encodeToString(AppSettings.serializer(), normalized)
            tempFile.writeText(encoded, Charsets.UTF_8)
            if (settingsFile.exists()) {
                settingsFile.delete()
            }
            if (!tempFile.renameTo(settingsFile)) {
                settingsFile.writeText(encoded, Charsets.UTF_8)
                tempFile.delete()
            }
        }
    }

    private fun normalize(settings: AppSettings): AppSettings {
        val defaults = defaultEqBands()
        val migratedPresets = settings.presets.map { preset ->
            val renamed = if (preset.name == "Default") EqPreset.NONE_PRESET_NAME else preset.name
            val fixedFilters = if (preset.filters.size == 10) {
                preset.filters
            } else {
                List(10) { idx -> preset.filters.getOrNull(idx) ?: defaults[idx] }
            }
            preset.copy(name = renamed, filters = fixedFilters)
        }.toMutableList()

        if (migratedPresets.none { it.name == EqPreset.NONE_PRESET_NAME }) {
            migratedPresets.add(0, EqPreset.createNone())
        }

        val lastPreset = settings.lastPreset.coerceIn(0, migratedPresets.lastIndex)
        return settings.copy(
            balance = settings.balance.coerceIn(-15, 15),
            lastPreset = lastPreset,
            presets = migratedPresets
        )
    }

    companion object {
        private const val SETTINGS_FILE_NAME = "settings.json"
    }
}
