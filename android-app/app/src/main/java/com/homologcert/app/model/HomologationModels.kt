package com.homologcert.app.model

import java.util.UUID

enum class HomologationProfile(
    val id: String,
    val title: String,
    val subtitle: String,
    val minBatteryHealthPct: Int,
    val minThermalStabilityPct: Int,
    val requireWidevineL1: Boolean,
    val requireLockedBootloader: Boolean,
    val requireNoRoot: Boolean,
    val maxPatchAgeDays: Int
) {
    TRADE_IN(
        id = "trade_in",
        title = "Trade-in / Recommerce",
        subtitle = "Triagem de hardware, bateria, estética/grading, IMEI e originalidade",
        minBatteryHealthPct = 80,
        minThermalStabilityPct = 65,
        requireWidevineL1 = false,
        requireLockedBootloader = true,
        requireNoRoot = true,
        maxPatchAgeDays = 730
    ),
    CORPORATE(
        id = "corporate",
        title = "Frota Corporativa / TI",
        subtitle = "Integridade do OS, patch de segurança, criptografia, biometria e MDM",
        minBatteryHealthPct = 85,
        minThermalStabilityPct = 70,
        requireWidevineL1 = false,
        requireLockedBootloader = true,
        requireNoRoot = true,
        maxPatchAgeDays = 180
    ),
    ENGINEERING(
        id = "engineering",
        title = "Engenharia / QA / Operadoras",
        subtitle = "Benchmarks CPU/GPU/IA, throttling térmico, 5G/LTE/RF, DRM e Camera2",
        minBatteryHealthPct = 85,
        minThermalStabilityPct = 75,
        requireWidevineL1 = true,
        requireLockedBootloader = false,
        requireNoRoot = false,
        maxPatchAgeDays = 365
    ),
    INFOSEC(
        id = "infosec",
        title = "Segurança da Informação",
        subtitle = "Auditoria OWASP MASVS: Root/Frida, Bootloader, SELinux, CAs, Keystore e Apps",
        minBatteryHealthPct = 70,
        minThermalStabilityPct = 60,
        requireWidevineL1 = true,
        requireLockedBootloader = true,
        requireNoRoot = true,
        maxPatchAgeDays = 90
    )
}

enum class TestDomain(val label: String) {
    IDENTITY("Identidade & Origem"),
    DISPLAY("Tela & Touch"),
    CAMERA("Câmeras & Óptica"),
    AUDIO_HAPTIC("Áudio & Háptico"),
    SENSORS("Sensores & Biometria"),
    CONNECTIVITY_RF("Conectividade & RF"),
    BATTERY_THERMAL("Bateria & Térmico"),
    PERFORMANCE("Benchmarks & Memória"),
    SECURITY("Segurança da Informação"),
    COSMETIC("Físico & Grading")
}

enum class TestExecutionMode(val label: String) {
    AUTO("Automático"),
    ASSISTED("Assistido"),
    BENCHMARK("Benchmark")
}

enum class TestStatus(val label: String) {
    PENDING("Pendente"),
    PASS("Aprovado"),
    WARN("Ressalva"),
    FAIL("Reprovado"),
    NOT_SUPPORTED("N/A")
}

enum class CosmeticGrade(val code: String, val description: String) {
    GRADE_A_PLUS("A+", "Impecável — sem marcas visíveis, como novo"),
    GRADE_A("A", "Excelente — micro-riscos imperceptíveis a 20 cm"),
    GRADE_B("B", "Bom — leves sinais de uso na carcaça ou tela"),
    GRADE_C("C", "Regular — riscos visíveis ou marcas de queda sem trincas"),
    GRADE_D("D", "Avariado — tela trincada, tampa quebrada ou dano estrutural"),
    UNRATED("N/A", "Não avaliado")
}

data class TestResult(
    val id: String,
    val name: String,
    val domain: TestDomain,
    val mode: TestExecutionMode,
    val status: TestStatus,
    val value: String,
    val details: String = "",
    val criticalForProfiles: Set<HomologationProfile> = emptySet(),
    val timestampMs: Long = System.currentTimeMillis()
)

data class DeviceSnapshot(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val deviceCode: String,
    val board: String,
    val hardware: String,
    val soc: String,
    val androidVersion: String,
    val sdkInt: Int,
    val securityPatch: String,
    val buildFingerprint: String,
    val abiList: String,
    val ramTotalGb: Double,
    val storageTotalGb: Double,
    val imeiManualOrRead: String = "",
    val anatelCode: String = ""
)

data class BenchmarkSummary(
    val cpuSingleScore: Int = 0,
    val cpuMultiScore: Int = 0,
    val storageSeqReadMbps: Double = 0.0,
    val storageSeqWriteMbps: Double = 0.0,
    val storageRand4kIops: Int = 0,
    val ramBandwidthMbps: Double = 0.0,
    val aiInferenceOpsPerSec: Double = 0.0,
    val thermalStabilityPct: Double = 0.0,
    val thermalStartTempC: Double = 0.0,
    val thermalPeakTempC: Double = 0.0,
    val thermalSamples: List<Double> = emptyList(),
    val completed: Boolean = false
)

enum class FinalVerdict(val label: String) {
    APPROVED("APROVADO"),
    APPROVED_WITH_REMARKS("APROVADO COM RESSALVAS"),
    REJECTED("REPROVADO"),
    INCOMPLETE("EM ANDAMENTO")
}

data class HomologationReport(
    val reportId: String = "HC-${UUID.randomUUID().toString().take(8).uppercase()}",
    val createdAtIso: String,
    val operatorName: String,
    val profile: HomologationProfile,
    val device: DeviceSnapshot,
    val cosmeticGrade: CosmeticGrade,
    val cosmeticNotes: String,
    val results: List<TestResult>,
    val benchmarks: BenchmarkSummary,
    val overallScore: Int,
    val securityScore: Int,
    val verdict: FinalVerdict,
    val blockers: List<String>,
    val sha256Hash: String = ""
)
