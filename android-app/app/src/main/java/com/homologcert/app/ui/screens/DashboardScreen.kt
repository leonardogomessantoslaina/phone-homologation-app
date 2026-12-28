package com.homologcert.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.homologcert.app.model.*
import com.homologcert.app.ui.HomologationUiState
import com.homologcert.app.ui.theme.*
import java.util.Locale

@Composable
fun DashboardScreen(
    state: HomologationUiState,
    onSelectProfile: (HomologationProfile) -> Unit,
    onRunAuto: () -> Unit,
    onOpenBenchmarks: () -> Unit,
    onOpenAssisted: () -> Unit,
    onOpenReport: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("HomologCert Pro", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            state.deviceSnapshot?.let { d ->
                                Text(
                                    "${d.manufacturer} ${d.model} • Android ${d.androidVersion} (API ${d.sdkInt})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted
                                )
                                Text(
                                    "SoC: ${d.soc} • RAM ${String.format(Locale.US, "%.1f", d.ramTotalGb)}GB • Patch ${d.securityPatch}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted
                                )
                            }
                        }
                        VerdictBadge(state.verdict, state.overallScore)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        ScorePill("Score Geral", "${state.overallScore}/100", AccentCyan, Modifier.weight(1f))
                        ScorePill("Segurança", "${state.securityScore}/100", AccentEmerald, Modifier.weight(1f))
                        ScorePill("Grade", state.cosmeticGrade.code, AccentAmber, Modifier.weight(1f))
                    }

                    Button(
                        onClick = onRunAuto,
                        enabled = !state.isRunningAuto,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (state.isRunningAuto) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Executando Varredura Completa...")
                        } else {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Executar Diagnóstico Automático + RF + Segurança")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onOpenAssisted, modifier = Modifier.weight(1f)) {
                            Text("Testes Manuais", maxLines = 1)
                        }
                        OutlinedButton(onClick = onOpenBenchmarks, modifier = Modifier.weight(1f)) {
                            Text("Benchmarks", maxLines = 1)
                        }
                        OutlinedButton(onClick = onOpenReport, modifier = Modifier.weight(1f)) {
                            Text("Laudo PDF/QR", maxLines = 1)
                        }
                    }

                    if (state.statusMessage.isNotBlank()) {
                        Text(state.statusMessage, style = MaterialTheme.typography.bodySmall, color = AccentCyan)
                    }
                }
            }
        }

        item {
            Text("Selecione o Perfil de Homologação", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }

        items(HomologationProfile.entries) { profile ->
            val selected = profile == state.selectedProfile
            Card(
                onClick = { onSelectProfile(profile) },
                colors = CardDefaults.cardColors(
                    containerColor = if (selected) SurfaceVariantDark else SurfaceDark
                ),
                border = if (selected) BorderStroke(1.5.dp, AccentCyan) else null,
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(profile.title, fontWeight = FontWeight.Bold, color = if (selected) AccentCyan else TextPrimary)
                        Text(profile.subtitle, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    }
                    if (selected) {
                        Icon(Icons.Default.CheckCircle, contentDescription = "Selecionado", tint = AccentCyan)
                    }
                }
            }
        }

        if (state.blockers.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = AccentRose.copy(alpha = 0.14f)),
                    border = BorderStroke(1.dp, AccentRose),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Bloqueadores Críticos (${state.blockers.size})", fontWeight = FontWeight.Bold, color = AccentRose)
                        state.blockers.forEach { b ->
                            Text("• $b", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                        }
                    }
                }
            }
        }

        item {
            Text("Resumo das Verificações (${state.results.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }

        items(state.results, key = { it.id }) { res ->
            TestResultCard(res)
        }
    }
}

@Composable
fun VerdictBadge(verdict: FinalVerdict, score: Int) {
    val color = when (verdict) {
        FinalVerdict.APPROVED -> AccentEmerald
        FinalVerdict.APPROVED_WITH_REMARKS -> AccentAmber
        FinalVerdict.REJECTED -> AccentRose
        FinalVerdict.INCOMPLETE -> TextMuted
    }
    Surface(
        color = color.copy(alpha = 0.16f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, color)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(verdict.label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = color)
            Text("$score pts", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
        }
    }
}

@Composable
fun ScorePill(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = SurfaceVariantDark,
        shape = RoundedCornerShape(10.dp)
    ) {
        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = color)
        }
    }
}

@Composable
fun TestResultCard(res: TestResult) {
    val (icon, color) = when (res.status) {
        TestStatus.PASS -> Icons.Default.CheckCircle to AccentEmerald
        TestStatus.WARN -> Icons.Default.Warning to AccentAmber
        TestStatus.FAIL -> Icons.Default.Error to AccentRose
        else -> Icons.Default.Shield to TextMuted
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = res.status.label, tint = color)
            Column(Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(res.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(res.mode.label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
                Text(res.value, style = MaterialTheme.typography.bodySmall, color = color)
                if (res.details.isNotBlank()) {
                    Text(res.details, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
            }
        }
    }
}
