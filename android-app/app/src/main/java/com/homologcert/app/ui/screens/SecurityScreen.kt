package com.homologcert.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.homologcert.app.model.TestDomain
import com.homologcert.app.ui.HomologationUiState
import com.homologcert.app.ui.theme.*

@Composable
fun SecurityScreen(
    state: HomologationUiState,
    onRunAudit: () -> Unit
) {
    val secResults = state.results.filter { it.domain == TestDomain.SECURITY }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Segurança da Informação (OWASP MASVS / Postura)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Audita Root/Magisk, Frida/LSPosed, Bootloader, SELinux, FBE, Patch de Segurança, CAs de Usuário, StrongBox, Widevine L1 e Apps Sideloaded.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        ScorePill("Score InfoSec", "${state.securityScore}/100", AccentEmerald, Modifier.weight(1f))
                        ScorePill("Checks", "${secResults.size}", AccentCyan, Modifier.weight(1f))
                    }
                    Button(onClick = onRunAudit, modifier = Modifier.fillMaxWidth()) {
                        Text("Executar Auditoria de Segurança")
                    }
                }
            }
        }

        items(secResults, key = { it.id }) { res ->
            TestResultCard(res)
        }
    }
}
