package com.mobilecraft.pdfcraft.engine

import com.mobilecraft.kit.bridge.EngineException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement

@Serializable
data class EngineEnvelopeRaw(
    val ok: Boolean,
    val data: JsonElement? = null,
    val code: String? = null,
    val message: String? = null,
)

@Serializable
data class PageMeta(
    val index: Int,
    val width: Float,
    val height: Float,
    val rotation: Int,
    val label: String,
)

@Serializable
data class OutlineNode(
    val title: String,
    val page: Int? = null,
    val level: Int = 0,
)

@Serializable
data class AnnotationMeta(
    val page: Int,
    val index: Int,
    val subtype: String,
    val contents: String = "",
    val author: String = "",
)

@Serializable
data class DocSummary(
    val docId: Long,
    val name: String,
    val pageCount: Int,
    val dirty: Boolean,
    val canUndo: Boolean,
    val canRedo: Boolean,
    val undoLabel: String? = null,
    val redoLabel: String? = null,
    val editable: Boolean,
    val encrypted: Boolean,
    val readOnlyReason: String? = null,
    val pdfVersion: String,
    val fileSize: Long,
    val title: String? = null,
    val author: String? = null,
    val subject: String? = null,
    val darkReading: Boolean = false,
    val pages: List<PageMeta> = emptyList(),
    val outline: List<OutlineNode> = emptyList(),
)

@Serializable
data class SearchHit(
    val page: Int,
    val snippet: String,
    val rects: List<List<Float>>,
)

@Serializable
data class InkCommand(
    val page: Int,
    val strokes: List<List<List<Double>>>,
    val color: List<Double>,
    val widthPt: Double,
    val highlight: Boolean,
)

@Serializable
data class NoteCommand(
    val page: Int,
    val x: Double,
    val y: Double,
    val text: String,
    val color: List<Double>,
)

object PdfJson {
    val codec = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    inline fun <reified T> parseEnvelope(raw: String): T {
        val env = codec.decodeFromString<EngineEnvelopeRaw>(raw)
        if (!env.ok) {
            throw EngineException(
                code = env.code ?: "UNKNOWN",
                message = env.message ?: "Engine error",
            )
        }
        val payload = env.data ?: throw EngineException("INVALID_RESPONSE", "Missing engine data")
        return codec.decodeFromJsonElement(payload)
    }
}

object ReaderMath {
    const val MIN_ZOOM = 1f
    const val MAX_ZOOM = 4f
    const val DOUBLE_TAP_ZOOM = 2.2f

    fun clampZoom(zoom: Float): Float =
        if (zoom.isFinite()) zoom.coerceIn(MIN_ZOOM, MAX_ZOOM) else MIN_ZOOM

    fun renderWidthPx(viewportWidthPx: Int, zoom: Float, preview: Boolean): Int {
        if (preview) return 360
        val effectiveZoom = if (zoom > 1.35f) zoom.coerceAtMost(2.5f) else 1.25f
        return (viewportWidthPx.coerceAtLeast(360) * effectiveZoom).toInt().coerceIn(360, 2560)
    }
}
