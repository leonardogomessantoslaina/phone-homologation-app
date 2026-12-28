package com.homologcert.app.engine

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.homologcert.app.model.BenchmarkSummary
import com.homologcert.app.model.HomologationProfile
import com.homologcert.app.model.TestDomain
import com.homologcert.app.model.TestExecutionMode
import com.homologcert.app.model.TestResult
import com.homologcert.app.model.TestStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import kotlin.math.sqrt

class BenchmarkEngine(private val context: Context) {

    private fun readBatteryTempC(): Double {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
    }

    private fun cpuWorkloadUnit(limit: Int = 180_000): Int {
        var count = 0
        for (n in 2..limit) {
            var prime = true
            val r = sqrt(n.toDouble()).toInt()
            var d = 2
            while (d <= r) {
                if (n % d == 0) {
                    prime = false
                    break
                }
                d++
            }
            if (prime) count++
        }
        return count
    }

    suspend fun runFullSuite(
        thermalIterations: Int = 8,
        onProgress: (String, Float) -> Unit
    ): BenchmarkSummary = withContext(Dispatchers.Default) {
        onProgress("Executando Benchmark CPU Single-Core...", 0.12f)
        val t0 = System.nanoTime()
        cpuWorkloadUnit(220_000)
        val singleMs = ((System.nanoTime() - t0) / 1_000_000.0).coerceAtLeast(1.0)
        val cpuSingleScore = ((250_000.0 / singleMs) * 10.0).toInt().coerceAtLeast(100)

        onProgress("Executando Benchmark CPU Multi-Core...", 0.28f)
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val t1 = System.nanoTime()
        (1..cores).map {
            async { cpuWorkloadUnit(180_000) }
        }.awaitAll()
        val multiMs = ((System.nanoTime() - t1) / 1_000_000.0).coerceAtLeast(1.0)
        val cpuMultiScore = ((220_000.0 * cores / multiMs) * 10.0).toInt().coerceAtLeast(200)

        onProgress("Medindo Armazenamento (Seq R/W + 4KB IOPS)...", 0.45f)
        val (seqWrite, seqRead, randIops) = runStorageBenchmark()

        onProgress("Medindo Largura de Banda da RAM...", 0.60f)
        val ramMbps = runRamBenchmark()

        onProgress("Medindo Inferência IA (GEMM INT8/FP32)...", 0.72f)
        val aiOps = runAiMatrixBenchmark()

        onProgress("Executando Estresse Térmico & Throttling...", 0.85f)
        val startTemp = readBatteryTempC()
        var peakTemp = startTemp
        val samples = mutableListOf<Double>()
        for (i in 1..thermalIterations) {
            val iterStart = System.nanoTime()
            (1..cores).map {
                async { cpuWorkloadUnit(110_000) }
            }.awaitAll()
            val iterSec = ((System.nanoTime() - iterStart) / 1_000_000_000.0).coerceAtLeast(0.01)
            val throughput = cores / iterSec
            samples += throughput
            val tempNow = readBatteryTempC()
            if (tempNow > peakTemp) peakTemp = tempNow
            onProgress("Estresse Térmico (${i}/$thermalIterations) — ${String.format(Locale.US, "%.1f", tempNow)}°C", 0.75f + (0.25f * i / thermalIterations))
        }

        val bestThroughput = samples.maxOrNull() ?: 1.0
        val tailAvg = samples.takeLast(2).average()
        val stabilityPct = ((tailAvg / bestThroughput) * 100.0).coerceIn(10.0, 100.0)

        BenchmarkSummary(
            cpuSingleScore = cpuSingleScore,
            cpuMultiScore = cpuMultiScore,
            storageSeqReadMbps = seqRead,
            storageSeqWriteMbps = seqWrite,
            storageRand4kIops = randIops,
            ramBandwidthMbps = ramMbps,
            aiInferenceOpsPerSec = aiOps,
            thermalStabilityPct = stabilityPct,
            thermalStartTempC = startTemp,
            thermalPeakTempC = peakTemp,
            thermalSamples = samples,
            completed = true
        )
    }

    private fun runStorageBenchmark(): Triple<Double, Double, Int> {
        val tempFile = File(context.cacheDir, "homolog_io_bench.tmp")
        val sizeMb = 32
        val chunk = ByteArray(1024 * 1024) { (it % 251).toByte() }
        return try {
            val wStart = System.nanoTime()
            tempFile.outputStream().use { out ->
                repeat(sizeMb) { out.write(chunk) }
                out.fd.sync()
            }
            val wSec = ((System.nanoTime() - wStart) / 1_000_000_000.0).coerceAtLeast(0.005)
            val writeMbps = sizeMb / wSec

            val rStart = System.nanoTime()
            val buf = ByteArray(1024 * 1024)
            tempFile.inputStream().use { inp ->
                while (inp.read(buf) != -1) { /* read */ }
            }
            val rSec = ((System.nanoTime() - rStart) / 1_000_000_000.0).coerceAtLeast(0.005)
            val readMbps = sizeMb / rSec

            // Random 4KB read IOPS
            val block4k = ByteArray(4096)
            val ops = 800
            val maxBlocks = (sizeMb * 1024 * 1024) / 4096
            val iopsStart = System.nanoTime()
            RandomAccessFile(tempFile, "r").use { raf ->
                for (i in 0 until ops) {
                    val pos = ((i * 7919) % maxBlocks).toLong() * 4096L
                    raf.seek(pos)
                    raf.readFully(block4k)
                }
            }
            val iopsSec = ((System.nanoTime() - iopsStart) / 1_000_000_000.0).coerceAtLeast(0.005)
            val iops = (ops / iopsSec).toInt()
            Triple(writeMbps, readMbps, iops)
        } catch (_: Exception) {
            Triple(0.0, 0.0, 0)
        } finally {
            tempFile.delete()
        }
    }

