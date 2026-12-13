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
    val path: List<Int> = emptyList(),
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
data class CommentItem(
    val page: Int,
    val index: Int,
    val subtype: String,
    val contents: String = "",
    val author: String = "",
    val modified: String? = null,
    val isReply: Boolean = false,
    val parentPage: Int? = null,
    val parentIndex: Int? = null,
    val rectNormalized: List<Float> = emptyList(),
)

@Serializable
data class FormOption(
    val export: String,
    val label: String,
)

@Serializable
data class FormFieldItem(
    val name: String,
    val kind: String,
    val value: String = "",
    val displayValue: String = "",
    val readOnly: Boolean = false,
    val required: Boolean = false,
    val multiline: Boolean = false,
    val password: Boolean = false,
    val checked: Boolean = false,
    val options: List<FormOption> = emptyList(),
    val radioOptions: List<String> = emptyList(),
    val page: Int? = null,
    val rectNormalized: List<Float>? = null,
)

@Serializable
data class SignatureItem(
    val field: String,
    val signed: Boolean,
    val readOnly: Boolean = false,
    val page: Int? = null,
    val rectNormalized: List<Float>? = null,
    val signer: String? = null,
    val date: String? = null,
    val reason: String? = null,
    val location: String? = null,
    val status: String = "unsigned",
    val summary: String = "",
    val details: List<String> = emptyList(),
    val algorithm: String? = null,
    val isSelfSigned: Boolean = false,
)

@Serializable
data class SecurityInfo(
    val encrypted: Boolean = false,
    val method: String = "None",
    val owner: Boolean = true,
    val pending: Boolean = false,
    val allowsPrinting: Boolean = true,
    val allowsCopying: Boolean = true,
    val allowsModification: Boolean = true,
    val allowsAnnotation: Boolean = true,
    val allowsFormFilling: Boolean = true,
    val allowsAssembly: Boolean = true,
    val allowsPageExtraction: Boolean = true,
    val allowsSecurityChange: Boolean = true,
    val canUnlock: Boolean = false,
)

@Serializable
data class PageLinkItem(
    val rectNormalized: List<Float>,
    val targetPage: Int? = null,
    val uri: String? = null,
)

@Serializable
data class LayerItem(
    val index: Int,
    val name: String,
    val visible: Boolean,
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
    val isSigned: Boolean = false,
    val signatureCount: Int = 0,
    val formFieldCount: Int = 0,
    val commentCount: Int = 0,
    val redactionCount: Int = 0,
    val layerCount: Int = 0,
    val commentsHidden: Boolean = false,
    val hasWatermark: Boolean = false,
    val hasHeaderFooter: Boolean = false,
    val canUnlockOwner: Boolean = false,
    val allowsPrinting: Boolean = true,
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

@Serializable
data class DrawnSignatureCmd(
    val page: Int,
    val rect: List<Double>,
    val strokes: List<List<List<Double>>>,
    val color: List<Double>,
    val widthPt: Double = 2.0,
    val author: String = "MobileCraft",
)

@Serializable
data class TypedSignatureCmd(
    val page: Int,
    val nx: Double,
    val ny: Double,
    val text: String,
    val heightPt: Double = 28.0,
    val color: List<Double>,
    val author: String = "MobileCraft",
)

@Serializable
data class FillMarkCmd(
    val page: Int,
    val nx: Double,
    val ny: Double,
    val mark: String,
    val color: List<Double>,
    val author: String = "MobileCraft",
)

@Serializable
data class TypewriterCmd(
    val page: Int,
    val nx: Double,
    val ny: Double,
    val text: String,
    val fontSize: Double = 12.0,
    val color: List<Double>,
    val author: String = "MobileCraft",
)

@Serializable
data class StampCmd(
    val page: Int,
    val nx: Double,
    val ny: Double,
    val stamp: String,
    val author: String = "MobileCraft",
)

@Serializable
data class ShapeCmd(
    val page: Int,
    val kind: String,
    val rect: List<Double>,
    val color: List<Double>,
    val widthPt: Double = 2.0,
    val text: String = "",
    val overlay: String = "",
    val author: String = "MobileCraft",
)

@Serializable
data class AnnotationUpdateCmd(
    val page: Int,
    val index: Int,
    val text: String,
    val author: String = "MobileCraft",
)

@Serializable
data class HideCommentsCmd(
    val hide: Boolean,
)

@Serializable
data class FlattenCmd(
    val comments: Boolean,
    val fields: Boolean,
)

@Serializable
data class SetFieldValueCmd(
    val name: String,
    val kind: String,
    val textValue: String? = null,
    val boolValue: Boolean? = null,
    val choices: List<String> = emptyList(),
)

@Serializable
data class ProtectCmd(
    val openPassword: String? = null,
    val permissionsPassword: String? = null,
    val printing: String = "high",
    val changes: String = "none",
    val copy: Boolean = false,
    val accessibility: Boolean = true,
)

@Serializable
data class UnlockCmd(
    val password: String,
)

@Serializable
data class WatermarkCmd(
    val text: String,
    val opacity: Double = 0.35,
    val rotation: Double = 45.0,
    val fontSize: Double = 0.0,
    val behind: Boolean = false,
    val color: List<Double> = listOf(0.6, 0.6, 0.6),
    val replace: Boolean = true,
)

@Serializable
data class HeaderFooterCmd(
    val text: List<String>,
    val fontSize: Double = 9.0,
    val startNumber: Int = 1,
    val replace: Boolean = true,
)

@Serializable
data class RemoveMarksCmd(
    val kind: String,
)

@Serializable
data class PagesCmd(
    val pages: List<Int>,
)

@Serializable
data class BookmarkAddCmd(
    val title: String,
    val page: Int,
)

@Serializable
data class BookmarkRenameCmd(
    val path: List<Int>,
    val title: String,
)

@Serializable
data class BookmarkDeleteCmd(
    val path: List<Int>,
)

@Serializable
data class PageQueryCmd(
    val page: Int,
)

@Serializable
data class LayerVisibleCmd(
    val index: Int,
    val visible: Boolean,
)

@Serializable
data class DigitalSignCmd(
    val field: String? = null,
    val page: Int = 0,
    val rect: List<Double>? = null,
    val reason: String? = null,
    val location: String? = null,
    val certify: Int? = null,
    val drawnStrokes: List<List<List<Double>>> = emptyList(),
    val typedText: String? = null,
)

@Serializable
data class SavedSignatureEntry(
    val id: String,
    val label: String,
    val kind: String, // "drawn" | "typed" | "image"
    val strokes: List<List<List<Double>>> = emptyList(),
    val colorArgb: Long = 0xFF141824,
    val typedText: String = "",
    val imageFileName: String? = null,
)

@Serializable
data class SavedDigitalIdEntry(
    val id: String,
    val label: String,
    val fileName: String,
    val createdAtMs: Long,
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
