package com.filipepimentel.andebolcast

import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.os.Build
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import java.util.Locale
import kotlin.math.atan
import kotlin.math.roundToInt

/** O que a câmara está mesmo a entregar, atualizado a cada imagem. */
class Entrega : CameraCaptureSession.CaptureCallback() {
    @Volatile var imagens = 0
        private set
    @Volatile var focal: Float? = null
        private set
    /** Lentes internas que responderam. */
    @Volatile var fisicas: Set<String> = emptySet()
        private set

    @Suppress("DEPRECATION")
    override fun onCaptureCompleted(s: CameraCaptureSession, pedido: CaptureRequest, r: TotalCaptureResult) {
        imagens++
        focal = r.get(CaptureResult.LENS_FOCAL_LENGTH)
        if (Build.VERSION.SDK_INT >= 28) fisicas = r.physicalCameraResults.keys.toSet()
    }
}

/** Descobre as câmaras traseiras do telemóvel, incluindo a grande angular. */
class Camaras(contexto: Context, private val fornecedor: ProcessCameraProvider) {
    private val gestor = contexto.getSystemService(CameraManager::class.java)
    private val versao = runCatching {
        contexto.packageManager.getPackageInfo(contexto.packageName, 0).versionName
    }.getOrNull() ?: "?"

    private fun idDe(info: CameraInfo) = Camera2CameraInfo.from(info).cameraId

    private fun caracteristicas(id: String): CameraCharacteristics? =
        runCatching { gestor.getCameraCharacteristics(id) }.getOrNull()

    private fun aproximacao(c: CameraCharacteristics): Float? {
        val focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.minOrNull()
        val sensor = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        return if (focal != null && sensor != null && sensor.width > 0) focal / sensor.width else null
    }

    private fun limitesDeZoom(c: CameraCharacteristics): Pair<Float, Float> {
        if (Build.VERSION.SDK_INT >= 30) {
            c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.let { return it.lower to it.upper }
        }
        return 1f to (c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f)
    }

    /** Exclui sensores auxiliares (profundidade, macro pequena) que não servem para filmar. */
    private fun serveParaVideo(c: CameraCharacteristics): Boolean {
        val capacidades = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: return false
        if (CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE !in capacidades) return false
        val tamanhos = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?.getOutputSizes(SurfaceTexture::class.java) ?: return false
        return tamanhos.any { it.width >= 1280 && it.height >= 720 }
    }

    fun planear(): PlanoZoom? {
        val traseiras = CameraSelector.DEFAULT_BACK_CAMERA.filter(fornecedor.availableCameraInfos)
        val primeira = traseiras.firstOrNull() ?: return null
        fun lente(info: CameraInfo): Lente? {
            val id = idDe(info)
            val c = caracteristicas(id) ?: return null
            val estado = info.zoomState.value
            val (min, max) = if (estado != null) {
                estado.minZoomRatio to estado.maxZoomRatio
            } else {
                limitesDeZoom(c)
            }
            return Lente(id, aproximacao(c) ?: 1f, min, max)
        }
        val principal = lente(primeira) ?: return null
        val outras = traseiras.drop(1)
            .filter { info -> caracteristicas(idDe(info))?.let(::serveParaVideo) == true }
            .mapNotNull(::lente)
        // Lentes escondidas dentro da câmara principal
        val fisicas = if (Build.VERSION.SDK_INT >= 28) {
            caracteristicas(principal.id)?.physicalCameraIds.orEmpty().mapNotNull { id ->
                val c = caracteristicas(id)?.takeIf(::serveParaVideo) ?: return@mapNotNull null
                val a = aproximacao(c) ?: return@mapNotNull null
                val (_, max) = limitesDeZoom(c)
                Lente(principal.id, a, 1f, max, fisica = id)
            }
        } else {
            emptyList()
        }
        return PlanoZoom.planear(principal, outras + fisicas)
    }

    fun seletor(lente: Lente): CameraSelector {
        return CameraSelector.Builder().addCameraFilter { lista ->
            lista.filter { idDe(it) == lente.id }
        }.build()
    }

    /** Texto para perceber, num telemóvel concreto, que lentes a aplicação consegue ver. */
    fun relatorio(plano: PlanoZoom?, pedida: String?, entrega: Entrega): String = buildString {
        fun n(v: Float) = String.format(Locale.US, "%.2f", v)
        appendLine("Telemóvel: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})")
        appendLine("Aplicação: versão $versao")
        val listadas = runCatching { gestor.cameraIdList.toList() }.getOrDefault(emptyList())
        val usaveis = fornecedor.availableCameraInfos.map(::idDe)
        fun descrever(id: String, nota: String) {
            val c = caracteristicas(id) ?: return
            val lado = when (c.get(CameraCharacteristics.LENS_FACING)) {
                CameraCharacteristics.LENS_FACING_BACK -> "traseira"
                CameraCharacteristics.LENS_FACING_FRONT -> "frontal"
                else -> "externa"
            }
            val focais = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                ?.joinToString("/") { n(it) } ?: "?"
            val angulo = aproximacao(c)?.let { "${(2 * atan(0.5 / it) * 180 / Math.PI).roundToInt()}°" } ?: "?"
            val (min, max) = limitesDeZoom(c)
            val dentro = if (Build.VERSION.SDK_INT >= 28) c.physicalCameraIds.joinToString(",") else ""
            appendLine("Câmara $id ($lado)$nota: focal $focais mm, ângulo $angulo, zoom ${n(min)}–${n(max)}" +
                (if (serveParaVideo(c)) "" else ", auxiliar") +
                (if (dentro.isNotEmpty()) ", lentes internas $dentro" else ""))
        }
        for (id in listadas) descrever(id, if (id in usaveis) "" else " [não usável]")
        val internas = listadas.flatMap {
            if (Build.VERSION.SDK_INT >= 28) caracteristicas(it)?.physicalCameraIds.orEmpty() else emptySet()
        }.toSet()
        for (id in (internas + (0..12).map { it.toString() }).distinct().filter { it !in listadas }) {
            descrever(id, if (id in internas) " [interna]" else " [escondida]")
        }
        if (plano != null) {
            appendLine("Em uso: principal ${plano.principal.id}, grande angular " +
                (plano.larga?.let { "${it.fisica ?: it.id} (${n(plano.fator)}×)" } ?: "pela principal") +
                ", zoom ${n(plano.min)}–${n(plano.max)}")
        }
        appendLine(
            "Agora: imagens recebidas ${entrega.imagens}, focal ${entrega.focal?.let(::n) ?: "?"} mm" +
                (pedida?.let { ", lente interna pedida $it, respondeu " + if (it in entrega.fisicas) "sim" else "não" } ?: ""),
        )
    }.trim()
}
