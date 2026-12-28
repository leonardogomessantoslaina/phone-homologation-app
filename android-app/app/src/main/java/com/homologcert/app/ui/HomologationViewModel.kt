package com.homologcert.app.ui

import android.app.Application
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.homologcert.app.engine.BenchmarkEngine
import com.homologcert.app.engine.ConnectivityRfEngine
import com.homologcert.app.engine.HardwareDiagnosticsEngine
import com.homologcert.app.engine.ProfileScoringEngine
import com.homologcert.app.engine.ReportExportEngine
import com.homologcert.app.engine.SecurityPostureEngine
import com.homologcert.app.model.BenchmarkSummary
import com.homologcert.app.model.CosmeticGrade
import com.homologcert.app.model.DeviceSnapshot
import com.homologcert.app.model.FinalVerdict
import com.homologcert.app.model.HomologationProfile
import com.homologcert.app.model.HomologationReport
import com.homologcert.app.model.TestDomain
import com.homologcert.app.model.TestExecutionMode
import com.homologcert.app.model.TestResult
import com.homologcert.app.model.TestStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

data class HomologationUiState(
    val selectedProfile: HomologationProfile = HomologationProfile.TRADE_IN,
    val operatorName: String = "Operador QA",
    val imeiInput: String = "",
    val anatelCodeInput: String = "",
    val webAgentUrl: String = "http://10.0.2.2:3000",
    val deviceSnapshot: DeviceSnapshot? = null,
    val results: List<TestResult> = emptyList(),
    val benchmarks: BenchmarkSummary = BenchmarkSummary(),
    val cosmeticGrade: CosmeticGrade = CosmeticGrade.UNRATED,
    val cosmeticNotes: String = "",
    val overallScore: Int = 0,
    val securityScore: Int = 0,
    val verdict: FinalVerdict = FinalVerdict.INCOMPLETE,
    val blockers: List<String> = emptyList(),
    val isRunningAuto: Boolean = false,
    val isRunningBenchmark: Boolean = false,
    val benchmarkProgressLabel: String = "",
    val benchmarkProgress: Float = 0f,
    val statusMessage: String = "",
    val lastReport: HomologationReport? = null
)

class HomologationViewModel(application: Application) : AndroidViewModel(application) {

    private val hwEngine = HardwareDiagnosticsEngine(application)
    private val rfEngine = ConnectivityRfEngine(application)
    private val secEngine = SecurityPostureEngine(application)
    private val benchEngine = BenchmarkEngine(application)
    val reportEngine = ReportExportEngine(application)

    private val _state = MutableStateFlow(
        HomologationUiState(
            deviceSnapshot = hwEngine.collectDeviceSnapshot(),
            results = defaultAssistedPlaceholders()
        )
    )
    val state: StateFlow<HomologationUiState> = _state.asStateFlow()

    private fun defaultAssistedPlaceholders(): List<TestResult> = listOf(
        TestResult("assisted_dead_pixel", "Display: Dead Pixel / Burn-in / Uniformidade", TestDomain.DISPLAY, TestExecutionMode.ASSISTED, TestStatus.PENDING, "Aguardando inspeção visual", criticalForProfiles = setOf(HomologationProfile.TRADE_IN)),
        TestResult("assisted_touch_grid", "Touchscreen: Matriz de Toque & Multitouch", TestDomain.DISPLAY, TestExecutionMode.ASSISTED, TestStatus.PENDING, "Aguardando teste tátil", criticalForProfiles = setOf(HomologationProfile.TRADE_IN)),
        TestResult("assisted_audio_loop", "Áudio: Alto-falantes Estéreo & Microfones", TestDomain.AUDIO_HAPTIC, TestExecutionMode.ASSISTED, TestStatus.PENDING, "Aguardando teste de som", criticalForProfiles = setOf(HomologationProfile.TRADE_IN)),
        TestResult("assisted_vibration", "Háptico: Vibração (Validada por Acelerômetro)", TestDomain.AUDIO_HAPTIC, TestExecutionMode.ASSISTED, TestStatus.PENDING, "Aguardando pulso háptico", criticalForProfiles = setOf(HomologationProfile.TRADE_IN)),
        TestResult("assisted_buttons", "Botões Físicos (Volume + / Volume -)", TestDomain.COSMETIC, TestExecutionMode.ASSISTED, TestStatus.PENDING, "Aguardando acionamento", criticalForProfiles = setOf(HomologationProfile.TRADE_IN)),
        TestResult("assisted_camera_flash", "Câmeras (Traseira/Frontal) & Flash LED", TestDomain.CAMERA, TestExecutionMode.ASSISTED, TestStatus.PENDING, "Aguardando inspeção óptica", criticalForProfiles = setOf(HomologationProfile.TRADE_IN, HomologationProfile.ENGINEERING)),
        TestResult("assisted_proximity_light", "Sensores Interativos (Proximidade & Luz)", TestDomain.SENSORS, TestExecutionMode.ASSISTED, TestStatus.PENDING, "Aguardando obstrução do sensor", criticalForProfiles = setOf(HomologationProfile.TRADE_IN)),
        TestResult("assisted_barometer_seal", "Barômetro / Vedação Estrutural IP", TestDomain.COSMETIC, TestExecutionMode.ASSISTED, TestStatus.PENDING, "Opcional (se barômetro presente)")
    )

