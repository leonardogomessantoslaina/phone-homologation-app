package com.homologcert.app.engine

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.Vibrator
import android.os.VibratorManager
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import androidx.biometric.BiometricManager
import com.homologcert.app.model.DeviceSnapshot
import com.homologcert.app.model.HomologationProfile
import com.homologcert.app.model.TestDomain
import com.homologcert.app.model.TestExecutionMode
import com.homologcert.app.model.TestResult
import com.homologcert.app.model.TestStatus
import java.util.Locale

class HardwareDiagnosticsEngine(private val context: Context) {

    fun collectDeviceSnapshot(imei: String = "", anatelCode: String = ""): DeviceSnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val ramGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)

        val stat = StatFs(Environment.getDataDirectory().path)
        val storageGb = (stat.blockCountLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)

        val socName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}".trim()
        } else {
            Build.HARDWARE
        }

        return DeviceSnapshot(
            manufacturer = Build.MANUFACTURER,
            brand = Build.BRAND,
            model = Build.MODEL,
            deviceCode = Build.DEVICE,
            board = Build.BOARD,
            hardware = Build.HARDWARE,
            soc = socName,
            androidVersion = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH,
            buildFingerprint = Build.FINGERPRINT,
            abiList = Build.SUPPORTED_ABIS.joinToString(", "),
            ramTotalGb = ramGb,
            storageTotalGb = storageGb,
            imeiManualOrRead = imei,
            anatelCode = anatelCode
        )
    }

    fun runAllAutomatedChecks(): List<TestResult> {
        val results = mutableListOf<TestResult>()
        results += safeRun("hw_display_specs", "Especificações do Display & Hz", TestDomain.DISPLAY) { checkDisplay() }
        results += safeRun("hw_camera_inventory", "Inventário Camera2 API & Lentes", TestDomain.CAMERA) { checkCameras() }
        results += safeRun("hw_audio_pipeline", "Áudio & Háptico", TestDomain.AUDIO_HAPTIC) { checkAudioAndHaptics() }
        results += safeRun("hw_sensors_inventory", "Inventário de Sensores", TestDomain.SENSORS) { checkSensors() }
        results += safeRun("hw_biometric_class", "Biometria", TestDomain.SENSORS) { checkBiometrics() }
        results += safeRun("hw_battery_health", "Bateria & Temperatura", TestDomain.BATTERY_THERMAL) { checkBattery() }
        results += safeRun("hw_ram_storage", "RAM & Armazenamento", TestDomain.PERFORMANCE) { checkMemoryAndStorage() }
        return results
    }

    private fun safeRun(
        fallbackId: String,
        fallbackName: String,
        domain: TestDomain,
        block: () -> List<TestResult>
    ): List<TestResult> {
        return try {
            block()
        } catch (t: Throwable) {
            listOf(
                TestResult(
                    id = fallbackId,
                    name = fallbackName,
                    domain = domain,
                    mode = TestExecutionMode.AUTO,
                    status = TestStatus.WARN,
                    value = "Leitura indisponível neste dispositivo",
                    details = t.message ?: t::class.java.simpleName
                )
            )
        }
    }

    private fun checkDisplay(): List<TestResult> {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager
        val display: Display? = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        val resMetrics = context.resources.displayMetrics
        val dm = DisplayMetrics()
        if (display != null) {
            @Suppress("DEPRECATION")
            display.getRealMetrics(dm)
        } else {
            dm.setTo(resMetrics)
        }

        val widthPx = if (dm.widthPixels > 0) dm.widthPixels else resMetrics.widthPixels
        val heightPx = if (dm.heightPixels > 0) dm.heightPixels else resMetrics.heightPixels
        val densityDpi = if (dm.densityDpi > 0) dm.densityDpi else resMetrics.densityDpi
        val refreshRate = display?.refreshRate ?: 60f
        val supportedRates = try {
            display?.supportedModes?.map { it.refreshRate.toInt() }?.distinct()?.sorted() ?: listOf(60)
        } catch (_: Throwable) {
            listOf(refreshRate.toInt())
        }
        val hdrTypes = try {
            @Suppress("DEPRECATION")
            display?.hdrCapabilities?.supportedHdrTypes?.size ?: 0
        } catch (_: Throwable) {
            0
        }
        val wideColor = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) display?.isWideColorGamut == true else false
        } catch (_: Throwable) {
            false
        }

        return listOf(
            TestResult(
                id = "hw_display_specs",
                name = "Especificações do Display & Hz",
                domain = TestDomain.DISPLAY,
                mode = TestExecutionMode.AUTO,
                status = if (widthPx > 0 && heightPx > 0) TestStatus.PASS else TestStatus.FAIL,
                value = "${widthPx}x${heightPx} @ ${String.format(Locale.US, "%.0f", refreshRate)}Hz",
                details = "DPI: $densityDpi | Taxas: ${supportedRates.joinToString("/")}Hz | HDR modos: $hdrTypes | Wide Color: $wideColor",
                criticalForProfiles = setOf(HomologationProfile.TRADE_IN, HomologationProfile.ENGINEERING)
            )
        )
    }

    private fun checkCameras(): List<TestResult> {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val results = mutableListOf<TestResult>()
        try {
            val ids = cm.cameraIdList
            var backCount = 0
            var frontCount = 0
            var hasFlash = false
            var bestLevel = "LEGACY"
            val levelOrder = listOf("LEGACY", "LIMITED", "EXTERNAL", "FULL", "LEVEL_3")

            val detailsList = mutableListOf<String>()
            for (id in ids) {
                val chars = cm.getCameraCharacteristics(id)
                val facing = when (chars.get(CameraCharacteristics.LENS_FACING)) {
                    CameraCharacteristics.LENS_FACING_BACK -> { backCount++; "Traseira" }
                    CameraCharacteristics.LENS_FACING_FRONT -> { frontCount++; "Frontal" }
                    else -> "Externa"
                }
                if (chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) hasFlash = true
                val level = when (chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
                    else -> "LEGACY"
                }
                if (levelOrder.indexOf(level) > levelOrder.indexOf(bestLevel)) {
                    bestLevel = level
                }
                val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
                val hasOis = oisModes?.any { it == CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON } == true
                detailsList += "ID $id ($facing, $level${if (hasOis) ", OIS" else ""})"
            }

            results += TestResult(
                id = "hw_camera_inventory",
                name = "Inventário Camera2 API & Lentes",
                domain = TestDomain.CAMERA,
                mode = TestExecutionMode.AUTO,
                status = if (ids.isNotEmpty() && backCount > 0 && frontCount > 0) TestStatus.PASS else TestStatus.WARN,
                value = "${ids.size} câmera(s) ($backCount trás / $frontCount frente) | $bestLevel",
                details = "Flash LED: ${if (hasFlash) "Sim" else "Não"} | ${detailsList.joinToString(" • ")}",
                criticalForProfiles = setOf(HomologationProfile.TRADE_IN, HomologationProfile.ENGINEERING)
            )
        } catch (e: Exception) {
            results += TestResult(
                id = "hw_camera_inventory",
                name = "Inventário Camera2 API & Lentes",
                domain = TestDomain.CAMERA,
                mode = TestExecutionMode.AUTO,
                status = TestStatus.FAIL,
                value = "Erro ao consultar Camera2",
                details = e.message ?: "Exceção desconhecida",
                criticalForProfiles = setOf(HomologationProfile.TRADE_IN, HomologationProfile.ENGINEERING)
            )
        }
        return results
    }

    private fun checkAudioAndHaptics(): List<TestResult> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val pm = context.packageManager
        val sampleRate = am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE) ?: "N/D"
        val framesPerBuffer = am.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER) ?: "N/D"
        val lowLatency = pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY)
        val proAudio = pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO)

        val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        val hasVibrator = vibrator.hasVibrator()
        val hasAmplitude = vibrator.hasAmplitudeControl()

        return listOf(
            TestResult(
                id = "hw_audio_pipeline",
                name = "Pipeline de Áudio & Baixa Latência",
                domain = TestDomain.AUDIO_HAPTIC,
                mode = TestExecutionMode.AUTO,
                status = TestStatus.PASS,
                value = "${sampleRate} Hz | Buffer: $framesPerBuffer frames",
                details = "Low-Latency: ${if (lowLatency) "Sim" else "Não"} | Pro Audio: ${if (proAudio) "Sim" else "Não"}"
            ),
            TestResult(
                id = "hw_vibrator_hw",
                name = "Hardware Háptico / Vibração",
                domain = TestDomain.AUDIO_HAPTIC,
                mode = TestExecutionMode.AUTO,
                status = if (hasVibrator) TestStatus.PASS else TestStatus.FAIL,
                value = if (hasVibrator) (if (hasAmplitude) "Motor Linear / Controle Amplitude" else "Presente (Padrão)") else "Ausente",
                details = "Motor vibratório detectado via sistema",
                criticalForProfiles = setOf(HomologationProfile.TRADE_IN)
            )
        )
    }

    private fun checkSensors(): List<TestResult> {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val allSensors = sm.getSensorList(Sensor.TYPE_ALL)
        val requiredMap = linkedMapOf(
            "Acelerômetro" to (sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null),
            "Giroscópio" to (sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null),
            "Magnetômetro" to (sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null),
            "Proximidade" to (sm.getDefaultSensor(Sensor.TYPE_PROXIMITY) != null),
            "Luz Ambiente" to (sm.getDefaultSensor(Sensor.TYPE_LIGHT) != null),
            "Barômetro" to (sm.getDefaultSensor(Sensor.TYPE_PRESSURE) != null)
        )
        val presentCore = listOf("Acelerômetro", "Proximidade", "Luz Ambiente").all { requiredMap[it] == true }
        val presentNames = requiredMap.filterValues { it }.keys.joinToString(", ")
        val missingNames = requiredMap.filterValues { !it }.keys.joinToString(", ").ifEmpty { "Nenhum" }

        return listOf(
            TestResult(
                id = "hw_sensors_inventory",
                name = "Inventário Completo de Sensores",
                domain = TestDomain.SENSORS,
                mode = TestExecutionMode.AUTO,
                status = if (presentCore) TestStatus.PASS else TestStatus.WARN,
                value = "${allSensors.size} sensores ativos",
                details = "Presentes: $presentNames | Ausentes: $missingNames",
                criticalForProfiles = setOf(HomologationProfile.TRADE_IN, HomologationProfile.ENGINEERING)
            )
        )
    }

    private fun checkBiometrics(): List<TestResult> {
        val bm = BiometricManager.from(context)
        val strong = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        val weak = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        val (status, label) = when {
            strong == BiometricManager.BIOMETRIC_SUCCESS -> TestStatus.PASS to "Biometria Forte (Classe 3) ativa"
            strong == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> TestStatus.PASS to "Hardware Classe 3 presente (sem digital cadastrada)"
            weak == BiometricManager.BIOMETRIC_SUCCESS || weak == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                TestStatus.WARN to "Apenas Biometria Fraca (Classe 2)"
            else -> TestStatus.FAIL to "Hardware biométrico indisponível"
        }

        return listOf(
            TestResult(
                id = "hw_biometric_class",
                name = "Biometria (Classe 3 / Forte)",
                domain = TestDomain.SENSORS,
                mode = TestExecutionMode.AUTO,
                status = status,
                value = label,
                details = "Validado via AndroidX BiometricManager (Strong/Weak)",
                criticalForProfiles = setOf(HomologationProfile.CORPORATE, HomologationProfile.INFOSEC)
            )
        )
    }

    private fun checkBattery(): List<TestResult> {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val tempC = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val healthCode = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
        val healthLabel = when (healthCode) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Boa (GOOD)"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Superaquecida"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Morta (DEAD)"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Sobretensão"
            BatteryManager.BATTERY_HEALTH_COLD -> "Fria"
            else -> "Desconhecida"
        }
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val chargeSource = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "Carregador AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> "Em bateria"
        }

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val currentNowUa = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val chargeCounterUah = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        val estimatedCapacityMah = if (pct > 5 && chargeCounterUah > 0) {
            ((chargeCounterUah / 1000.0) / (pct / 100.0)).toInt()
        } else 0

        val status = when {
            healthCode == BatteryManager.BATTERY_HEALTH_GOOD && tempC in 10.0..42.0 -> TestStatus.PASS
            healthCode == BatteryManager.BATTERY_HEALTH_DEAD || healthCode == BatteryManager.BATTERY_HEALTH_OVERHEAT -> TestStatus.FAIL
            else -> TestStatus.WARN
        }

        return listOf(
            TestResult(
                id = "hw_battery_health",
                name = "Saúde da Bateria, Tensão & Temperatura",
                domain = TestDomain.BATTERY_THERMAL,
                mode = TestExecutionMode.AUTO,
                status = status,
                value = "$pct% | $healthLabel | ${String.format(Locale.US, "%.1f", tempC)}°C",
                details = "Tensão: ${voltageMv}mV | Corrente: ${currentNowUa / 1000}mA | Fonte: $chargeSource" +
                    if (estimatedCapacityMah > 0) " | Capacidade est.: ${estimatedCapacityMah}mAh" else "",
                criticalForProfiles = setOf(HomologationProfile.TRADE_IN, HomologationProfile.CORPORATE, HomologationProfile.ENGINEERING)
            )
        )
    }

    private fun checkMemoryAndStorage(): List<TestResult> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalRamGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
        val availRamGb = memInfo.availMem / (1024.0 * 1024.0 * 1024.0)

        val stat = StatFs(Environment.getDataDirectory().path)
        val totalStorageGb = (stat.blockCountLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
        val freeStorageGb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)

        return listOf(
            TestResult(
                id = "hw_ram_storage",
                name = "Memória RAM & Armazenamento Interno",
                domain = TestDomain.PERFORMANCE,
                mode = TestExecutionMode.AUTO,
                status = if (totalRamGb >= 2.0 && totalStorageGb >= 16.0) TestStatus.PASS else TestStatus.WARN,
                value = String.format(Locale.US, "RAM %.1f GB | Storage %.1f GB", totalRamGb, totalStorageGb),
                details = String.format(Locale.US, "RAM livre: %.1f GB | Storage livre: %.1f GB", availRamGb, freeStorageGb),
                criticalForProfiles = setOf(HomologationProfile.TRADE_IN, HomologationProfile.CORPORATE)
            )
        )
    }
}
