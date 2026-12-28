package com.homologcert.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.homologcert.app.ui.HomologationUiState
import com.homologcert.app.ui.theme.*
import java.util.Locale

@Composable
fun BenchmarksScreen(
    state: HomologationUiState,
    onRunQuick: () -> Unit,
    onRunFull: () -> Unit
) {
    val b = state.benchmarks
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Benchmarks & Estresse Térmico", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("CPU Single/Multi, Armazenamento (Seq + 4KB IOPS), RAM, IA GEMM e Curva de Thermal Throttling.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onRunQuick,
                    enabled = !state.isRunningBenchmark,
                    modifier = Modifier.weight(1f)
                ) { Text("Suíte Rápida") }
                OutlinedButton(
                    onClick = onRunFull,
                    enabled = !state.isRunningBenchmark,
                    modifier = Modifier.weight(1f)
                ) { Text("Estresse Completo") }
            }
        }

        if (state.isRunningBenchmark) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(state.benchmarkProgressLabel, color = AccentCyan, fontWeight = FontWeight.SemiBold)
                        LinearProgressIndicator(
                            progress = { state.benchmarkProgress },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        if (b.completed) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ScorePill("CPU Single", "${b.cpuSingleScore}", AccentCyan, Modifier.weight(1f))
                    ScorePill("CPU Multi", "${b.cpuMultiScore}", AccentCyan, Modifier.weight(1f))
                    ScorePill("Estabilidade", String.format(Locale.US, "%.1f%%", b.thermalStabilityPct), AccentEmerald, Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ScorePill("Leitura Seq", String.format(Locale.US, "%.0f MB/s", b.storageSeqReadMbps), AccentAmber, Modifier.weight(1f))
                    ScorePill("Escrita Seq", String.format(Locale.US, "%.0f MB/s", b.storageSeqWriteMbps), AccentAmber, Modifier.weight(1f))
                    ScorePill("4KB IOPS", "${b.storageRand4kIops}", AccentAmber, Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ScorePill("RAM Band.", String.format(Locale.US, "%.0f MB/s", b.ramBandwidthMbps), AccentCyan, Modifier.weight(1f))
                    ScorePill("IA GEMM", String.format(Locale.US, "%.1f MOPS", b.aiInferenceOpsPerSec), AccentEmerald, Modifier.weight(1f))
                    ScorePill("Temp Pico", String.format(Locale.US, "%.1f°C", b.thermalPeakTempC), AccentRose, Modifier.weight(1f))
                }
            }
            if (b.thermalSamples.size >= 2) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Curva de Sustentação Térmica (Throughput por Ciclo)", fontWeight = FontWeight.Bold)
                            val maxVal = (b.thermalSamples.maxOrNull() ?: 1.0).coerceAtLeast(0.1)
                            Canvas(modifier = Modifier.fillMaxWidth().height(120.dp)) {
                                val path = Path()
                                b.thermalSamples.forEachIndexed { idx, value ->
                                    val x = (idx.toFloat() / (b.thermalSamples.size - 1)) * size.width
                                    val y = size.height - ((value / maxVal).toFloat() * (size.height - 16f)) - 8f
                                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                                    drawCircle(color = AccentCyan, radius = 5f, center = Offset(x, y))
                                }
                                drawPath(path = path, color = AccentCyan, style = Stroke(width = 4f))
                            }
                            Text(
                                String.format(Locale.US, "Temperatura inicial: %.1f°C → Pico: %.1f°C", b.thermalStartTempC, b.thermalPeakTempC),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        }
                    }
                }
            }
        }
    }
}
