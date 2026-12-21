package com.example.trnblackpearl.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.trnblackpearl.domain.dsp.BiquadMath
import com.example.trnblackpearl.domain.model.AmpTopology
import com.example.trnblackpearl.domain.model.ConnectionState
import com.example.trnblackpearl.domain.model.DigitalFilter
import com.example.trnblackpearl.domain.model.GainMode
import com.example.trnblackpearl.domain.model.HardwareInfo
import com.example.trnblackpearl.ui.components.FactoryResetDialog
import com.example.trnblackpearl.ui.components.PanelCard
import com.example.trnblackpearl.ui.components.SettingDropdownCard
import com.example.trnblackpearl.ui.theme.EqClippingRed
import com.example.trnblackpearl.ui.theme.TrnBlackPearlTheme
import com.example.trnblackpearl.ui.viewmodel.BlackPearlUiState
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun DacSettingsScreen(
    uiState: BlackPearlUiState,
    onRefresh: () -> Unit,
    onToggleSerial: () -> Unit,
    onMicGainChanged: (Int) -> Unit,
    onVolumePercentChanged: (Int) -> Unit,
    onBalanceChanged: (Int) -> Unit,
    onDigitalFilterSelected: (DigitalFilter) -> Unit,
    onGainModeSelected: (GainMode) -> Unit,
    onAmpTopologySelected: (AmpTopology) -> Unit,
    onFactoryReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val enabled = uiState.controlsEnabled
    var showResetDialog by remember { mutableStateOf(false) }

    if (showResetDialog) {
        FactoryResetDialog(
            onDismiss = { showResetDialog = false },
            onConfirm = onFactoryReset
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Hardware Info Header & Card
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Hardware Info",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.weight(1f))
                if (uiState.isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Refreshing...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    enabled = uiState.connectionState is ConnectionState.Connected && !uiState.isSyncing
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Refresh device info",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            PanelCard {
                val info = uiState.hardwareInfo
                val displaySerial = when {
                    uiState.connectionState !is ConnectionState.Connected -> "Disconnected"
                    uiState.isSerialHidden -> "********"
                    else -> info.serialNumber
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        InfoField(
                            label = "Manufacturer:",
                            value = info.manufacturer,
                            modifier = Modifier.weight(1f)
                        )
                        InfoField(
                            label = "Product:",
                            value = info.product,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth()) {
                        InfoField(
                            label = "Firmware:",
                            value = info.firmware,
                            modifier = Modifier.weight(1f)
                        )
                        InfoField(
                            label = "Serial:",
                            value = displaySerial,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(
                                    enabled = uiState.connectionState is ConnectionState.Connected,
                                    onClick = onToggleSerial
                                )
                        )
                    }
                }
            }
        }

        // 2. Microphone Settings
        item {
            SectionTitle("Microphone Settings")
            Spacer(modifier = Modifier.height(6.dp))
            PanelCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Mic Gain",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "${if (uiState.micGainDb >= 0) "+" else ""}${uiState.micGainDb} dB",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Slider(
                        value = uiState.micGainDb.toFloat(),
                        onValueChange = { onMicGainChanged(it.roundToInt()) },
                        valueRange = -15f..15f,
                        steps = 29,
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 3. Audio Settings (Hardware Volume & Channel Balance)
        item {
            SectionTitle("Audio Settings")
            Spacer(modifier = Modifier.height(6.dp))
            val isClipping = uiState.headroom.isClipping
            val volColors = if (isClipping) {
                SliderDefaults.colors(
                    thumbColor = EqClippingRed,
                    activeTrackColor = EqClippingRed,
                    inactiveTrackColor = EqClippingRed.copy(alpha = 0.25f)
                )
            } else {
                SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary
                )
            }

            PanelCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Hardware Volume",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = "${uiState.volumePercent}%",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = if (isClipping) EqClippingRed else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Slider(
                            value = uiState.volumePercent.toFloat(),
                            onValueChange = { onVolumePercentChanged(it.roundToInt()) },
                            valueRange = 0f..100f,
                            enabled = enabled,
                            colors = volColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (isClipping) {
                            Text(
                                text = "Clipping Risk: DAC volume exceeds safe EQ headroom!",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = EqClippingRed
                            )
                        }
                    }

                    Column {
                        val balText = when {
                            uiState.balance < 0 -> "L ${abs(uiState.balance)}"
                            uiState.balance > 0 -> "R ${uiState.balance}"
                            else -> "Center"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Channel Balance",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = balText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Slider(
                            value = uiState.balance.toFloat(),
                            onValueChange = { onBalanceChanged(it.roundToInt()) },
                            valueRange = -15f..15f,
                            steps = 29,
                            enabled = enabled,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // 4. DAC Settings
        item {
            SectionTitle("DAC Settings")
            Spacer(modifier = Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingDropdownCard(
                    title = "Digital Filter",
                    description = uiState.digitalFilter.description,
                    selected = uiState.digitalFilter,
                    options = DigitalFilter.entries,
                    optionLabel = { it.label },
                    enabled = enabled,
                    onSelected = onDigitalFilterSelected
                )
                SettingDropdownCard(
                    title = "Gain Mode",
                    description = "Adjusts the amplifier's base volume scaling for sensitive IEMs or demanding headphones.",
                    selected = uiState.gainMode,
                    options = GainMode.entries,
                    optionLabel = { it.label },
                    enabled = enabled,
                    onSelected = onGainModeSelected
                )
                SettingDropdownCard(
                    title = "Amp Topology",
                    description = "Switches between Class AB (Maximum audio performance) and Class H (Higher power efficiency).",
                    selected = uiState.ampTopology,
                    options = AmpTopology.entries,
                    optionLabel = { it.label },
                    enabled = enabled,
                    onSelected = onAmpTopologySelected
                )
            }
        }

        // 5. Factory Reset
        item {
            SectionTitle("Factory Reset")
            Spacer(modifier = Modifier.height(6.dp))
            PanelCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Reset System",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Restore all device settings to factory defaults.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    OutlinedButton(
                        onClick = { showResetDialog = true },
                        enabled = enabled,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Text("Reset Device")
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun InfoField(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label.removeSuffix(":"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF181B22)
@Composable
private fun DacSettingsConnectedPreview() {
    TrnBlackPearlTheme(darkTheme = true) {
        DacSettingsScreen(
            uiState = BlackPearlUiState(
                connectionState = ConnectionState.Connected,
                hardwareInfo = HardwareInfo(
                    manufacturer = "TRN",
                    product = "Black Pearl(TE-C)",
                    firmware = "0.6",
                    serialNumber = "BP20260001"
                ),
                volumePercent = 65,
                rawVolume = BiquadMath.percentToRawVol(65),
                balance = 2,
                digitalFilter = DigitalFilter.FAST_PC,
                gainMode = GainMode.HIGH,
                ampTopology = AmpTopology.CLASS_AB
            ),
            onRefresh = {},
            onToggleSerial = {},
            onMicGainChanged = {},
            onVolumePercentChanged = {},
            onBalanceChanged = {},
            onDigitalFilterSelected = {},
            onGainModeSelected = {},
            onAmpTopologySelected = {},
            onFactoryReset = {}
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF181B22)
@Composable
private fun DacSettingsClippingPreview() {
    TrnBlackPearlTheme(darkTheme = true) {
        DacSettingsScreen(
            uiState = BlackPearlUiState(
                connectionState = ConnectionState.Connected,
                hardwareInfo = HardwareInfo("TRN", "Black Pearl(TE-C)", "0.6", "BP20260001"),
                volumePercent = 98,
                rawVolume = BiquadMath.percentToRawVol(98),
                headroom = BiquadMath.calculateHeadroom(
                    BiquadMath.percentToRawVol(98),
                    listOf(
                        com.example.trnblackpearl.domain.model.EqBand(freq = 1000.0, gain = 6.0)
                    )
                )
            ),
            onRefresh = {},
            onToggleSerial = {},
            onMicGainChanged = {},
            onVolumePercentChanged = {},
            onBalanceChanged = {},
            onDigitalFilterSelected = {},
            onGainModeSelected = {},
            onAmpTopologySelected = {},
            onFactoryReset = {}
        )
    }
}
