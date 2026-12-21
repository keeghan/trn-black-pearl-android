package com.example.trnblackpearl.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.trnblackpearl.ui.components.ConnectionStatusBanner
import com.example.trnblackpearl.ui.screens.AboutScreen
import com.example.trnblackpearl.ui.screens.DacSettingsScreen
import com.example.trnblackpearl.ui.screens.ParametricEqScreen
import com.example.trnblackpearl.ui.viewmodel.BlackPearlViewModel
import com.example.trnblackpearl.ui.viewmodel.UiEvent

private enum class AppDestination(val label: String, val icon: ImageVector) {
    DAC("DAC", Icons.Outlined.Settings),
    EQ("EQ", Icons.Outlined.Equalizer),
    ABOUT("About", Icons.Outlined.Info)
}

@Composable
fun TrnBlackPearlApp(
    viewModel: BlackPearlViewModel
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var destination by rememberSaveable { mutableStateOf(AppDestination.DAC) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ShowMessage -> snackbarHostState.showSnackbar(event.text)
            }
        }
    }

    val measurementLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { readTextFromUri(context, it)?.let(viewModel::importMeasurement) }
    }

    val targetLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { readTextFromUri(context, it)?.let(viewModel::importTargetCurve) }
    }

    val autoEqImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { readTextFromUri(context, it)?.let(viewModel::importAutoEq) }
    }

    val autoEqExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        uri?.let {
            val content = viewModel.buildAutoEqExportText()
            val ok = writeTextToUri(context, it, content)
            if (ok) {
                viewModel.notifyMessage("Preset exported successfully.")
            } else {
                viewModel.notifyMessage("Failed to export preset.", isError = true)
            }
        }
    }

    val openDocMimeTypes = remember { arrayOf("text/*", "application/octet-stream", "*/*") }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        AppDestination.entries.forEach { dest ->
                            NavigationBarItem(
                                selected = destination == dest,
                                onClick = { destination = dest },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        NavigationRailItem(
                            selected = destination == AppDestination.DAC,
                            onClick = { destination = AppDestination.DAC },
                            icon = { Icon(AppDestination.DAC.icon, contentDescription = AppDestination.DAC.label) },
                            label = { Text(AppDestination.DAC.label) }
                        )
                        NavigationRailItem(
                            selected = destination == AppDestination.EQ,
                            onClick = { destination = AppDestination.EQ },
                            icon = { Icon(AppDestination.EQ.icon, contentDescription = AppDestination.EQ.label) },
                            label = { Text(AppDestination.EQ.label) }
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        NavigationRailItem(
                            selected = destination == AppDestination.ABOUT,
                            onClick = { destination = AppDestination.ABOUT },
                            icon = { Icon(AppDestination.ABOUT.icon, contentDescription = AppDestination.ABOUT.label) },
                            label = { Text(AppDestination.ABOUT.label) }
                        )
                    }
                    VerticalDivider()
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (destination != AppDestination.ABOUT) {
                        ConnectionStatusBanner(
                            connectionState = uiState.connectionState,
                            onScan = viewModel::scanAndConnect,
                            onGrantPermission = viewModel::requestUsbPermission
                        )
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        when (destination) {
                            AppDestination.DAC -> DacSettingsScreen(
                                uiState = uiState,
                                onRefresh = viewModel::refresh,
                                onToggleSerial = viewModel::toggleSerialVisibility,
                                onMicGainChanged = viewModel::onMicGainChanged,
                                onVolumePercentChanged = viewModel::onVolumePercentChanged,
                                onBalanceChanged = viewModel::onBalanceChanged,
                                onDigitalFilterSelected = viewModel::onDigitalFilterSelected,
                                onGainModeSelected = viewModel::onGainModeSelected,
                                onAmpTopologySelected = viewModel::onAmpTopologySelected,
                                onFactoryReset = viewModel::factoryReset
                            )
                            AppDestination.EQ -> ParametricEqScreen(
                                uiState = uiState,
                                onToggleViewMode = viewModel::toggleViewMode,
                                onSelectPreset = viewModel::selectPreset,
                                onCreatePreset = viewModel::createPreset,
                                onDeletePreset = viewModel::deleteCurrentPreset,
                                onFlatEq = viewModel::resetEqFlat,
                                onImportMeasurement = { measurementLauncher.launch(openDocMimeTypes) },
                                onImportTarget = { targetLauncher.launch(openDocMimeTypes) },
                                onImportAutoEq = { autoEqImportLauncher.launch(openDocMimeTypes) },
                                onExportAutoEq = {
                                    val safeName = uiState.currentPreset.name
                                        .replace(Regex("[^A-Za-z0-9._-]"), "_")
                                    autoEqExportLauncher.launch("${safeName}_AutoEQ.txt")
                                },
                                onVolumePercentChanged = viewModel::onVolumePercentChanged,
                                onSelectBand = viewModel::selectActiveBand,
                                onBandDragged = viewModel::onBandDragged,
                                onBandQChanged = viewModel::onBandQChanged,
                                onBandTypeChanged = viewModel::onBandTypeChanged,
                                onBandEnabledChanged = viewModel::onBandEnabledChanged,
                                onBandLockChanged = viewModel::onBandLockChanged,
                                onToggleLegend = viewModel::toggleCurveVisibility
                            )
                            AppDestination.ABOUT -> AboutScreen()
                        }
                    }
                }
            }
        }
    }
}

private fun readTextFromUri(context: Context, uri: Uri): String? =
    runCatching {
        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
    }.getOrNull()

private fun writeTextToUri(context: Context, uri: Uri, content: String): Boolean =
    runCatching {
        context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
            it.write(content)
        } != null
    }.getOrDefault(false)
