package com.homologcert.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.homologcert.app.ui.HomologationViewModel
import com.homologcert.app.ui.screens.*
import com.homologcert.app.ui.theme.HomologCertTheme

class MainActivity : ComponentActivity() {

    private val viewModel: HomologationViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.runAllAutomatedDiagnostics()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            HomologCertTheme {
                val uiState by viewModel.state.collectAsState()
                var currentTab by remember { mutableIntStateOf(0) }

                LaunchedEffect(Unit) {
                    try {
                        val perms = mutableListOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.READ_PHONE_STATE,
                            Manifest.permission.CAMERA,
                            Manifest.permission.RECORD_AUDIO
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            perms += Manifest.permission.BLUETOOTH_CONNECT
                        }
                        permissionLauncher.launch(perms.toTypedArray())
                    } catch (_: Throwable) {
                        viewModel.runAllAutomatedDiagnostics()
                    }
                }

                val tabs = listOf(
                    "Início" to Icons.Default.Dashboard,
                    "Manuais" to Icons.Default.Build,
                    "Bench" to Icons.Default.Speed,
                    "InfoSec" to Icons.Default.Security,
                    "Laudo" to Icons.Default.Assessment
                )

                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            tabs.forEachIndexed { idx, (label, icon) ->
                                NavigationBarItem(
                                    selected = currentTab == idx,
                                    onClick = { currentTab = idx },
                                    icon = { Icon(icon, contentDescription = label) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                ) { padding ->
                    Box(Modifier.padding(padding)) {
                        when (currentTab) {
                            0 -> DashboardScreen(
                                state = uiState,
                                onSelectProfile = viewModel::selectProfile,
                                onRunAuto = viewModel::runAllAutomatedDiagnostics,
                                onOpenBenchmarks = { currentTab = 2 },
                                onOpenAssisted = { currentTab = 1 },
                                onOpenReport = { currentTab = 4 }
                            )
                            1 -> AssistedTestsScreen(
                                state = uiState,
                                onRecordResult = viewModel::recordAssistedResult,
                                onUpdateCosmetic = viewModel::updateCosmeticGrade
                            )
                            2 -> BenchmarksScreen(
                                state = uiState,
                                onRunQuick = { viewModel.runBenchmarks(thermalIterations = 6) },
                                onRunFull = { viewModel.runBenchmarks(thermalIterations = 16) }
                            )
                            3 -> SecurityScreen(
                                state = uiState,
                                onRunAudit = viewModel::runAllAutomatedDiagnostics
                            )
                            4 -> ReportScreen(
                                state = uiState,
                                reportEngine = viewModel.reportEngine,
                                onUpdateMetadata = viewModel::updateMetadata,
                                onGenerateReport = viewModel::buildCurrentReport,
                                onSharePdf = {
                                    startActivity(Intent.createChooser(viewModel.exportAndSharePdf(), "Compartilhar Laudo PDF"))
                                },
                                onShareJson = {
                                    startActivity(Intent.createChooser(viewModel.exportAndShareJson(), "Compartilhar Laudo JSON"))
                                },
                                onSyncWebAgent = viewModel::syncWithWebAgent
                            )
                        }
                    }
                }
            }
        }
    }
}