    private fun runRamBenchmark(): Double {
        val sizeBytes = 16 * 1024 * 1024 // 16 MB
        val src = ByteArray(sizeBytes) { (it and 0xFF).toByte() }
        val dst = ByteArray(sizeBytes)
        val passes = 16
        val start = System.nanoTime()
        repeat(passes) {
            System.arraycopy(src, 0, dst, 0, sizeBytes)
        }
        val sec = ((System.nanoTime() - start) / 1_000_000_000.0).coerceAtLeast(0.001)
        return (passes * 16.0) / sec
    }

    private fun runAiMatrixBenchmark(): Double {
        val n = 96
        val a = FloatArray(n * n) { ((it * 13) % 100) / 100f }
        val b = FloatArray(n * n) { ((it * 7) % 100) / 100f }
        val c = FloatArray(n * n)
        val iterations = 12
        val start = System.nanoTime()
        repeat(iterations) {
            for (i in 0 until n) {
                val iOff = i * n
                for (k in 0 until n) {
                    val aik = a[iOff + k]
                    val kOff = k * n
                    for (j in 0 until n) {
                        c[iOff + j] += aik * b[kOff + j]
                    }
                }
            }
        }
        val sec = ((System.nanoTime() - start) / 1_000_000_000.0).coerceAtLeast(0.001)
        val totalMops = (iterations.toDouble() * n * n * n * 2.0) / 1_000_000.0
        return totalMops / sec // MFLOPS / Ops
    }

    fun toTestResults(summary: BenchmarkSummary, profile: HomologationProfile): List<TestResult> {
        if (!summary.completed) return emptyList()
        return listOf(
            TestResult(
                id = "bench_cpu",
                name = "Benchmark CPU (Single / Multi-Core)",
                domain = TestDomain.PERFORMANCE,
                mode = TestExecutionMode.BENCHMARK,
                status = if (summary.cpuMultiScore >= 1200) TestStatus.PASS else TestStatus.WARN,
                value = "Single: ${summary.cpuSingleScore} | Multi: ${summary.cpuMultiScore}",
                details = "Carga determinística de cálculo paralelo em todos os núcleos"
            ),
            TestResult(
                id = "bench_storage_ram",
                name = "Benchmark Armazenamento (UFS) & RAM",
                domain = TestDomain.PERFORMANCE,
                mode = TestExecutionMode.BENCHMARK,
                status = if (summary.storageSeqReadMbps >= 150.0) TestStatus.PASS else TestStatus.WARN,
                value = String.format(Locale.US, "R: %.0f MB/s | W: %.0f MB/s | %d IOPS", summary.storageSeqReadMbps, summary.storageSeqWriteMbps, summary.storageRand4kIops),
                details = String.format(Locale.US, "Largura de banda RAM: %.0f MB/s", summary.ramBandwidthMbps)
            ),
            TestResult(
                id = "bench_ai",
                name = "Benchmark Inferência IA (GEMM)",
                domain = TestDomain.PERFORMANCE,
                mode = TestExecutionMode.BENCHMARK,
                status = TestStatus.PASS,
                value = String.format(Locale.US, "%.1f MOPS/s", summary.aiInferenceOpsPerSec),
                details = "Multiplicação matricial densa simulando inferência neural local"
            ),
            TestResult(
                id = "bench_thermal_stability",
                name = "Estabilidade Térmica (Throttling)",
                domain = TestDomain.BATTERY_THERMAL,
                mode = TestExecutionMode.BENCHMARK,
                status = when {
                    summary.thermalStabilityPct >= profile.minThermalStabilityPct && summary.thermalPeakTempC <= 46.0 -> TestStatus.PASS
                    summary.thermalStabilityPct >= profile.minThermalStabilityPct - 10 -> TestStatus.WARN
                    else -> TestStatus.FAIL
                },
                value = String.format(Locale.US, "%.1f%% estabilidade | Pico %.1f°C", summary.thermalStabilityPct, summary.thermalPeakTempC),
                details = String.format(Locale.US, "Temp inicial: %.1f°C | Limite do perfil: ≥ %d%%", summary.thermalStartTempC, profile.minThermalStabilityPct),
                criticalForProfiles = setOf(HomologationProfile.ENGINEERING)
            )
        )
    }
}
