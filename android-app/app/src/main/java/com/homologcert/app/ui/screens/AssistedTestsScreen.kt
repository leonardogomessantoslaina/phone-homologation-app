package com.homologcert.app.ui.screens

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.homologcert.app.model.CosmeticGrade
import com.homologcert.app.model.TestStatus
import com.homologcert.app.ui.HomologationUiState
import com.homologcert.app.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun AssistedTestsScreen(
    state: HomologationUiState,
    onRecordResult: (id: String, status: TestStatus, value: String, details: String) -> Unit,
    onUpdateCosmetic: (CosmeticGrade, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeModal by remember { mutableStateOf<String?>(null) }
    var cosmeticNotes by remember { mutableStateOf(state.cosmeticNotes) }

    // Live sensor telemetry for proximity, light, and barometer
    var proximityVal by remember { mutableStateOf<Float?>(null) }
    var lightVal by remember { mutableStateOf<Float?>(null) }
    var pressureVal by remember { mutableStateOf<Float?>(null) }
    var maxAccelDelta by remember { mutableStateOf(0f) }

    DisposableEffect(context) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_PROXIMITY -> proximityVal = event.values[0]
                    Sensor.TYPE_LIGHT -> lightVal = event.values[0]
                    Sensor.TYPE_PRESSURE -> pressureVal = event.values[0]
                    Sensor.TYPE_LINEAR_ACCELERATION -> {
                        val mag = abs(event.values[0]) + abs(event.values[1]) + abs(event.values[2])
                        if (mag > maxAccelDelta) maxAccelDelta = mag
                    }
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        listOf(Sensor.TYPE_PROXIMITY, Sensor.TYPE_LIGHT, Sensor.TYPE_PRESSURE, Sensor.TYPE_LINEAR_ACCELERATION).forEach { type ->
            sm.getDefaultSensor(type)?.let { s ->
                sm.registerListener(listener, s, SensorManager.SENSOR_DELAY_UI)
            }
        }
        onDispose { sm.unregisterListener(listener) }
    }

    if (activeModal == "dead_pixel") {
        DeadPixelFullscreenOverlay(
            onFinish = { passed ->
                onRecordResult(
                    "assisted_dead_pixel",
                    if (passed) TestStatus.PASS else TestStatus.FAIL,
                    if (passed) "Sem dead pixels ou burn-in" else "Defeito visual detectado no painel",
                    "Inspeção em cores sólidas R/G/B/Branco/Preto/Cinza 50%"
                )
                activeModal = null
            }
        )
        return
    }

    if (activeModal == "touch_grid") {
        TouchGridFullscreenOverlay(
            onFinish = { coveragePct ->
                val status = if (coveragePct >= 90) TestStatus.PASS else if (coveragePct >= 70) TestStatus.WARN else TestStatus.FAIL
                onRecordResult(
                    "assisted_touch_grid",
                    status,
                    "Cobertura tátil: $coveragePct%",
                    "Matriz 6x10 validada por arraste contínuo"
                )
                activeModal = null
            }
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Testes Interativos & Inspeção Assistida", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Valide tela, touch, áudio, vibração (com acelerômetro), sensores e estética.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }

        // 1. Display Dead Pixel / Burn-in
        item {
            AssistedActionCard(
                title = "1. Display: Dead Pixel, Stuck Pixel & Burn-in",
                description = "Abre tela cheia com padrões Vermelho, Verde, Azul, Branco, Preto e Cinza 50%.",
                primaryLabel = "Abrir Teste de Tela Cheia",
                onPrimary = { activeModal = "dead_pixel" }
            )
        }

        // 2. Touch Grid
        item {
            AssistedActionCard(
                title = "2. Touchscreen: Matriz de Toque & Bordas",
                description = "Deslize o dedo por toda a grade 6x10 para detectar zonas mortas.",
                primaryLabel = "Abrir Grade de Toque",
                onPrimary = { activeModal = "touch_grid" }
            )
        }

        // 3. Áudio Estéreo + Loopback Acústico (dBFS / SNR)
        item {
            var audioLoopStatus by remember { mutableStateOf("Emite tom calibrado e mede captação real do microfone (dBFS / SNR).") }
            var runningAudio by remember { mutableStateOf(false) }
            val audioEngine = remember(context) { com.homologcert.app.engine.AudioLoopbackEngine(context) }

            AssistedPassFailCard(
                title = "3. Áudio: Alto-falantes Estéreo & Microfone (Loopback dB/SNR)",
                description = audioLoopStatus,
                actionLabel = if (runningAudio) "Medindo Loopback Acústico..." else "Executar Loopback Automático (Alto-falante → Mic)",
                onAction = {
                    if (!runningAudio) {
                        runningAudio = true
                        audioLoopStatus = "Medindo ruído ambiente e emitindo tom calibrado..."
                        scope.launch {
                            val res = audioEngine.runAcousticLoopbackTest()
                            audioLoopStatus = res.message
                            runningAudio = false
                            onRecordResult(
                                "assisted_audio_loop",
                                if (res.success) TestStatus.PASS else TestStatus.WARN,
                                res.message,
                                "Ruído: %.1f dBFS | Pico: %.1f dBFS | SNR: %.1f dB".format(res.noiseFloorDb, res.signalPeakDb, res.snrDb)
                            )
                        }
                    }
                },
                onPass = { onRecordResult("assisted_audio_loop", TestStatus.PASS, "Áudio limpo e microfone validado", audioLoopStatus) },
                onFail = { onRecordResult("assisted_audio_loop", TestStatus.FAIL, "Falha/chiado no alto-falante ou microfone", audioLoopStatus) }
            )
        }

        // 4. Vibração auto-validada por acelerômetro
        item {
            AssistedPassFailCard(
                title = "4. Háptico: Vibração (Auto-verificada por Acelerômetro)",
                description = "Aciona o motor de vibração e mede o pico no acelerômetro linear (atual: ${"%.2f".format(maxAccelDelta)} m/s²).",
                actionLabel = "Pulsar Motor Háptico",
                onAction = {
                    maxAccelDelta = 0f
                    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
                    } else {
                        @Suppress("DEPRECATION")
                        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                    }
                    vibrator.vibrate(VibrationEffect.createOneShot(450, VibrationEffect.DEFAULT_AMPLITUDE))
                    scope.launch {
                        delay(600)
                        if (maxAccelDelta > 0.25f) {
                            onRecordResult("assisted_vibration", TestStatus.PASS, "Vibração confirmada (${"%.2f".format(maxAccelDelta)} m/s²)", "Detectada automaticamente via acelerômetro")
                        }
                    }
                },
                onPass = { onRecordResult("assisted_vibration", TestStatus.PASS, "Vibração OK (confirmado)", "Pico acelerômetro: ${"%.2f".format(maxAccelDelta)}") },
                onFail = { onRecordResult("assisted_vibration", TestStatus.FAIL, "Motor háptico inoperante", "Sem resposta perceptível") }
            )
        }

        // 5. Sensores ao vivo (Proximidade, Luz e Barômetro)
        item {
            AssistedPassFailCard(
                title = "5. Sensores ao Vivo (Proximidade, Luz & Barômetro)",
                description = "Proximidade: ${proximityVal?.let { "%.1f cm".format(it) } ?: "N/D"} | Luz: ${lightVal?.let { "%.0f lux".format(it) } ?: "N/D"} | Barômetro: ${pressureVal?.let { "%.1f hPa".format(it) } ?: "N/D"}",
                actionLabel = "Registrar Barômetro IP",
                onAction = {
                    if (pressureVal != null) {
                        onRecordResult("assisted_barometer_seal", TestStatus.PASS, "Barômetro ativo (${"%.1f".format(pressureVal)} hPa)", "Leitura de pressão válida para teste de vedação")
                    } else {
                        onRecordResult("assisted_barometer_seal", TestStatus.NOT_SUPPORTED, "Sem barômetro neste aparelho", "")
                    }
                },
                onPass = { onRecordResult("assisted_proximity_light", TestStatus.PASS, "Proximidade e Luz respondendo", "Prox=$proximityVal | Lux=$lightVal") },
                onFail = { onRecordResult("assisted_proximity_light", TestStatus.FAIL, "Sensor de proximidade/luz travado", "Prox=$proximityVal | Lux=$lightVal") }
            )
        }

        // 6. Botões físicos & Câmera/Flash
        item {
            AssistedPassFailCard(
                title = "6. Botões Físicos (Volume + / Volume - / Power)",
                description = "Teste o clique mecânico e a resposta na tela dos botões físicos.",
                actionLabel = null,
                onAction = {},
                onPass = { onRecordResult("assisted_buttons", TestStatus.PASS, "Botões com clique firme e resposta OK", "Validado pelo operador") },
                onFail = { onRecordResult("assisted_buttons", TestStatus.FAIL, "Botão afundado ou sem resposta", "Reprovado pelo operador") }
            )
        }

        item {
            AssistedPassFailCard(
                title = "7. Câmeras (Traseira/Frontal) & Flash LED",
                description = "Verifique foco automático, OIS, ausência de poeira interna e disparo do flash.",
                actionLabel = null,
                onAction = {},
                onPass = { onRecordResult("assisted_camera_flash", TestStatus.PASS, "Lentes limpas, AF e Flash OK", "Validado pelo operador") },
                onFail = { onRecordResult("assisted_camera_flash", TestStatus.FAIL, "Mancha, falha de foco ou flash inoperante", "Reprovado pelo operador") }
            )
        }

        // 7. Grading Estético
        item {
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("8. Classificação Cosmética (Grading A+ a D)", fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(
                            CosmeticGrade.GRADE_A_PLUS,
                            CosmeticGrade.GRADE_A,
                            CosmeticGrade.GRADE_B,
                            CosmeticGrade.GRADE_C,
                            CosmeticGrade.GRADE_D
                        ).forEach { g ->
                            val selected = state.cosmeticGrade == g
                            FilterChip(
                                selected = selected,
                                onClick = { onUpdateCosmetic(g, cosmeticNotes) },
                                label = { Text(g.code) }
                            )
                        }
                    }
                    Text(state.cosmeticGrade.description, style = MaterialTheme.typography.bodySmall, color = AccentAmber)
                    OutlinedTextField(
                        value = cosmeticNotes,
                        onValueChange = {
                            cosmeticNotes = it
                            onUpdateCosmetic(state.cosmeticGrade, it)
                        },
                        label = { Text("Observações estéticas (riscos, tela, aro, LCI)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun AssistedActionCard(title: String, description: String, primaryLabel: String, onPrimary: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(description, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            Button(onClick = onPrimary, modifier = Modifier.fillMaxWidth()) {
                Text(primaryLabel)
            }
        }
    }
}

@Composable
private fun AssistedPassFailCard(
    title: String,
    description: String,
    actionLabel: String?,
    onAction: () -> Unit,
    onPass: () -> Unit,
    onFail: () -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(description, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            if (actionLabel != null) {
                OutlinedButton(onClick = onAction, modifier = Modifier.fillMaxWidth()) {
                    Text(actionLabel)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onPass,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentEmerald),
                    modifier = Modifier.weight(1f)
                ) { Text("Aprovar") }
                Button(
                    onClick = onFail,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentRose),
                    modifier = Modifier.weight(1f)
                ) { Text("Reprovar") }
            }
        }
    }
}

