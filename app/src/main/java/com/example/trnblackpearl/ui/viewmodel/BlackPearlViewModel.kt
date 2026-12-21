package com.example.trnblackpearl.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.trnblackpearl.data.repository.BlackPearlRepository
import com.example.trnblackpearl.data.repository.FileSettingsRepository
import com.example.trnblackpearl.data.repository.SettingsRepository
import com.example.trnblackpearl.data.usb.AndroidUsbBlackPearlTransport
import com.example.trnblackpearl.data.usb.BlackPearlTransport
import com.example.trnblackpearl.domain.dsp.AutoEqParser
import com.example.trnblackpearl.domain.dsp.BiquadMath
import com.example.trnblackpearl.domain.dsp.HeadroomResult
import com.example.trnblackpearl.domain.dsp.PresetMatcher
import com.example.trnblackpearl.domain.dsp.RewCurveParser
import com.example.trnblackpearl.domain.model.AmpTopology
import com.example.trnblackpearl.domain.model.AppSettings
import com.example.trnblackpearl.domain.model.ConnectionState
import com.example.trnblackpearl.domain.model.CurvePoint
import com.example.trnblackpearl.domain.model.CurveVisibility
import com.example.trnblackpearl.domain.model.DigitalFilter
import com.example.trnblackpearl.domain.model.EqBand
import com.example.trnblackpearl.domain.model.EqPreset
import com.example.trnblackpearl.domain.model.FilterType
import com.example.trnblackpearl.domain.model.GainMode
import com.example.trnblackpearl.domain.model.HardwareInfo
import com.example.trnblackpearl.domain.model.defaultEqBands
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class BlackPearlUiState(
    val connectionState: ConnectionState = ConnectionState.Disconnected,
    val isSyncing: Boolean = false,
    val hardwareInfo: HardwareInfo = HardwareInfo(),
    val isSerialHidden: Boolean = true,
    val micGainDb: Int = 0,
    val rawVolume: Int = BiquadMath.percentToRawVol(50),
    val volumePercent: Int = 50,
    val balance: Int = 0,
    val digitalFilter: DigitalFilter = DigitalFilter.FAST_PC,
    val gainMode: GainMode = GainMode.LOW,
    val ampTopology: AmpTopology = AmpTopology.CLASS_H,
    val presets: List<EqPreset> = listOf(EqPreset.createNone()),
    val selectedPresetIndex: Int = 0,
    val activeBandIndex: Int = 0,
    val isListView: Boolean = false,
    val headroom: HeadroomResult = BiquadMath.calculateHeadroom(
        BiquadMath.percentToRawVol(50),
        defaultEqBands()
    ),
    val targetCurve: List<CurvePoint>? = null,
    val measurementCurve: List<CurvePoint>? = null,
    val curveVisibility: CurveVisibility = CurveVisibility()
) {
    val controlsEnabled: Boolean
        get() = connectionState is ConnectionState.Connected && !isSyncing

    val currentPreset: EqPreset
        get() = presets.getOrElse(selectedPresetIndex) {
            presets.firstOrNull() ?: EqPreset.createNone()
        }
}

sealed interface UiEvent {
    data class ShowMessage(val text: String, val isError: Boolean = false) : UiEvent
}

