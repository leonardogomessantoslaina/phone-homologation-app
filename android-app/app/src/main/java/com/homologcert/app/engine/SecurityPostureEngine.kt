package com.homologcert.app.engine

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.MediaDrm
import android.os.Build
import android.provider.Settings
import com.homologcert.app.model.HomologationProfile
import com.homologcert.app.model.TestDomain
import com.homologcert.app.model.TestExecutionMode
import com.homologcert.app.model.TestResult
import com.homologcert.app.model.TestStatus
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID

class SecurityPostureEngine(private val context: Context) {

    fun runSecurityAudit(profile: HomologationProfile): List<TestResult> {
        return listOf(
            safeCheck("sec_root_magisk", "Detecção de Root / Magisk / KernelSU") { checkRootAndMagisk() },
            safeCheck("sec_hooking_frida", "Anti-Tampering (Frida / Xposed / LSPosed)") { checkHookingAndFrida() },
            safeCheck("sec_bootloader_vb", "Bootloader & Android Verified Boot") { checkBootloaderAndVerifiedBoot() },
            safeCheck("sec_selinux", "Estado do SELinux") { checkSelinux() },
            safeCheck("sec_encryption", "Criptografia de Armazenamento (FBE)") { checkDeviceEncryption() },
            safeCheck("sec_patch_level", "Nível de Patch de Segurança Android") { checkSecurityPatchFreshness(profile) },
            safeCheck("sec_adb_dev_options", "Depuração USB (ADB) & Opções de Desenvolvedor") { checkDebugAndDevOptions() },
            safeCheck("sec_user_ca_certs", "Certificados CA de Usuário (Risco MITM)") { checkUserCaCertificates() },
            safeCheck("sec_hardware_keystore", "Hardware Keystore / StrongBox (TEE/SE)") { checkHardwareKeystoreAndStrongBox() },
            safeCheck("sec_widevine_drm", "Widevine DRM (Nível de Segurança)") { checkWidevineDrm() },
            safeCheck("sec_lockscreen", "Bloqueio de Tela Seguro") { checkLockScreen() },
            safeCheck("sec_sideload_audit", "Auditoria de Apps Instalados") { checkSideloadedAppsAudit() }
        )
    }

    private fun safeCheck(id: String, name: String, block: () -> TestResult): TestResult {
        return try {
            block()
        } catch (t: Throwable) {
            TestResult(
                id = id,
                name = name,
                domain = TestDomain.SECURITY,
                mode = TestExecutionMode.AUTO,
                status = TestStatus.WARN,
                value = "Não foi possível auditar neste aparelho",
                details = t.message ?: t::class.java.simpleName
            )
        }
    }

