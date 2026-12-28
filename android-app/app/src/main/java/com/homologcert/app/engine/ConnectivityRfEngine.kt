package com.homologcert.app.engine

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.os.Build
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellSignalStrengthNr
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.homologcert.app.model.HomologationProfile
import com.homologcert.app.model.TestDomain
import com.homologcert.app.model.TestExecutionMode
import com.homologcert.app.model.TestResult
import com.homologcert.app.model.TestStatus

class ConnectivityRfEngine(private val context: Context) {

    fun runAllConnectivityChecks(): List<TestResult> {
        return listOf(
            safeCheck("rf_cellular_modem", "Modem Celular, SIM/eSIM & RF (4G/5G)") { checkCellularRf() },
            safeCheck("rf_wifi", "Wi-Fi (2.4 / 5 / 6 GHz) & Link") { checkWifi() },
            safeCheck("rf_bluetooth", "Bluetooth & BLE") { checkBluetooth() },
            safeCheck("rf_nfc_uwb", "NFC (Pagamentos HCE) & UWB") { checkNfcAndUwb() },
            safeCheck("rf_gnss", "GNSS (GPS / GLONASS / Galileo)") { checkGnss() }
        )
    }

    private fun safeCheck(id: String, name: String, block: () -> TestResult): TestResult {
        return try {
            block()
        } catch (t: Throwable) {
            TestResult(
                id = id,
                name = name,
                domain = TestDomain.CONNECTIVITY_RF,
                mode = TestExecutionMode.AUTO,
                status = TestStatus.WARN,
                value = "Indisponível ou permissão restrita",
                details = t.message ?: t::class.java.simpleName
            )
        }
    }