class BlackPearlViewModel(
    private val transport: BlackPearlTransport,
    private val repository: BlackPearlRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val initialSettings = settingsRepository.load()
    private val initialPresetIndex = initialSettings.lastPreset.coerceIn(0, initialSettings.presets.lastIndex)
    private val initialRawVol = BiquadMath.percentToRawVol(50)

    private val _uiState = MutableStateFlow(
        BlackPearlUiState(
            balance = initialSettings.balance,
            presets = initialSettings.presets,
            selectedPresetIndex = initialPresetIndex,
            rawVolume = initialRawVol,
            volumePercent = 50,
            headroom = BiquadMath.calculateHeadroom(
                initialRawVol,
                initialSettings.presets[initialPresetIndex].filters
            )
        )
    )
    val uiState: StateFlow<BlackPearlUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var wasConnected = false

    init {
        viewModelScope.launch {
            transport.connectionState.collect { state ->
                _uiState.update { it.copy(connectionState = state) }
                when (state) {
                    is ConnectionState.Connected -> {
                        wasConnected = true
                        refresh()
                    }
                    is ConnectionState.Disconnected -> {
                        if (wasConnected) {
                            wasConnected = false
                            _events.tryEmit(UiEvent.ShowMessage("Disconnected", isError = true))
                        }
                        _uiState.update {
                            it.copy(
                                isSyncing = false,
                                hardwareInfo = HardwareInfo()
                            )
                        }
                    }
                    is ConnectionState.Error -> {
                        _uiState.update { it.copy(isSyncing = false) }
                        _events.tryEmit(UiEvent.ShowMessage(state.message, isError = true))
                    }
                    else -> Unit
                }
            }
        }

        viewModelScope.launch {
            transport.hardwareInfo.collect { info ->
                if (info != null) {
                    _uiState.update { current ->
                        current.copy(
                            hardwareInfo = info.copy(
                                firmware = if (info.firmware == "Loading..." && current.hardwareInfo.firmware != "N/A") {
                                    current.hardwareInfo.firmware
                                } else {
                                    info.firmware
                                }
                            )
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            repository.hardwareVolumeChanges.collect { newRawVol ->
                _uiState.update { state ->
                    val headroom = BiquadMath.calculateHeadroom(newRawVol, state.currentPreset.filters)
                    state.copy(
                        rawVolume = newRawVol,
                        volumePercent = BiquadMath.rawVolToPercent(newRawVol),
                        headroom = headroom
                    )
                }
            }
        }

        transport.scanAndConnect()
    }

    fun setForeground(isForeground: Boolean) {
        repository.setForegroundPolling(isForeground)
        if (isForeground && _uiState.value.connectionState !is ConnectionState.Connected) {
            transport.scanAndConnect()
        }
    }

    fun onUsbDeviceAttached() {
        transport.scanAndConnect()
    }

    fun scanAndConnect() {
        transport.scanAndConnect()
    }

    fun requestUsbPermission() {
        transport.requestPermission()
    }

    fun toggleSerialVisibility() {
        _uiState.update { it.copy(isSerialHidden = !it.isSerialHidden) }
    }

    fun toggleViewMode() {
        _uiState.update { it.copy(isListView = !it.isListView) }
    }

    fun selectActiveBand(index: Int) {
        if (index in 0..9) {
            _uiState.update { it.copy(activeBandIndex = index) }
        }
    }

    fun toggleCurveVisibility(key: String) {
        _uiState.update { state ->
            val v = state.curveVisibility
            val updated = when (key) {
                "eq" -> v.copy(eq = !v.eq)
                "eq_meas" -> v.copy(eqMeas = !v.eqMeas)
                "raw" -> v.copy(raw = !v.raw)
                "target" -> v.copy(target = !v.target)
                "ceiling" -> v.copy(ceiling = !v.ceiling)
                else -> v
            }
            state.copy(curveVisibility = updated)
        }
    }

    fun refresh() {
        if (_uiState.value.connectionState !is ConnectionState.Connected || _uiState.value.isSyncing) {
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            try {
                val snapshot = repository.syncAll() ?: return@launch
                _uiState.update { state ->
                    val presets = state.presets.toMutableList()
                    val matchedIndex = PresetMatcher.findMatchingPresetIndex(snapshot.peqBands, presets)

                    val selectedIndex = if (matchedIndex != -1) {
                        matchedIndex
                    } else {
                        val noneIdx = presets.indexOfFirst { it.name == EqPreset.NONE_PRESET_NAME }
                            .takeIf { it >= 0 } ?: 0
                        val nonePreset = presets[noneIdx]
                        val updatedFilters = nonePreset.filters.mapIndexed { i, band ->
                            val hw = snapshot.peqBands[i]
                            if (hw != null) {
                                band.copy(
                                    freq = hw.freq,
                                    gain = hw.gain,
                                    q = hw.q,
                                    type = hw.type,
                                    enabled = hw.gain != 0.0
                                )
                            } else {
                                band
                            }
                        }
                        presets[noneIdx] = nonePreset.copy(
                            preamp = snapshot.preampByte?.toDouble() ?: nonePreset.preamp,
                            filters = updatedFilters
                        )
                        noneIdx
                    }

                    val newRawVol = snapshot.rawVolume ?: state.rawVolume
                    val activeFilters = presets[selectedIndex].filters
                    val headroom = BiquadMath.calculateHeadroom(newRawVol, activeFilters)

                    val newHwInfo = state.hardwareInfo.copy(
                        firmware = snapshot.firmware
                    )

                    state.copy(
                        isSyncing = false,
                        hardwareInfo = newHwInfo,
                        micGainDb = snapshot.micGainDb ?: state.micGainDb,
                        rawVolume = newRawVol,
                        volumePercent = BiquadMath.rawVolToPercent(newRawVol),
                        balance = snapshot.balance,
                        digitalFilter = snapshot.digitalFilter ?: state.digitalFilter,
                        gainMode = snapshot.gainMode ?: state.gainMode,
                        ampTopology = snapshot.ampTopology ?: state.ampTopology,
                        presets = presets,
                        selectedPresetIndex = selectedIndex,
                        headroom = headroom
                    )
                }
                persistSettings()
            } finally {
                _uiState.update { it.copy(isSyncing = false) }
            }
        }
    }

    fun onVolumePercentChanged(percent: Int) {
        val clampedPct = percent.coerceIn(0, 100)
        val newRawVol = BiquadMath.percentToRawVol(clampedPct)
        _uiState.update { state ->
            val headroom = BiquadMath.calculateHeadroom(newRawVol, state.currentPreset.filters)
            state.copy(
                rawVolume = newRawVol,
                volumePercent = BiquadMath.rawVolToPercent(newRawVol),
                headroom = headroom
            )
        }
        repository.queueVolumeWrite(newRawVol)
    }

    fun onBalanceChanged(balance: Int) {
        val clamped = balance.coerceIn(-15, 15)
        _uiState.update { it.copy(balance = clamped) }
        persistSettings()
        viewModelScope.launch {
            repository.writeBalance(clamped)
        }
    }

    fun onMicGainChanged(gainDb: Int) {
        val clamped = gainDb.coerceIn(-15, 15)
        _uiState.update { it.copy(micGainDb = clamped) }
        viewModelScope.launch {
            repository.writeMicGain(clamped)
        }
    }

    fun onDigitalFilterSelected(filter: DigitalFilter) {
        _uiState.update { it.copy(digitalFilter = filter) }
        viewModelScope.launch {
            repository.writeDigitalFilter(filter)
        }
    }

    fun onGainModeSelected(mode: GainMode) {
        _uiState.update { it.copy(gainMode = mode) }
        viewModelScope.launch {
            repository.writeGainMode(mode)
        }
    }

    fun onAmpTopologySelected(topology: AmpTopology) {
        _uiState.update { it.copy(ampTopology = topology) }
        viewModelScope.launch {
            repository.writeAmpTopology(topology)
        }
    }

    fun updateBand(index: Int, transform: (EqBand) -> EqBand) {
        if (index !in 0..9) return
        var updatedBand: EqBand? = null
        var autoLeveledRawVol: Int? = null

        _uiState.update { state ->
            val presets = state.presets.toMutableList()
            val preset = state.currentPreset
            val filters = preset.filters.toMutableList()
            val newBand = transform(filters[index])
            filters[index] = newBand
            updatedBand = newBand
            presets[state.selectedPresetIndex] = preset.copy(filters = filters)

            val rawHeadroom = BiquadMath.calculateHeadroom(state.rawVolume, filters)
            val finalRawVol = if (state.rawVolume > rawHeadroom.safeMaxRawVol) {
                autoLeveledRawVol = rawHeadroom.safeMaxRawVol
                rawHeadroom.safeMaxRawVol
            } else {
                state.rawVolume
            }
            val finalHeadroom = BiquadMath.calculateHeadroom(finalRawVol, filters)

            state.copy(
                presets = presets,
                rawVolume = finalRawVol,
                volumePercent = BiquadMath.rawVolToPercent(finalRawVol),
                headroom = finalHeadroom
            )
        }

        updatedBand?.let { repository.queueBandWrite(index, it) }
        autoLeveledRawVol?.let { repository.queueVolumeWrite(it) }
        persistSettings()
    }

    fun onBandDragged(index: Int, freqHz: Double, gainDb: Double) {
        updateBand(index) { band ->
            band.copy(
                freq = if (band.lockFreq) band.freq else freqHz.coerceIn(BiquadMath.MIN_FREQ, BiquadMath.MAX_FREQ),
                gain = if (band.lockGain) band.gain else (((gainDb * 10.0).roundToInt()) / 10.0)
                    .coerceIn(BiquadMath.MIN_GAIN_DB, BiquadMath.MAX_GAIN_DB)
            )
        }
    }

    fun onBandQChanged(index: Int, q: Double) {
        updateBand(index) { band ->
            if (band.lockQ) {
                band
            } else {
                val rounded = ((q * 100.0).roundToInt()) / 100.0
                band.copy(q = rounded.coerceIn(BiquadMath.MIN_Q, BiquadMath.MAX_Q))
            }
        }
    }

    fun onBandTypeChanged(index: Int, type: FilterType) {
        updateBand(index) { it.copy(type = type) }
    }

    fun onBandEnabledChanged(index: Int, enabled: Boolean) {
        updateBand(index) { it.copy(enabled = enabled) }
    }

    fun onBandLockChanged(
        index: Int,
        lockFreq: Boolean? = null,
        lockGain: Boolean? = null,
        lockQ: Boolean? = null
    ) {
        updateBand(index) { band ->
            band.copy(
                lockFreq = lockFreq ?: band.lockFreq,
                lockGain = lockGain ?: band.lockGain,
                lockQ = lockQ ?: band.lockQ
            )
        }
    }

    fun selectPreset(index: Int) {
        val state = _uiState.value
        if (index !in state.presets.indices) return
        var autoLeveledRawVol: Int? = null
        var bandsToSend: List<EqBand> = emptyList()

        _uiState.update { current ->
            val filters = current.presets[index].filters
            bandsToSend = filters
            val rawHeadroom = BiquadMath.calculateHeadroom(current.rawVolume, filters)
            val finalRawVol = if (current.rawVolume > rawHeadroom.safeMaxRawVol) {
                autoLeveledRawVol = rawHeadroom.safeMaxRawVol
                rawHeadroom.safeMaxRawVol
            } else {
                current.rawVolume
            }
            val finalHeadroom = BiquadMath.calculateHeadroom(finalRawVol, filters)
            current.copy(
                selectedPresetIndex = index,
                rawVolume = finalRawVol,
                volumePercent = BiquadMath.rawVolToPercent(finalRawVol),
                headroom = finalHeadroom
            )
        }

        autoLeveledRawVol?.let { repository.queueVolumeWrite(it) }
        bandsToSend.forEachIndexed { idx, band ->
            repository.queueBandWrite(idx, band)
        }
        persistSettings()
    }

    fun createPreset(rawName: String): Boolean {
        val name = rawName.trim()
        if (name.isEmpty()) {
            _events.tryEmit(UiEvent.ShowMessage("Preset name cannot be empty.", isError = true))
            return false
        }
        if (_uiState.value.presets.any { it.name.equals(name, ignoreCase = false) }) {
            _events.tryEmit(UiEvent.ShowMessage("Preset '$name' already exists.", isError = true))
            return false
        }

        val newPreset = EqPreset(name = name, preamp = 0.0, filters = defaultEqBands())
        _uiState.update { state ->
            val updated = state.presets + newPreset
            state.copy(
                presets = updated,
                selectedPresetIndex = updated.lastIndex,
                headroom = BiquadMath.calculateHeadroom(state.rawVolume, newPreset.filters)
            )
        }
        persistSettings()
        newPreset.filters.forEachIndexed { idx, band ->
            repository.queueBandWrite(idx, band)
        }
        _events.tryEmit(UiEvent.ShowMessage("Preset '$name' created."))
        return true
    }

    fun deleteCurrentPreset() {
        val state = _uiState.value
        val current = state.currentPreset
        if (current.name == EqPreset.NONE_PRESET_NAME) {
            _events.tryEmit(UiEvent.ShowMessage("The 'None' preset cannot be deleted.", isError = true))
            return
        }

        _uiState.update { s ->
            val updated = s.presets.toMutableList().apply { removeAt(s.selectedPresetIndex) }
            val nextIdx = updated.indexOfFirst { it.name == EqPreset.NONE_PRESET_NAME }.coerceAtLeast(0)
            s.copy(
                presets = updated,
                selectedPresetIndex = nextIdx,
                headroom = BiquadMath.calculateHeadroom(s.rawVolume, updated[nextIdx].filters)
            )
        }
        persistSettings()
        _events.tryEmit(UiEvent.ShowMessage("Preset '${current.name}' deleted."))
    }

    fun resetEqFlat() {
        var flatFilters: List<EqBand> = emptyList()
        _uiState.update { state ->
            val presets = state.presets.toMutableList()
            val current = state.currentPreset
            val resetFilters = current.filters.map { band ->
                band.copy(gain = 0.0, enabled = true, q = 1.0, type = FilterType.PK)
            }
            flatFilters = resetFilters
            presets[state.selectedPresetIndex] = current.copy(
                preamp = 0.0,
                filters = resetFilters
            )
            state.copy(
                presets = presets,
                headroom = BiquadMath.calculateHeadroom(state.rawVolume, resetFilters)
            )
        }
        flatFilters.forEachIndexed { idx, band ->
            repository.queueBandWrite(idx, band)
        }
        repository.queueVolumeWrite(_uiState.value.rawVolume)
        persistSettings()
    }

    fun factoryReset() {
        viewModelScope.launch {
            _uiState.update { state ->
                val presets = state.presets.toMutableList()
                val current = state.currentPreset
                val flatFilters = defaultEqBands()
                presets[state.selectedPresetIndex] = current.copy(preamp = 0.0, filters = flatFilters)
                state.copy(
                    balance = 0,
                    digitalFilter = DigitalFilter.FAST_PC,
                    gainMode = GainMode.LOW,
                    ampTopology = AmpTopology.CLASS_H,
                    micGainDb = 0,
                    presets = presets,
                    headroom = BiquadMath.calculateHeadroom(state.rawVolume, flatFilters)
                )
            }
            persistSettings()
            repository.factoryReset()
            _events.tryEmit(UiEvent.ShowMessage("All settings, including Mic Gain, restored to defaults."))
        }
    }

    fun importMeasurement(content: String) {
        val curve = RewCurveParser.parseAndNormalize(content)
        if (curve == null) {
            _events.tryEmit(UiEvent.ShowMessage("No valid frequency/dB data found.", isError = true))
            return
        }
        _uiState.update { it.copy(measurementCurve = curve) }
        _events.tryEmit(UiEvent.ShowMessage("Loaded measurement curve (${curve.size} points)."))
    }

    fun importTargetCurve(content: String) {
        val curve = RewCurveParser.parseAndNormalize(content)
        if (curve == null) {
            _events.tryEmit(UiEvent.ShowMessage("No valid frequency/dB data found.", isError = true))
            return
        }
        _uiState.update { it.copy(targetCurve = curve) }
        _events.tryEmit(UiEvent.ShowMessage("Loaded target curve (${curve.size} points)."))
    }

    fun importAutoEq(content: String) {
        val base = _uiState.value.currentPreset.filters
        val parsed = AutoEqParser.parse(content, base)
        if (parsed.parsedFilterCount == 0) {
            _events.tryEmit(UiEvent.ShowMessage("No valid AutoEQ filters found.", isError = true))
            return
        }

        var autoLeveledRawVol: Int? = null
        _uiState.update { state ->
            val presets = state.presets.toMutableList()
            val current = state.currentPreset
            presets[state.selectedPresetIndex] = current.copy(
                preamp = parsed.preamp,
                filters = parsed.filters
            )
            val rawHeadroom = BiquadMath.calculateHeadroom(state.rawVolume, parsed.filters)
            val finalRawVol = if (state.rawVolume > rawHeadroom.safeMaxRawVol) {
                autoLeveledRawVol = rawHeadroom.safeMaxRawVol
                rawHeadroom.safeMaxRawVol
            } else {
                state.rawVolume
            }
            val finalHeadroom = BiquadMath.calculateHeadroom(finalRawVol, parsed.filters)
            state.copy(
                presets = presets,
                rawVolume = finalRawVol,
                volumePercent = BiquadMath.rawVolToPercent(finalRawVol),
                headroom = finalHeadroom
            )
        }

        parsed.filters.forEachIndexed { idx, band ->
            repository.queueBandWrite(idx, band)
        }
        autoLeveledRawVol?.let { repository.queueVolumeWrite(it) }
        persistSettings()
        _events.tryEmit(UiEvent.ShowMessage("AutoEQ settings applied and saved."))
    }

    fun buildAutoEqExportText(): String = AutoEqParser.export(_uiState.value.currentPreset)

    fun notifyMessage(text: String, isError: Boolean = false) {
        _events.tryEmit(UiEvent.ShowMessage(text, isError = isError))
    }

    private fun persistSettings() {
        val s = _uiState.value
        settingsRepository.save(
            AppSettings(
                balance = s.balance,
                lastPreset = s.selectedPresetIndex,
                presets = s.presets
            )
        )
    }

    override fun onCleared() {
        repository.close()
        transport.release()
        super.onCleared()
    }
}

class BlackPearlViewModelFactory(
    private val context: Context
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        val appContext = context.applicationContext
        val transport = AndroidUsbBlackPearlTransport(appContext)
        val repository = BlackPearlRepository(transport)
        val settingsRepository = FileSettingsRepository(appContext.filesDir)
        return BlackPearlViewModel(
            transport = transport,
            repository = repository,
            settingsRepository = settingsRepository
        ) as T
    }
}