    fun selectProfile(profile: HomologationProfile) {
        _state.update { current ->
            val updated = current.copy(selectedProfile = profile)
            recalculate(updated)
        }
    }

    fun updateMetadata(operator: String, imei: String, anatel: String, agentUrl: String) {
        _state.update { current ->
            val snap = hwEngine.collectDeviceSnapshot(imei = imei, anatelCode = anatel)
            current.copy(
                operatorName = operator,
                imeiInput = imei,
                anatelCodeInput = anatel,
                webAgentUrl = agentUrl,
                deviceSnapshot = snap
            )
        }
    }

    fun updateCosmeticGrade(grade: CosmeticGrade, notes: String) {
        _state.update { current ->
            val cosmeticTest = TestResult(
                id = "cosmetic_grading",
                name = "Classificação Cosmética (Grading)",
                domain = TestDomain.COSMETIC,
                mode = TestExecutionMode.ASSISTED,
                status = when (grade) {
                    CosmeticGrade.GRADE_A_PLUS, CosmeticGrade.GRADE_A, CosmeticGrade.GRADE_B -> TestStatus.PASS
                    CosmeticGrade.GRADE_C -> TestStatus.WARN
                    CosmeticGrade.GRADE_D -> TestStatus.FAIL
                    CosmeticGrade.UNRATED -> TestStatus.PENDING
                },
                value = "Grade ${grade.code} — ${grade.description}",
                details = notes.ifBlank { "Sem observações cosméticas" },
                criticalForProfiles = setOf(HomologationProfile.TRADE_IN)
            )
            recalculate(mergeResults(current.copy(cosmeticGrade = grade, cosmeticNotes = notes), listOf(cosmeticTest)))
        }
    }

    fun recordAssistedResult(id: String, status: TestStatus, value: String, details: String = "") {
        _state.update { current ->
            val existing = current.results.find { it.id == id } ?: return@update current
            val updated = existing.copy(
                status = status,
                value = value,
                details = details,
                timestampMs = System.currentTimeMillis()
            )
            recalculate(mergeResults(current, listOf(updated)))
        }
    }