    private fun getSystemProperty(prop: String): String {
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("getprop", prop))
            process.inputStream.bufferedReader().readText().trim()
        } catch (_: Exception) {
            ""
        }
    }

    private fun checkRootAndMagisk(): TestResult {
        val suPaths = listOf(
            "/system/bin/su", "/system/xbin/su", "/sbin/su",
            "/su/bin/su", "/data/local/su", "/data/local/bin/su",
            "/data/local/xbin/su", "/vendor/bin/su"
        )
        val foundPaths = suPaths.filter { File(it).exists() }
        val testKeys = Build.TAGS?.contains("test-keys") == true

        val rootPackages = listOf(
            "com.topjohnwu.magisk",
            "eu.chainfire.supersu",
            "me.weishu.kernelsu",
            "com.koushikdutta.superuser",
            "com.noshufou.android.su"
        )
        val pm = context.packageManager
        val foundPkgs = rootPackages.filter { pkg ->
            try {
                pm.getPackageInfo(pkg, 0)
                true
            } catch (_: Exception) {
                false
            }
        }

        val compromised = foundPaths.isNotEmpty() || foundPkgs.isNotEmpty() || testKeys
        return TestResult(
            id = "sec_root_magisk",
            name = "Detecção de Root / Magisk / KernelSU",
            domain = TestDomain.SECURITY,
            mode = TestExecutionMode.AUTO,
            status = if (!compromised) TestStatus.PASS else TestStatus.FAIL,
            value = if (!compromised) "Limpo (Sem indícios de Root)" else "ROOT DETECTADO",
            details = if (!compromised) {
                "Sem binários su, pacotes root ou build test-keys"
            } else {
                "Paths: ${foundPaths.size} | Pkgs: ${foundPkgs.joinToString()} | test-keys: $testKeys"
            },
            criticalForProfiles = setOf(HomologationProfile.TRADE_IN, HomologationProfile.CORPORATE, HomologationProfile.INFOSEC)
        )
    }

    private fun checkHookingAndFrida(): TestResult {
        val fridaPortOpen = try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", 27042), 150)
                true
            }
        } catch (_: Exception) {
            false
        }

        val hookPackages = listOf(
            "de.robv.android.xposed.installer",
            "org.lsposed.manager",
            "io.github.lsposed.manager"
        )
        val pm = context.packageManager
        val foundHooks = hookPackages.filter { pkg ->
            try {
                pm.getPackageInfo(pkg, 0); true
            } catch (_: Exception) {
                false
            }
        }

        val detected = fridaPortOpen || foundHooks.isNotEmpty()
        return TestResult(
            id = "sec_hooking_frida",
            name = "Anti-Tampering (Frida / Xposed / LSPosed)",
            domain = TestDomain.SECURITY,
            mode = TestExecutionMode.AUTO,
            status = if (!detected) TestStatus.PASS else TestStatus.FAIL,
            value = if (!detected) "Sem frameworks de instrumentação" else "HOOKING DETECTADO",
            details = "Porta Frida 27042: ${if (fridaPortOpen) "ABERTA" else "Fechada"} | Xposed/LSPosed: ${foundHooks.ifEmpty { listOf("Nenhum") }.joinToString()}",
            criticalForProfiles = setOf(HomologationProfile.INFOSEC, HomologationProfile.CORPORATE)
        )
    }

    private fun checkBootloaderAndVerifiedBoot(): TestResult {
        val vbState = getSystemProperty("ro.boot.verifiedbootstate").lowercase()
        val flashLocked = getSystemProperty("ro.boot.flash.locked")
        val vbmetaState = getSystemProperty("ro.boot.vbmeta.device_state").lowercase()

        val status = when {
            vbState == "green" || flashLocked == "1" || vbmetaState == "locked" -> TestStatus.PASS
            vbState == "orange" || flashLocked == "0" || vbmetaState == "unlocked" -> TestStatus.FAIL
            else -> TestStatus.WARN
        }
        val label = when (status) {
            TestStatus.PASS -> "Bootloader Bloqueado (Verified Boot: ${vbState.ifBlank { "locked" }.uppercase()})"
            TestStatus.FAIL -> "BOOTLOADER DESBLOQUEADO (${vbState.ifBlank { vbmetaState }.uppercase()})"
            else -> "Estado não exposto ao app (validar via ADB)"
        }

        return TestResult(
            id = "sec_bootloader_vb",
            name = "Bootloader & Android Verified Boot",
            domain = TestDomain.SECURITY,
            mode = TestExecutionMode.AUTO,
            status = status,
            value = label,
            details = "verifiedbootstate=$vbState | flash.locked=$flashLocked | vbmeta=$vbmetaState",
            criticalForProfiles = setOf(HomologationProfile.TRADE_IN, HomologationProfile.CORPORATE, HomologationProfile.INFOSEC)
        )
    }

    private fun checkSelinux(): TestResult {
        val enforceFile = try {
            File("/sys/fs/selinux/enforce").readText().trim()
        } catch (_: Exception) {
            ""
        }
        val prop = getSystemProperty("ro.boot.selinux").lowercase()
        val (status, value) = when {
            enforceFile == "1" || (enforceFile.isEmpty() && prop != "permissive" && prop != "disabled") ->
                TestStatus.PASS to "Enforcing (Proteção MAC ativa)"
            enforceFile == "0" || prop == "permissive" ->
                TestStatus.FAIL to "PERMISSIVE (Segurança degradada)"
            else -> TestStatus.WARN to "Indeterminado ($prop)"
        }
        return TestResult(
            id = "sec_selinux",
            name = "Estado do SELinux",
            domain = TestDomain.SECURITY,
            mode = TestExecutionMode.AUTO,
            status = status,
            value = value,
            details = "Controle de acesso obrigatório do kernel Linux",
            criticalForProfiles = setOf(HomologationProfile.INFOSEC, HomologationProfile.CORPORATE)
        )
    }

    private fun checkDeviceEncryption(): TestResult {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        @Suppress("DEPRECATION")
        val encStatus = dpm.storageEncryptionStatus
        val (status, label) = when (encStatus) {
            DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER -> TestStatus.PASS to "Ativa (File-Based Encryption - FBE)"
            DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE -> TestStatus.PASS to "Ativa (Full-Disk Encryption)"
            DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY -> TestStatus.WARN to "Ativa com chave padrão (sem PIN)"
            else -> TestStatus.FAIL to "Descriptografado / Inativa"
        }
        return TestResult(
            id = "sec_encryption",
            name = "Criptografia de Armazenamento (FBE)",
            domain = TestDomain.SECURITY,
            mode = TestExecutionMode.AUTO,
            status = status,
            value = label,
            details = "Status DPM: $encStatus",
            criticalForProfiles = setOf(HomologationProfile.CORPORATE, HomologationProfile.INFOSEC)
        )
    }

    private fun checkSecurityPatchFreshness(profile: HomologationProfile): TestResult {
        val patchStr = Build.VERSION.SECURITY_PATCH
        val daysOld = try {
            val patchDate = LocalDate.parse(patchStr)
            ChronoUnit.DAYS.between(patchDate, LocalDate.now()).toInt()
        } catch (_: Exception) {
            -1
        }

        val status = when {
            daysOld < 0 -> TestStatus.WARN
            daysOld <= profile.maxPatchAgeDays -> TestStatus.PASS
            daysOld <= profile.maxPatchAgeDays * 2 -> TestStatus.WARN
            else -> TestStatus.FAIL
        }

        return TestResult(
            id = "sec_patch_level",
            name = "Nível de Patch de Segurança Android",
            domain = TestDomain.SECURITY,
            mode = TestExecutionMode.AUTO,
            status = status,
            value = "$patchStr (${if (daysOld >= 0) "$daysOld dias" else "N/D"})",
            details = "Limite do perfil ${profile.title}: até ${profile.maxPatchAgeDays} dias",
            criticalForProfiles = setOf(HomologationProfile.CORPORATE, HomologationProfile.INFOSEC)
        )
    }

    private fun checkDebugAndDevOptions(): TestResult {
        val adbEnabled = Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        val devEnabled = Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1

        val status = when {
            adbEnabled -> TestStatus.WARN
            devEnabled -> TestStatus.WARN
            else -> TestStatus.PASS
        }
        return TestResult(
            id = "sec_adb_dev_options",
            name = "Depuração USB (ADB) & Opções de Desenvolvedor",
            domain = TestDomain.SECURITY,
            mode = TestExecutionMode.AUTO,
            status = status,
            value = if (!adbEnabled && !devEnabled) "Desativados (Seguro)" else "ADB=${if (adbEnabled) "ON" else "OFF"} | Dev=${if (devEnabled) "ON" else "OFF"}",
            details = "Para entrega final ao usuário/frota, recomenda-se desativar ADB e Opções de Desenvolvedor",
            criticalForProfiles = setOf(HomologationProfile.INFOSEC)
        )
    }

    private fun checkUserCaCertificates(): TestResult {
        val userCerts = mutableListOf<String>()
        try {
            val ks = KeyStore.getInstance("AndroidCAStore")
            ks.load(null)
            val aliases = ks.aliases()
            while (aliases.hasMoreElements()) {
                val alias = aliases.nextElement()
                if (alias.startsWith("user:")) {
                    userCerts += alias
                }
            }
        } catch (_: Exception) {
        }

        return TestResult(
            id = "sec_user_ca_certs",
            name = "Certificados CA de Usuário (Risco MITM)",
            domain = TestDomain.SECURITY,
            mode = TestExecutionMode.AUTO,
            status = if (userCerts.isEmpty()) TestStatus.PASS else TestStatus.FAIL,
            value = if (userCerts.isEmpty()) "0 certificados de usuário" else "${userCerts.size} CA(s) de usuário instalado(s)",
            details = if (userCerts.isEmpty()) "Sem risco de interceptação TLS por CA manual" else "Aliases: ${userCerts.take(3).joinToString()}",
            criticalForProfiles = setOf(HomologationProfile.INFOSEC, HomologationProfile.CORPORATE)
        )
    }

    private fun checkHardwareKeystoreAndStrongBox(): TestResult {
        val pm = context.packageManager
        val hasStrongBox = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        } else false

        return TestResult(
            id = "sec_hardware_keystore",
            name = "Hardware Keystore / StrongBox (TEE/SE)",
            domain = TestDomain.SECURITY,
            mode = TestExecutionMode.AUTO,
            status = if (hasStrongBox) TestStatus.PASS else TestStatus.WARN,
            value = if (hasStrongBox) "StrongBox Hardware Security Module ativo" else "TEE Padrão (sem StrongBox dedicado)",
            details = "Armazenamento criptográfico isolado em hardware para chaves e credenciais",
            criticalForProfiles = setOf(HomologationProfile.INFOSEC)
        )
    }

    private fun checkWidevineDrm(): TestResult {
        val widevineUuid = UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L)
        return try {
            val drm = MediaDrm(widevineUuid)
            val level = drm.getPropertyString("securityLevel")
            val vendor = drm.getPropertyString(MediaDrm.PROPERTY_VENDOR)
            val version = drm.getPropertyString(MediaDrm.PROPERTY_VERSION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) drm.close() else @Suppress("DEPRECATION") drm.release()

            TestResult(
                id = "sec_widevine_drm",
                name = "Widevine DRM (Nível de Segurança)",
                domain = TestDomain.SECURITY,
                mode = TestExecutionMode.AUTO,
                status = if (level.equals("L1", ignoreCase = true)) TestStatus.PASS else TestStatus.WARN,
                value = "Widevine $level",
                details = "Vendor: $vendor | Versão: $version (L1 requerido para HD/4K e integridade TEE)",
                criticalForProfiles = setOf(HomologationProfile.ENGINEERING, HomologationProfile.INFOSEC)
            )
        } catch (e: Exception) {
            TestResult(
                id = "sec_widevine_drm",
                name = "Widevine DRM (Nível de Segurança)",
                domain = TestDomain.SECURITY,
                mode = TestExecutionMode.AUTO,
                status = TestStatus.FAIL,
                value = "Indisponível",
                details = e.message ?: "Erro ao consultar MediaDrm"
            )
        }
    }

    private fun checkLockScreen(): TestResult {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        val secure = km.isDeviceSecure
        return TestResult(
            id = "sec_lockscreen",
            name = "Bloqueio de Tela Seguro (PIN/Senha/Biometria)",
            domain = TestDomain.SECURITY,
            mode = TestExecutionMode.AUTO,
            status = if (secure) TestStatus.PASS else TestStatus.WARN,
            value = if (secure) "Configurado" else "Sem senha de bloqueio",
            details = "Necessário para proteção de dados em repouso em uso corporativo",
            criticalForProfiles = setOf(HomologationProfile.CORPORATE, HomologationProfile.INFOSEC)
        )
    }

    private fun checkSideloadedAppsAudit(): TestResult {
        val pm = context.packageManager
        val trustedStores = setOf(
            "com.android.vending",
            "com.sec.android.app.samsungapps",
            "com.huawei.appmarket",
            "com.xiaomi.mipicks",
            "com.motorola.appdirect"
        )
        var userApps = 0
        val sideloaded = mutableListOf<String>()

        try {
            val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            for (app in apps) {
                val isSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                if (!isSystem && app.packageName != context.packageName) {
                    userApps++
                    val installer = try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            pm.getInstallSourceInfo(app.packageName).installingPackageName
                        } else {
                            @Suppress("DEPRECATION")
                            pm.getInstallerPackageName(app.packageName)
                        }
                    } catch (_: Exception) {
                        null
                    }
                    if (installer == null || installer !in trustedStores) {
                        sideloaded += app.packageName
                    }
                }
            }
        } catch (_: Exception) {
        }

        val status = when {
            sideloaded.isEmpty() -> TestStatus.PASS
            sideloaded.size <= 2 -> TestStatus.WARN
            else -> TestStatus.FAIL
        }
        return TestResult(
            id = "sec_sideload_audit",
            name = "Auditoria de Apps Instalados (Sideload / Fontes Desconhecidas)",
            domain = TestDomain.SECURITY,
            mode = TestExecutionMode.AUTO,
            status = status,
            value = "${sideloaded.size} app(s) fora de lojas oficiais (de $userApps apps)",
            details = if (sideloaded.isEmpty()) "Todos os apps de usuário vieram de lojas oficiais" else "Exemplos: ${sideloaded.take(4).joinToString()}",
            criticalForProfiles = setOf(HomologationProfile.INFOSEC, HomologationProfile.CORPORATE)
        )
    }
}