    private fun checkCellularRf(): TestResult {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            ?: return TestResult("rf_cellular_modem", "Modem Celular", TestDomain.CONNECTIVITY_RF, TestExecutionMode.AUTO, TestStatus.NOT_SUPPORTED, "Sem telefonia")
        val pm = context.packageManager
        val hasEuicc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_EUICC)
        } else false

        val simState = when (tm.simState) {
            TelephonyManager.SIM_STATE_READY -> "SIM Pronto"
            TelephonyManager.SIM_STATE_ABSENT -> "Sem SIM"
            TelephonyManager.SIM_STATE_PIN_REQUIRED -> "PIN Requerido"
            TelephonyManager.SIM_STATE_NETWORK_LOCKED -> "Bloqueado Operadora (SIM Lock)"
            else -> "Indefinido (${tm.simState})"
        }
        val operator = (tm.networkOperatorName ?: "").ifBlank { "Sem rede" }
        val slots = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) tm.activeModemCount else 1

        var netTypeLabel = "N/D"
        var rfMetrics = ""
        val hasPhonePerm = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        val hasLocPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

        if (hasPhonePerm) {
            try {
                @Suppress("DEPRECATION")
                val dataType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) tm.dataNetworkType else tm.networkType
                netTypeLabel = when (dataType) {
                    TelephonyManager.NETWORK_TYPE_NR -> "5G NR"
                    TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
                    TelephonyManager.NETWORK_TYPE_HSPAP, TelephonyManager.NETWORK_TYPE_UMTS -> "3G"
                    TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_GPRS -> "2G"
                    else -> "Sem dados ($dataType)"
                }
            } catch (_: SecurityException) {
                netTypeLabel = "Permissão restrita"
            }
        }

        if (hasLocPerm) {
            try {
                val cellList = tm.allCellInfo
                val nr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cellList?.filterIsInstance<CellInfoNr>()?.firstOrNull { it.isRegistered }
                } else null
                val lte = cellList?.filterIsInstance<CellInfoLte>()?.firstOrNull { it.isRegistered }

                rfMetrics = when {
                    nr != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                        val sig = nr.cellSignalStrength as? CellSignalStrengthNr
                        "5G SS-RSRP: ${sig?.ssRsrp ?: "N/D"} dBm | SINR: ${sig?.ssSinr ?: "N/D"} dB"
                    }
                    lte != null -> {
                        val sig = lte.cellSignalStrength
                        "LTE RSRP: ${sig.rsrp} dBm | RSRQ: ${sig.rsrq} dB | PCI: ${lte.cellIdentity.pci}"
                    }
                    else -> "Sem célula registrada"
                }
            } catch (_: SecurityException) {
                rfMetrics = "Permissão localização necessária para RSRP/SINR"
            }
        } else {
            rfMetrics = "Conceda Localização para telemetria RSRP/RSRQ/5G"
        }

        val status = when {
            tm.simState == TelephonyManager.SIM_STATE_NETWORK_LOCKED -> TestStatus.FAIL
            tm.simState == TelephonyManager.SIM_STATE_READY -> TestStatus.PASS
            else -> TestStatus.WARN
        }

        return TestResult(
            id = "rf_cellular_modem",
            name = "Modem Celular, SIM/eSIM & RF (4G/5G)",
            domain = TestDomain.CONNECTIVITY_RF,
            mode = TestExecutionMode.AUTO,
            status = status,
            value = "$simState | $operator ($netTypeLabel)",
            details = "Modems/Slots: $slots | eSIM: ${if (hasEuicc) "Sim" else "Não"} | $rfMetrics",
            criticalForProfiles = setOf(HomologationProfile.TRADE_IN, HomologationProfile.ENGINEERING)
        )
    }

    private fun checkWifi(): TestResult {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeCaps = cm.getNetworkCapabilities(cm.activeNetwork)
        val wifiConnected = activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

        val support5Ghz = wm.is5GHzBandSupported
        val support6Ghz = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) wm.is6GHzBandSupported else false
        @Suppress("DEPRECATION")
        val info = wm.connectionInfo
        val speedMbps = info?.linkSpeed ?: 0
        val rssi = info?.rssi ?: -127
        val freq = info?.frequency ?: 0

        val status = when {
            !wm.isWifiEnabled -> TestStatus.WARN
            wifiConnected && rssi > -85 -> TestStatus.PASS
            wm.isWifiEnabled -> TestStatus.PASS
            else -> TestStatus.FAIL
        }

        return TestResult(
            id = "rf_wifi",
            name = "Wi-Fi (2.4 / 5 / 6 GHz) & Link",
            domain = TestDomain.CONNECTIVITY_RF,
            mode = TestExecutionMode.AUTO,
            status = status,
            value = if (wifiConnected) "Conectado (${speedMbps} Mbps | ${rssi} dBm)" else if (wm.isWifiEnabled) "Ativo (sem rede)" else "Desativado",
            details = "Freq: ${freq}MHz | 5GHz: ${if (support5Ghz) "Sim" else "Não"} | 6GHz (Wi-Fi 6E/7): ${if (support6Ghz) "Sim" else "Não"}",
            criticalForProfiles = setOf(HomologationProfile.TRADE_IN, HomologationProfile.ENGINEERING)
        )
    }

    private fun checkBluetooth(): TestResult {
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = bm.adapter
        val pm = context.packageManager
        val hasBle = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

        val (status, value) = when {
            adapter == null -> TestStatus.FAIL to "Adaptador Bluetooth ausente"
            adapter.isEnabled -> TestStatus.PASS to "Ativo (${if (hasBle) "BT + BLE" else "BT Clássico"})"
            else -> TestStatus.WARN to "Hardware presente (Desligado)"
        }

        return TestResult(
            id = "rf_bluetooth",
            name = "Bluetooth & BLE",
            domain = TestDomain.CONNECTIVITY_RF,
            mode = TestExecutionMode.AUTO,
            status = status,
            value = value,
            details = "Suporte BLE: ${if (hasBle) "Sim" else "Não"}",
            criticalForProfiles = setOf(HomologationProfile.TRADE_IN)
        )
    }

    private fun checkNfcAndUwb(): TestResult {
        val nfc = NfcAdapter.getDefaultAdapter(context)
        val pm = context.packageManager
        val hasHce = pm.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)
        val hasUwb = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            pm.hasSystemFeature(PackageManager.FEATURE_UWB)
        } else false

        val (status, value) = when {
            nfc == null -> TestStatus.NOT_SUPPORTED to "NFC ausente neste modelo"
            nfc.isEnabled -> TestStatus.PASS to "NFC Ativo (HCE: ${if (hasHce) "Sim" else "Não"})"
            else -> TestStatus.WARN to "NFC presente (Desligado)"
        }

        return TestResult(
            id = "rf_nfc_uwb",
            name = "NFC (Pagamentos HCE) & UWB",
            domain = TestDomain.CONNECTIVITY_RF,
            mode = TestExecutionMode.AUTO,
            status = status,
            value = value,
            details = "UWB (Ultra-Wideband): ${if (hasUwb) "Suportado" else "Não suportado"}"
        )
    }

    private fun checkGnss(): TestResult {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val pm = context.packageManager
        val hasGpsHw = pm.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS)
        val gpsEnabled = try {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
        } catch (_: Exception) {
            false
        }

        val status = when {
            !hasGpsHw -> TestStatus.FAIL
            gpsEnabled -> TestStatus.PASS
            else -> TestStatus.WARN
        }

        return TestResult(
            id = "rf_gnss",
            name = "GNSS (GPS / GLONASS / Galileo)",
            domain = TestDomain.CONNECTIVITY_RF,
            mode = TestExecutionMode.AUTO,
            status = status,
            value = if (gpsEnabled) "Receptor GNSS ativo" else if (hasGpsHw) "Hardware OK (GPS desligado)" else "Ausente",
            details = "Hardware GPS: ${if (hasGpsHw) "Sim" else "Não"} | Provedor ativo: ${if (gpsEnabled) "Sim" else "Não"}",
            criticalForProfiles = setOf(HomologationProfile.TRADE_IN, HomologationProfile.ENGINEERING)
        )
    }
}
