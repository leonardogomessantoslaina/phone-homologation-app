package com.homologcert.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.homologcert.app.model.HomologationReport
import com.homologcert.app.model.TestStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

class ReportExportEngine(private val context: Context) {

    fun computeSha256(report: HomologationReport): String {
        val payload = "${report.reportId}|${report.createdAtIso}|${report.device.model}|${report.device.buildFingerprint}|${report.overallScore}|${report.verdict.name}|${report.results.size}"
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun toJson(report: HomologationReport): JSONObject {
        val hash = report.sha256Hash.ifBlank { computeSha256(report) }
        return JSONObject().apply {
            put("reportId", report.reportId)
            put("createdAt", report.createdAtIso)
            put("operatorName", report.operatorName)
            put("profile", report.profile.id)
            put("profileTitle", report.profile.title)
            put("verdict", report.verdict.label)
            put("overallScore", report.overallScore)
            put("securityScore", report.securityScore)
            put("cosmeticGrade", report.cosmeticGrade.code)
            put("cosmeticNotes", report.cosmeticNotes)
            put("sha256", hash)

            put("device", JSONObject().apply {
                put("manufacturer", report.device.manufacturer)
                put("brand", report.device.brand)
                put("model", report.device.model)
                put("deviceCode", report.device.deviceCode)
                put("soc", report.device.soc)
                put("androidVersion", report.device.androidVersion)
                put("sdkInt", report.device.sdkInt)
                put("securityPatch", report.device.securityPatch)
                put("ramTotalGb", String.format(Locale.US, "%.2f", report.device.ramTotalGb).toDouble())
                put("storageTotalGb", String.format(Locale.US, "%.2f", report.device.storageTotalGb).toDouble())
                put("imei", report.device.imeiManualOrRead)
                put("anatelCode", report.device.anatelCode)
                put("fingerprint", report.device.buildFingerprint)
            })

            put("benchmarks", JSONObject().apply {
                put("completed", report.benchmarks.completed)
                put("cpuSingleScore", report.benchmarks.cpuSingleScore)
                put("cpuMultiScore", report.benchmarks.cpuMultiScore)
                put("storageSeqReadMbps", report.benchmarks.storageSeqReadMbps)
                put("storageSeqWriteMbps", report.benchmarks.storageSeqWriteMbps)
                put("storageRand4kIops", report.benchmarks.storageRand4kIops)
                put("ramBandwidthMbps", report.benchmarks.ramBandwidthMbps)
                put("aiInferenceOpsPerSec", report.benchmarks.aiInferenceOpsPerSec)
                put("thermalStabilityPct", report.benchmarks.thermalStabilityPct)
                put("thermalStartTempC", report.benchmarks.thermalStartTempC)
                put("thermalPeakTempC", report.benchmarks.thermalPeakTempC)
            })

            put("blockers", JSONArray(report.blockers))

            val arr = JSONArray()
            report.results.forEach { r ->
                arr.put(JSONObject().apply {
                    put("id", r.id)
                    put("name", r.name)
                    put("domain", r.domain.label)
                    put("mode", r.mode.label)
                    put("status", r.status.name)
                    put("value", r.value)
                    put("details", r.details)
                })
            }
            put("results", arr)
        }
    }

    fun generateQrCode(content: String, sizePx: Int = 420): Bitmap? {
        return try {
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
                }
            }
            bmp
        } catch (_: Exception) {
            null
        }
    }

    fun exportPdf(report: HomologationReport): File {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, "Laudo_${report.reportId}.pdf")
        val pdf = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        var pageNum = 1

        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas: Canvas = page.canvas

        val titlePaint = Paint().apply {
            color = Color.rgb(15, 23, 42)
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val sectionPaint = Paint().apply {
            color = Color.rgb(30, 64, 175)
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint().apply {
            color = Color.rgb(30, 41, 59)
            textSize = 10f
        }
        val subtlePaint = Paint().apply {
            color = Color.rgb(100, 116, 139)
            textSize = 9f
        }

        var y = 48f
        canvas.drawText("HOMOLOGCERT — LAUDO TÉCNICO DE HOMOLOGAÇÃO", 36f, y, titlePaint)
        y += 18f
        canvas.drawText("ID: ${report.reportId} | Data: ${report.createdAtIso} | Perfil: ${report.profile.title}", 36f, y, subtlePaint)
        y += 22f

        val qrContent = "HOMOLOGCERT|${report.reportId}|${report.device.model}|${report.verdict.label}|SCORE:${report.overallScore}|HASH:${report.sha256Hash.take(16)}"
        generateQrCode(qrContent, 110)?.let { qr ->
            canvas.drawBitmap(qr, (pageWidth - 146).toFloat(), 34f, null)
        }

        canvas.drawText("VEREDITO: ${report.verdict.label}   |   SCORE GERAL: ${report.overallScore}/100   |   SEGURANÇA: ${report.securityScore}/100", 36f, y, sectionPaint)
        y += 16f
        canvas.drawText("Dispositivo: ${report.device.manufacturer} ${report.device.model} (${report.device.soc})", 36f, y, bodyPaint)
        y += 14f
        canvas.drawText("Android ${report.device.androidVersion} (API ${report.device.sdkInt}) | Patch: ${report.device.securityPatch} | Grade Estética: ${report.cosmeticGrade.code}", 36f, y, bodyPaint)
        y += 14f
        if (report.device.imeiManualOrRead.isNotBlank() || report.device.anatelCode.isNotBlank()) {
            canvas.drawText("IMEI: ${report.device.imeiManualOrRead.ifBlank { "N/D" }} | Anatel: ${report.device.anatelCode.ifBlank { "N/D" }}", 36f, y, bodyPaint)
            y += 14f
        }
        canvas.drawText("SHA-256: ${report.sha256Hash}", 36f, y, subtlePaint)
        y += 24f

        if (report.blockers.isNotEmpty()) {
            canvas.drawText("BLOQUEADORES CRÍTICOS:", 36f, y, sectionPaint)
            y += 14f
            report.blockers.forEach { blocker ->
                canvas.drawText("• $blocker", 42f, y, bodyPaint)
                y += 13f
            }
            y += 10f
        }

        canvas.drawText("RESULTADOS DETALHADOS (${report.results.size} verificações):", 36f, y, sectionPaint)
        y += 16f

        for (r in report.results) {
            if (y > pageHeight - 50) {
                pdf.finishPage(page)
                pageNum++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = 44f
            }
            val badge = when (r.status) {
                TestStatus.PASS -> "[PASS]"
                TestStatus.WARN -> "[WARN]"
                TestStatus.FAIL -> "[FAIL]"
                else -> "[N/A ]"
            }
            canvas.drawText("$badge ${r.name} — ${r.value}", 36f, y, bodyPaint)
            y += 12f
            if (r.details.isNotBlank()) {
                canvas.drawText("    ${r.details.take(96)}", 36f, y, subtlePaint)
                y += 13f
            }
        }

        pdf.finishPage(page)
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()
        return file
    }

    fun exportJsonFile(report: HomologationReport): File {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, "Laudo_${report.reportId}.json")
        file.writeText(toJson(report).toString(2))
        return file
    }

    suspend fun uploadToWebAgent(serverUrl: String, report: HomologationReport): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanBase = serverUrl.trimEnd('/')
            val url = URL("$cleanBase/api/reports")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 5000
                readTimeout = 8000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            val body = toJson(report).toString()
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val responseText = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText().orEmpty()
            conn.disconnect()
            if (code in 200..299) {
                Result.success("Sincronizado com sucesso (HTTP $code)")
            } else {
                Result.failure(Exception("HTTP $code: $responseText"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
