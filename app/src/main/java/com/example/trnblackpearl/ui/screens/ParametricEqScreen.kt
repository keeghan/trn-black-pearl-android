package com.example.trnblackpearl.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.trnblackpearl.domain.dsp.BiquadMath
import com.example.trnblackpearl.domain.model.ConnectionState
import com.example.trnblackpearl.domain.model.EqBand
import com.example.trnblackpearl.domain.model.EqPreset
import com.example.trnblackpearl.domain.model.FilterType
import com.example.trnblackpearl.ui.components.CreatePresetDialog
import com.example.trnblackpearl.ui.components.DeletePresetDialog
import com.example.trnblackpearl.ui.components.EqGraphCard
import com.example.trnblackpearl.ui.components.MasterVolumeCard
import com.example.trnblackpearl.ui.components.PanelCard
import com.example.trnblackpearl.ui.theme.TrnBlackPearlTheme
import com.example.trnblackpearl.ui.viewmodel.BlackPearlUiState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun ParametricEqScreen(
    uiState: BlackPearlUiState,
    onToggleViewMode: () -> Unit,
    onSelectPreset: (Int) -> Unit,
    onCreatePreset: (String) -> Boolean,
    onDeletePreset: () -> Unit,
    onFlatEq: () -> Unit,
    onImportMeasurement: () -> Unit,
    onImportTarget: () -> Unit,
    onImportAutoEq: () -> Unit,
    onExportAutoEq: () -> Unit,
    onVolumePercentChanged: (Int) -> Unit,
    onSelectBand: (Int) -> Unit,
    onBandDragged: (Int, Double, Double) -> Unit,
    onBandQChanged: (Int, Double) -> Unit,
    onBandTypeChanged: (Int, FilterType) -> Unit,
    onBandEnabledChanged: (Int, Boolean) -> Unit,
    onBandLockChanged: (Int, Boolean?, Boolean?, Boolean?) -> Unit,
    onToggleLegend: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val enabled = uiState.controlsEnabled
    val preset = uiState.currentPreset
    var showCreateDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    if (showCreateDialog) {
        CreatePresetDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = onCreatePreset
        )
    }
    if (showDeleteDialog) {
        DeletePresetDialog(
            presetName = preset.name,
            onDismiss = { showDeleteDialog = false },
            onConfirm = onDeletePreset
        )
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
        // Row 1: Title, View Toggle, Flat EQ
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Parametric EQ",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = onToggleViewMode,
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(if (uiState.isListView) "Graph View" else "List View")
            }
            OutlinedButton(
                onClick = onFlatEq,
                enabled = enabled,
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("Flat EQ")
            }
        }

        // Row 2: Preset selector, Add, Delete
        PresetSelectorRow(
            presets = uiState.presets,
            selectedIndex = uiState.selectedPresetIndex,
            enabled = enabled,
            onSelectPreset = onSelectPreset,
            onAddClick = { showCreateDialog = true },
            onDeleteClick = { showDeleteDialog = true }
        )

        // Row 3: File I/O actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IoActionChip(
                label = "Measurement",
                icon = Icons.Outlined.Mic,
                enabled = enabled,
                onClick = onImportMeasurement
            )
            IoActionChip(
                label = "Target Curve",
                icon = Icons.Outlined.PushPin,
                enabled = enabled,
                onClick = onImportTarget
            )
            Text(
                text = "AutoEQ:",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
            IoActionChip(
                label = "Import",
                icon = Icons.Outlined.Download,
                enabled = enabled,
                onClick = onImportAutoEq
            )
            IoActionChip(
                label = "Export",
                icon = Icons.Outlined.Upload,
                enabled = enabled,
                onClick = onExportAutoEq
            )
        }

        // Master Volume Card
        MasterVolumeCard(
            title = "Master Volume",
            volumePercent = uiState.volumePercent,
            isClipping = uiState.headroom.isClipping,
            enabled = enabled,
            warningText = "Clipping Risk!",
            onVolumeChanged = onVolumePercentChanged
        )

        if (!uiState.isListView) {
            // GRAPH VIEW
            EqGraphCard(
                filters = preset.filters,
                activeBandIndex = uiState.activeBandIndex,
                headroom = uiState.headroom,
                targetCurve = uiState.targetCurve,
                measurementCurve = uiState.measurementCurve,
                visibility = uiState.curveVisibility,
                enabled = enabled,
                onBandSelected = onSelectBand,
                onBandDragged = onBandDragged,
                onBandQChanged = onBandQChanged,
                onToggleLegend = onToggleLegend,
                modifier = if (isWide) {
                    Modifier
                        .fillMaxWidth()
                        .height(400.dp)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                }
            )

            // Quick band selector chips (1..10)
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(preset.filters) { idx, band ->
                    val isActive = idx == uiState.activeBandIndex
                    val hasBoostOrCut = band.enabled && abs(band.gain) >= 0.1
                    FilterChip(
                        selected = isActive,
                        onClick = { onSelectBand(idx) },
                        label = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${idx + 1}")
                                if (hasBoostOrCut) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }
                            }
                        }
                    )
                }
            }

            // Active Band Editor Card
            val activeBand = preset.filters.getOrElse(uiState.activeBandIndex) { EqBand() }
            ActiveBandEditorCard(
                bandIndex = uiState.activeBandIndex,
                band = activeBand,
                enabled = enabled,
                onEnabledChanged = { onBandEnabledChanged(uiState.activeBandIndex, it) },
                onTypeChanged = { onBandTypeChanged(uiState.activeBandIndex, it) },
                onFreqChanged = { onBandDragged(uiState.activeBandIndex, it, activeBand.gain) },
                onGainChanged = { onBandDragged(uiState.activeBandIndex, activeBand.freq, it) },
                onQChanged = { onBandQChanged(uiState.activeBandIndex, it) },
                onLockFreqChanged = { onBandLockChanged(uiState.activeBandIndex, it, null, null) },
                onLockGainChanged = { onBandLockChanged(uiState.activeBandIndex, null, it, null) },
                onLockQChanged = { onBandLockChanged(uiState.activeBandIndex, null, null, it) }
            )
        } else {
            // LIST VIEW
            EqGraphCard(
                filters = preset.filters,
                activeBandIndex = uiState.activeBandIndex,
                headroom = uiState.headroom,
                targetCurve = uiState.targetCurve,
                measurementCurve = uiState.measurementCurve,
                visibility = uiState.curveVisibility,
                enabled = enabled,
                onBandSelected = onSelectBand,
                onBandDragged = onBandDragged,
                onBandQChanged = onBandQChanged,
                onToggleLegend = onToggleLegend,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isWide) 228.dp else 190.dp)
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(if (isWide) 4.dp else 6.dp)
            ) {
                itemsIndexed(preset.filters) { idx, band ->
                    BandListRowCard(
                        bandIndex = idx,
                        band = band,
                        isSelected = idx == uiState.activeBandIndex,
                        isWide = isWide,
                        enabled = enabled,
                        onSelect = { onSelectBand(idx) },
                        onEnabledChanged = { onBandEnabledChanged(idx, it) },
                        onTypeChanged = { onBandTypeChanged(idx, it) },
                        onFreqChanged = { onBandDragged(idx, it, band.gain) },
                        onGainChanged = { onBandDragged(idx, band.freq, it) },
                        onQChanged = { onBandQChanged(idx, it) }
                    )
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PresetSelectorRow(
    presets: List<EqPreset>,
    selectedIndex: Int,
    enabled: Boolean,
    onSelectPreset: (Int) -> Unit,
    onAddClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedName = presets.getOrElse(selectedIndex) { EqPreset.createNone() }.name
    val canDelete = enabled && selectedName != EqPreset.NONE_PRESET_NAME

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Preset:",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ExposedDropdownMenuBox(
            expanded = expanded && enabled,
            onExpandedChange = { if (enabled) expanded = !expanded },
            modifier = Modifier.weight(1f)
        ) {
            OutlinedTextField(
                value = selectedName,
                onValueChange = {},
                readOnly = true,
                enabled = enabled,
                singleLine = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded && enabled) },
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = enabled)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                textStyle = MaterialTheme.typography.bodyMedium
            )
            ExposedDropdownMenu(
                expanded = expanded && enabled,
                onDismissRequest = { expanded = false }
            ) {
                presets.forEachIndexed { idx, preset ->
                    DropdownMenuItem(
                        text = { Text(preset.name) },
                        onClick = {
                            onSelectPreset(idx)
                            expanded = false
                        }
                    )
                }
            }
        }
        IconButton(onClick = onAddClick, enabled = enabled) {
            Icon(
                Icons.Outlined.Add,
                contentDescription = "Create new preset",
                tint = if (enabled) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            )
        }
        IconButton(onClick = onDeleteClick, enabled = canDelete) {
            Icon(
                Icons.Outlined.Delete,
                contentDescription = "Delete preset",
                tint = if (canDelete) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            )
        }
    }
}