@Composable
private fun DeadPixelFullscreenOverlay(onFinish: (Boolean) -> Unit) {
    val patterns = listOf(
        Color.Red to "Vermelho (Subpixel R)",
        Color.Green to "Verde (Subpixel G)",
        Color.Blue to "Azul (Subpixel B)",
        Color.White to "Branco (Burn-in / Manchas)",
        Color.Black to "Preto (Vazamento de Luz / Stuck Pixel)",
        Color(0xFF808080) to "Cinza 50% (Uniformidade OLED)"
    )
    var index by remember { mutableIntStateOf(0) }
    val (bg, label) = patterns[index]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .clickable {
                if (index < patterns.lastIndex) index++ else index = 0
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            color = Color.Black.copy(alpha = 0.72f),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.padding(20.dp)
        ) {
            Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$label (${index + 1}/${patterns.size}) — Toque na tela para alternar", color = Color.White, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { onFinish(true) }, colors = ButtonDefaults.buttonColors(containerColor = AccentEmerald)) { Text("Tela Perfeita") }
                    Button(onClick = { onFinish(false) }, colors = ButtonDefaults.buttonColors(containerColor = AccentRose)) { Text("Com Defeito") }
                }
            }
        }
    }
}

@Composable
private fun TouchGridFullscreenOverlay(onFinish: (Int) -> Unit) {
    val cols = 6
    val rows = 10
    val touched = remember { mutableStateListOf<Int>() }
    val totalCells = cols * rows
    val pct = (touched.size * 100) / totalCells

    Box(modifier = Modifier.fillMaxSize().background(BgDark)) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        val pos = change.position
                        val c = ((pos.x / size.width) * cols).toInt().coerceIn(0, cols - 1)
                        val r = ((pos.y / size.height) * rows).toInt().coerceIn(0, rows - 1)
                        val idx = r * cols + c
                        if (idx !in touched) touched.add(idx)
                    }
                }
        ) {
            val cellW = size.width / cols
            val cellH = size.height / rows
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val idx = r * cols + c
                    val isHit = idx in touched
                    drawRect(
                        color = if (isHit) AccentEmerald.copy(alpha = 0.75f) else SurfaceVariantDark,
                        topLeft = Offset(c * cellW + 2f, r * cellH + 2f),
                        size = Size(cellW - 4f, cellH - 4f)
                    )
                }
            }
        }
        Surface(
            color = Color.Black.copy(alpha = 0.8f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp)
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Cobertura: $pct% (${touched.size}/$totalCells)", color = Color.White, fontWeight = FontWeight.Bold)
                Button(onClick = { onFinish(pct) }) { Text("Concluir") }
            }
        }
    }
}
