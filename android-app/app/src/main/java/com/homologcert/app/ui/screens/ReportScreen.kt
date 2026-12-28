package com.homologcert.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.homologcert.app.engine.ReportExportEngine
import com.homologcert.app.model.HomologationReport
import com.homologcert.app.ui.HomologationUiState
import com.homologcert.app.ui.theme.*

@Composable
fun ReportScreen(
    state: HomologationUiState,
    reportEngine: ReportExportEngine,
    onUpdateMetadata: (operator: String, imei: String, anatel: String, agentUrl: String) -> Unit,
    onGenerateReport: () -> HomologationReport,
    onSharePdf: () -> Unit,
    onShareJson: () -> Unit,
    onSyncWebAgent: () -> Unit
) {
    var operator by remember { mutableStateOf(state.operatorName) }
    var imei by remember { mutableStateOf(state.imeiInput) }
    var anatel by remember { mutableStateOf(state.anatelCodeInput) }
    var agentUrl by remember { mutableStateOf(state.webAgentUrl) }

    val report = state.lastReport
    val qrBitmap = remember(report?.sha256Hash) {
        report?.let {
            val qrText = "HOMOLOGCERT|${it.reportId}|${it.device.model}|${it.verdict.label}|SCORE:${it.overallScore}|HASH:${it.sha256Hash.take(16)}"
            reportEngine.generateQrCode(qrText, 360)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Laudo Auditável (PDF / JSON / QR Code / Painel Web)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Dados do Laudo & Sincronização", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = operator,
                        onValueChange = { operator = it; onUpdateMetadata(operator, imei, anatel, agentUrl) },
                        label = { Text("Operador Responsável") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = imei,
                        onValueChange = { imei = it; onUpdateMetadata(operator, imei, anatel, agentUrl) },
                        label = { Text("IMEI (15 dígitos — opcional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = anatel,
                        onValueChange = { anatel = it; onUpdateMetadata(operator, imei, anatel, agentUrl) },
                        label = { Text("Código Homologação Anatel (ex: 12345-24-01234)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = agentUrl,
                        onValueChange = { agentUrl = it; onUpdateMetadata(operator, imei, anatel, agentUrl) },
                        label = { Text("URL do Painel Web / Agente ADB") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(onClick = { onGenerateReport() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Gerar / Atualizar Laudo com QR Code & SHA-256")
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onSharePdf, modifier = Modifier.weight(1f)) { Text("Exportar PDF") }
                        OutlinedButton(onClick = onShareJson, modifier = Modifier.weight(1f)) { Text("Exportar JSON") }
                    }
                    Button(
                        onClick = onSyncWebAgent,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentEmerald),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Sincronizar com Painel Web")
                    }
                    if (state.statusMessage.isNotBlank()) {
                        Text(state.statusMessage, style = MaterialTheme.typography.bodySmall, color = AccentCyan)
                    }
                }
            }
        }

        if (report != null) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(14.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("CERTIFICADO ${report.reportId}", fontWeight = FontWeight.Bold, color = AccentCyan)
                        VerdictBadge(report.verdict, report.overallScore)
                        qrBitmap?.let { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "QR Code de Verificação",
                                modifier = Modifier.size(180.dp)
                            )
                        }
                        Text("SHA-256: ${report.sha256Hash.take(32)}...", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                }
            }
        }
    }
}