@Composable
private fun IoActionChip(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActiveBandEditorCard(
    bandIndex: Int,
    band: EqBand,
    enabled: Boolean,
    onEnabledChanged: (Boolean) -> Unit,
    onTypeChanged: (FilterType) -> Unit,
    onFreqChanged: (Double) -> Unit,
    onGainChanged: (Double) -> Unit,
    onQChanged: (Double) -> Unit,
    onLockFreqChanged: (Boolean) -> Unit,
    onLockGainChanged: (Boolean) -> Unit,
    onLockQChanged: (Boolean) -> Unit
) {
    val focusManager = LocalFocusManager.current
    var typeExpanded by remember { mutableStateOf(false) }

    var freqText by remember(bandIndex) { mutableStateOf(band.freq.roundToInt().toString()) }
    var gainText by remember(bandIndex) { mutableStateOf(String.format(Locale.US, "%.1f", band.gain)) }
    var qText by remember(bandIndex) { mutableStateOf(String.format(Locale.US, "%.2f", band.q)) }

    LaunchedEffect(band.freq) {
        val formatted = band.freq.roundToInt().toString()
        if (freqText.replace(',', '.').toDoubleOrNull()?.roundToInt() != band.freq.roundToInt()) {
            freqText = formatted
        }
    }
    LaunchedEffect(band.gain) {
        val formatted = String.format(Locale.US, "%.1f", band.gain)
        val parsed = gainText.replace(',', '.').toDoubleOrNull()
        if (parsed == null || abs(parsed - band.gain) >= 0.05) {
            gainText = formatted
        }
    }
    LaunchedEffect(band.q) {
        val formatted = String.format(Locale.US, "%.2f", band.q)
        val parsed = qText.replace(',', '.').toDoubleOrNull()
        if (parsed == null || abs(parsed - band.q) >= 0.01) {
            qText = formatted
        }
    }

    PanelCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top Row: Band N, Enable checkbox, Filter Type dropdown
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Band ${bandIndex + 1}",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Checkbox(
                    checked = band.enabled,
                    onCheckedChange = onEnabledChanged,
                    enabled = enabled
                )
                Spacer(modifier = Modifier.weight(1f))
                ExposedDropdownMenuBox(
                    expanded = typeExpanded && enabled,
                    onExpandedChange = { if (enabled) typeExpanded = !typeExpanded },
                    modifier = Modifier.width(96.dp)
                ) {
                    OutlinedTextField(
                        value = band.type.label,
                        onValueChange = {},
                        readOnly = true,
                        enabled = enabled,
                        singleLine = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded && enabled) },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = enabled)
                            .fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        shape = RoundedCornerShape(8.dp)
                    )
                    ExposedDropdownMenu(
                        expanded = typeExpanded && enabled,
                        onDismissRequest = { typeExpanded = false }
                    ) {
                        FilterType.entries.forEach { t ->
                            DropdownMenuItem(
                                text = { Text(t.label) },
                                onClick = {
                                    onTypeChanged(t)
                                    typeExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            // Middle Row: Gain Slider + dB field + Lock
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Slider(
                    value = band.gain.toFloat(),
                    onValueChange = { value ->
                        if (!band.lockGain) {
                            val snapped = ((value * 10f).roundToInt()) / 10.0
                            onGainChanged(snapped)
                        }
                    },
                    valueRange = BiquadMath.MIN_GAIN_DB.toFloat()..BiquadMath.MAX_GAIN_DB.toFloat(),
                    enabled = enabled && !band.lockGain,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = gainText,
                    onValueChange = { txt ->
                        gainText = txt
                        txt.replace(',', '.').toDoubleOrNull()?.let { parsed ->
                            if (parsed in BiquadMath.MIN_GAIN_DB..BiquadMath.MAX_GAIN_DB) {
                                onGainChanged(parsed)
                            }
                        }
                    },
                    enabled = enabled && !band.lockGain,
                    singleLine = true,
                    suffix = { Text("dB", style = MaterialTheme.typography.labelSmall) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = {
                        gainText.replace(',', '.').toDoubleOrNull()?.let {
                            onGainChanged(it.coerceIn(BiquadMath.MIN_GAIN_DB, BiquadMath.MAX_GAIN_DB))
                        }
                        focusManager.clearFocus()
                    }),
                    modifier = Modifier.width(96.dp),
                    textStyle = MaterialTheme.typography.bodyMedium,
                    shape = RoundedCornerShape(8.dp)
                )
                LockToggleButton(
                    locked = band.lockGain,
                    contentDescription = "Lock gain",
                    enabled = enabled,
                    onToggle = { onLockGainChanged(!band.lockGain) }
                )
            }

            // Bottom Row: Freq + Lock | Q + steppers + Lock
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = freqText,
                    onValueChange = { txt ->
                        freqText = txt
                        txt.replace(',', '.').toDoubleOrNull()?.let { parsed ->
                            if (parsed in BiquadMath.MIN_FREQ..BiquadMath.MAX_FREQ) {
                                onFreqChanged(parsed)
                            }
                        }
                    },
                    enabled = enabled && !band.lockFreq,
                    singleLine = true,
                    suffix = { Text("Hz", style = MaterialTheme.typography.labelSmall) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = {
                        freqText.replace(',', '.').toDoubleOrNull()?.let {
                            onFreqChanged(it.coerceIn(BiquadMath.MIN_FREQ, BiquadMath.MAX_FREQ))
                        }
                        focusManager.clearFocus()
                    }),
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.bodyMedium,
                    shape = RoundedCornerShape(8.dp)
                )
                LockToggleButton(
                    locked = band.lockFreq,
                    contentDescription = "Lock frequency",
                    enabled = enabled,
                    onToggle = { onLockFreqChanged(!band.lockFreq) }
                )
                Spacer(modifier = Modifier.width(2.dp))
                IconButton(
                    onClick = { onQChanged((band.q - 0.1).coerceAtLeast(BiquadMath.MIN_Q)) },
                    enabled = enabled && !band.lockQ,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Outlined.Remove, contentDescription = "Decrease Q", modifier = Modifier.size(16.dp))
                }
                OutlinedTextField(
                    value = qText,
                    onValueChange = { txt ->
                        qText = txt
                        txt.replace(',', '.').toDoubleOrNull()?.let { parsed ->
                            if (parsed in BiquadMath.MIN_Q..BiquadMath.MAX_Q) {
                                onQChanged(parsed)
                            }
                        }
                    },
                    enabled = enabled && !band.lockQ,
                    singleLine = true,
                    prefix = { Text("Q ", style = MaterialTheme.typography.labelSmall) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = {
                        qText.replace(',', '.').toDoubleOrNull()?.let {
                            onQChanged(it.coerceIn(BiquadMath.MIN_Q, BiquadMath.MAX_Q))
                        }
                        focusManager.clearFocus()
                    }),
                    modifier = Modifier.width(86.dp),
                    textStyle = MaterialTheme.typography.bodyMedium,
                    shape = RoundedCornerShape(8.dp)
                )
                IconButton(
                    onClick = { onQChanged((band.q + 0.1).coerceAtMost(BiquadMath.MAX_Q)) },
                    enabled = enabled && !band.lockQ,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Increase Q", modifier = Modifier.size(16.dp))
                }
                LockToggleButton(
                    locked = band.lockQ,
                    contentDescription = "Lock Q",
                    enabled = enabled,
                    onToggle = { onLockQChanged(!band.lockQ) }
                )
            }
        }
    }
}