    fun runAllAutomatedDiagnostics() {
        viewModelScope.launch(Dispatchers.Default) {
            try {
                _state.update { it.copy(isRunningAuto = true, statusMessage = "Executando diagnósticos automáticos, RF e Segurança...") }
                val profile = _state.value.selectedProfile
                val snap = hwEngine.collectDeviceSnapshot(_state.value.imeiInput, _state.value.anatelCodeInput)
                val hwResults = hwEngine.runAllAutomatedChecks()
                val rfResults = rfEngine.runAllConnectivityChecks()
                val secResults = secEngine.runSecurityAudit(profile)
                val allAuto = hwResults + rfResults + secResults

                _state.update { current ->
                    val merged = mergeResults(
                        current.copy(
                            deviceSnapshot = snap,
                            isRunningAuto = false,
                            statusMessage = "Diagnóstico automático concluído (${allAuto.size} verificações)."
                        ),
                        allAuto
                    )
                    recalculate(merged)
                }
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        isRunningAuto = false,
                        statusMessage = "Aviso durante diagnóstico: ${t.message ?: t::class.java.simpleName}"
                    )
                }
            }
        }
    }

    fun runBenchmarks(thermalIterations: Int = 8) {
        if (_state.value.isRunningBenchmark) return
        viewModelScope.launch {
            _state.update {
                it.copy(
                    isRunningBenchmark = true,
                    benchmarkProgress = 0.05f,
                    benchmarkProgressLabel = "Iniciando suíte de benchmarks..."
                )
            }
            val summary = benchEngine.runFullSuite(thermalIterations) { label, pct ->
                _state.update {
                    it.copy(benchmarkProgressLabel = label, benchmarkProgress = pct)
                }
            }
            val benchResults = benchEngine.toTestResults(summary, _state.value.selectedProfile)
            _state.update { current ->
                val merged = mergeResults(
                    current.copy(
                        benchmarks = summary,
                        isRunningBenchmark = false,
                        benchmarkProgress = 1f,
                        benchmarkProgressLabel = "Suíte concluída!",
                        statusMessage = "Benchmarks e teste térmico finalizados."
                    ),
                    benchResults
                )
                recalculate(merged)
            }
        }
    }

    fun buildCurrentReport(): HomologationReport {
        val s = _state.value
        val snap = s.deviceSnapshot ?: hwEngine.collectDeviceSnapshot(s.imeiInput, s.anatelCodeInput)
        val nowIso = OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
        val draft = HomologationReport(
            createdAtIso = nowIso,
            operatorName = s.operatorName.ifBlank { "Operador QA" },
            profile = s.selectedProfile,
            device = snap,
            cosmeticGrade = s.cosmeticGrade,
            cosmeticNotes = s.cosmeticNotes,
            results = s.results,
            benchmarks = s.benchmarks,
            overallScore = s.overallScore,
            securityScore = s.securityScore,
            verdict = s.verdict,
            blockers = s.blockers
        )
        val signed = draft.copy(sha256Hash = reportEngine.computeSha256(draft))
        _state.update { it.copy(lastReport = signed) }
        return signed
    }

    fun exportAndSharePdf(): Intent {
        val report = buildCurrentReport()
        val file = reportEngine.exportPdf(report)
        val uri = FileProvider.getUriForFile(getApplication(), "${getApplication<Application>().packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Laudo HomologCert ${report.reportId} - ${report.device.model}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun exportAndShareJson(): Intent {
        val report = buildCurrentReport()
        val file = reportEngine.exportJsonFile(report)
        val uri = FileProvider.getUriForFile(getApplication(), "${getApplication<Application>().packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Laudo JSON HomologCert ${report.reportId}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun syncWithWebAgent() {
        viewModelScope.launch {
            val report = buildCurrentReport()
            _state.update { it.copy(statusMessage = "Enviando laudo ${report.reportId} para o Painel Web...") }
            val result = reportEngine.uploadToWebAgent(_state.value.webAgentUrl, report)
            _state.update {
                it.copy(
                    statusMessage = result.fold(
                        onSuccess = { msg -> "Painel Web: $msg (ID ${report.reportId})" },
                        onFailure = { err -> "Falha ao sincronizar com Painel Web: ${err.message}" }
                    )
                )
            }
        }
    }

    private fun mergeResults(state: HomologationUiState, incoming: List<TestResult>): HomologationUiState {
        val map = LinkedHashMap<String, TestResult>()
        state.results.forEach { map[it.id] = it }
        incoming.forEach { map[it.id] = it }
        return state.copy(results = map.values.toList())
    }

    private fun recalculate(state: HomologationUiState): HomologationUiState {
        val outcome = ProfileScoringEngine.evaluate(state.selectedProfile, state.results)
        return state.copy(
            overallScore = outcome.overallScore,
            securityScore = outcome.securityScore,
            verdict = outcome.verdict,
            blockers = outcome.blockers
        )
    }
}