@Composable
private fun LockToggleButton(
    locked: Boolean,
    contentDescription: String,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    IconButton(
        onClick = onToggle,
        enabled = enabled,
        modifier = Modifier.size(32.dp)
    ) {
        Icon(
            imageVector = if (locked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
            contentDescription = contentDescription,
            tint = if (locked) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(18.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BandListRowCard(
    bandIndex: Int,
    band: EqBand,
    isSelected: Boolean,
    isWide: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    onEnabledChanged: (Boolean) -> Unit,
    onTypeChanged: (FilterType) -> Unit,
    onFreqChanged: (Double) -> Unit,
    onGainChanged: (Double) -> Unit,
    onQChanged: (Double) -> Unit
) {
    var typeExpanded by remember { mutableStateOf(false) }
    var freqText by remember(band.freq) { mutableStateOf(band.freq.roundToInt().toString()) }
    var qText by remember(band.q) { mutableStateOf(String.format(Locale.US, "%.2f", band.q)) }

    Surface(
        onClick = onSelect,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            }
        )
    ) {
        if (isWide) {
            // Single compact horizontal row on tablets / wide screens
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${bandIndex + 1}",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.width(22.dp)
                )
                Checkbox(
                    checked = band.enabled,
                    onCheckedChange = onEnabledChanged,
                    enabled = enabled,
                    modifier = Modifier.size(30.dp)
                )
                ExposedDropdownMenuBox(
                    expanded = typeExpanded && enabled,
                    onExpandedChange = { if (enabled) typeExpanded = !typeExpanded },
                    modifier = Modifier.width(84.dp)
                ) {
                    OutlinedTextField(
                        value = band.type.label,
                        onValueChange = {},
                        readOnly = true,
                        enabled = enabled,
                        singleLine = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded && enabled) },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = enabled)
                            .fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodySmall,
                        shape = RoundedCornerShape(6.dp)
                    )
                    ExposedDropdownMenu(
                        expanded = typeExpanded && enabled,
                        onDismissRequest = { typeExpanded = false }
                    ) {
                        FilterType.entries.forEach { t ->
                            DropdownMenuItem(
                                text = { Text(t.label) },
                                onClick = {
                                    onTypeChanged(t)
                                    typeExpanded = false
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = freqText,
                    onValueChange = { txt ->
                        freqText = txt
                        txt.replace(',', '.').toDoubleOrNull()?.let {
                            if (it in BiquadMath.MIN_FREQ..BiquadMath.MAX_FREQ) onFreqChanged(it)
                        }
                    },
                    enabled = enabled,
                    singleLine = true,
                    suffix = { Text("Hz", style = MaterialTheme.typography.labelSmall) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(104.dp),
                    textStyle = MaterialTheme.typography.bodySmall,
                    shape = RoundedCornerShape(6.dp)
                )
                Slider(
                    value = band.gain.toFloat(),
                    onValueChange = { v ->
                        onGainChanged(((v * 10f).roundToInt()) / 10.0)
                    },
                    valueRange = BiquadMath.MIN_GAIN_DB.toFloat()..BiquadMath.MAX_GAIN_DB.toFloat(),
                    enabled = enabled,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = String.format(Locale.US, "%+.1f dB", band.gain),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.width(56.dp)
                )
                OutlinedTextField(
                    value = qText,
                    onValueChange = { txt ->
                        qText = txt
                        txt.replace(',', '.').toDoubleOrNull()?.let {
                            if (it in BiquadMath.MIN_Q..BiquadMath.MAX_Q) onQChanged(it)
                        }
                    },
                    enabled = enabled,
                    singleLine = true,
                    prefix = { Text("Q:", style = MaterialTheme.typography.labelSmall) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.width(78.dp),
                    textStyle = MaterialTheme.typography.bodySmall,
                    shape = RoundedCornerShape(6.dp)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${bandIndex + 1}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.width(22.dp)
                    )
                    Checkbox(
                        checked = band.enabled,
                        onCheckedChange = onEnabledChanged,
                        enabled = enabled,
                        modifier = Modifier.size(32.dp)
                    )
                    ExposedDropdownMenuBox(
                        expanded = typeExpanded && enabled,
                        onExpandedChange = { if (enabled) typeExpanded = !typeExpanded },
                        modifier = Modifier.width(82.dp)
                    ) {
                        OutlinedTextField(
                            value = band.type.label,
                            onValueChange = {},
                            readOnly = true,
                            enabled = enabled,
                            singleLine = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded && enabled) },
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = enabled)
                                .fillMaxWidth(),
                            textStyle = MaterialTheme.typography.bodySmall,
                            shape = RoundedCornerShape(6.dp)
                        )
                        ExposedDropdownMenu(
                            expanded = typeExpanded && enabled,
                            onDismissRequest = { typeExpanded = false }
                        ) {
                            FilterType.entries.forEach { t ->
                                DropdownMenuItem(
                                    text = { Text(t.label) },
                                    onClick = {
                                        onTypeChanged(t)
                                        typeExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = freqText,
                        onValueChange = { txt ->
                            freqText = txt
                            txt.replace(',', '.').toDoubleOrNull()?.let {
                                if (it in BiquadMath.MIN_FREQ..BiquadMath.MAX_FREQ) onFreqChanged(it)
                            }
                        },
                        enabled = enabled,
                        singleLine = true,
                        suffix = { Text("Hz", style = MaterialTheme.typography.labelSmall) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        textStyle = MaterialTheme.typography.bodySmall,
                        shape = RoundedCornerShape(6.dp)
                    )
                    OutlinedTextField(
                        value = qText,
                        onValueChange = { txt ->
                            qText = txt
                            txt.replace(',', '.').toDoubleOrNull()?.let {
                                if (it in BiquadMath.MIN_Q..BiquadMath.MAX_Q) onQChanged(it)
                            }
                        },
                        enabled = enabled,
                        singleLine = true,
                        prefix = { Text("Q:", style = MaterialTheme.typography.labelSmall) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.width(74.dp),
                        textStyle = MaterialTheme.typography.bodySmall,
                        shape = RoundedCornerShape(6.dp)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Slider(
                        value = band.gain.toFloat(),
                        onValueChange = { v ->
                            onGainChanged(((v * 10f).roundToInt()) / 10.0)
                        },
                        valueRange = BiquadMath.MIN_GAIN_DB.toFloat()..BiquadMath.MAX_GAIN_DB.toFloat(),
                        enabled = enabled,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = String.format(Locale.US, "%+.1f dB", band.gain),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.width(56.dp)
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF181B22, widthDp = 412, heightDp = 915)
@Composable
private fun ParametricEqGraphPreview() {
    TrnBlackPearlTheme(darkTheme = true) {
        ParametricEqScreen(
            uiState = BlackPearlUiState(
                connectionState = ConnectionState.Connected,
                volumePercent = 65,
                rawVolume = BiquadMath.percentToRawVol(65),
                isListView = false
            ),
            onToggleViewMode = {},
            onSelectPreset = {},
            onCreatePreset = { true },
            onDeletePreset = {},
            onFlatEq = {},
            onImportMeasurement = {},
            onImportTarget = {},
            onImportAutoEq = {},
            onExportAutoEq = {},
            onVolumePercentChanged = {},
            onSelectBand = {},
            onBandDragged = { _, _, _ -> },
            onBandQChanged = { _, _ -> },
            onBandTypeChanged = { _, _ -> },
            onBandEnabledChanged = { _, _ -> },
            onBandLockChanged = { _, _, _, _ -> },
            onToggleLegend = {}
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF181B22, widthDp = 412, heightDp = 915)
@Composable
private fun ParametricEqListPreview() {
    TrnBlackPearlTheme(darkTheme = true) {
        ParametricEqScreen(
            uiState = BlackPearlUiState(
                connectionState = ConnectionState.Connected,
                volumePercent = 65,
                rawVolume = BiquadMath.percentToRawVol(65),
                isListView = true
            ),
            onToggleViewMode = {},
            onSelectPreset = {},
            onCreatePreset = { true },
            onDeletePreset = {},
            onFlatEq = {},
            onImportMeasurement = {},
            onImportTarget = {},
            onImportAutoEq = {},
            onExportAutoEq = {},
            onVolumePercentChanged = {},
            onSelectBand = {},
            onBandDragged = { _, _, _ -> },
            onBandQChanged = { _, _ -> },
            onBandTypeChanged = { _, _ -> },
            onBandEnabledChanged = { _, _ -> },
            onBandLockChanged = { _, _, _, _ -> },
            onToggleLegend = {}
        )
    }
}
