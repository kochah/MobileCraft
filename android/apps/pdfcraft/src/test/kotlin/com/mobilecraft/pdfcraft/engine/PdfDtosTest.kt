package com.mobilecraft.pdfcraft.engine

import com.mobilecraft.kit.bridge.EngineException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfDtosTest {

    @Test
    fun parseEnvelope_decodesDocSummary() {
        val raw = """
            {
              "ok": true,
              "data": {
                "docId": 7,
                "name": "Sample.pdf",
                "pageCount": 2,
                "dirty": true,
                "canUndo": true,
                "canRedo": false,
                "undoLabel": "Rotate pages",
                "redoLabel": null,
                "editable": true,
                "encrypted": false,
                "readOnlyReason": null,
                "pdfVersion": "1.7",
                "fileSize": 12040,
                "title": "Mobile Sample",
                "author": "PdfCraft",
                "subject": null,
                "darkReading": false,
                "pages": [
                  {"index": 0, "width": 595.28, "height": 841.89, "rotation": 0, "label": "1"},
                  {"index": 1, "width": 595.28, "height": 841.89, "rotation": 90, "label": "2"}
                ],
                "outline": [
                  {"title": "Intro", "page": 0, "level": 0}
                ]
              }
            }
        """.trimIndent()

        val summary = PdfJson.parseEnvelope<DocSummary>(raw)
        assertEquals(7L, summary.docId)
        assertEquals("Sample.pdf", summary.name)
        assertEquals(2, summary.pageCount)
        assertTrue(summary.dirty)
        assertTrue(summary.canUndo)
        assertFalse(summary.canRedo)
        assertEquals(2, summary.pages.size)
        assertEquals(90, summary.pages[1].rotation)
        assertEquals("Intro", summary.outline[0].title)
    }

    @Test
    fun parseEnvelope_throwsStructuredEngineException() {
        val raw = """
            {"ok": false, "code": "NEEDS_PASSWORD", "message": "the document is protected by a password"}
        """.trimIndent()

        try {
            PdfJson.parseEnvelope<DocSummary>(raw)
            org.junit.Assert.fail("Expected EngineException")
        } catch (ex: EngineException) {
            assertEquals("NEEDS_PASSWORD", ex.code)
            assertTrue(ex.message.contains("password"))
        }
    }

    @Test
    fun parseEnvelope_decodesSearchHits() {
        val raw = """
            {
              "ok": true,
              "data": [
                {
                  "page": 0,
                  "snippet": "running natively on Android with",
                  "rects": [[0.1, 0.2, 0.35, 0.24]]
                }
              ]
            }
        """.trimIndent()

        val hits = PdfJson.parseEnvelope<List<SearchHit>>(raw)
        assertEquals(1, hits.size)
        assertEquals(0, hits[0].page)
        assertEquals(0.35f, hits[0].rects[0][2], 0.001f)
    }

    @Test
    fun readerMath_clampsZoomAndRenderWidth() {
        assertEquals(1f, ReaderMath.clampZoom(0.2f), 0.001f)
        assertEquals(4f, ReaderMath.clampZoom(9f), 0.001f)
        assertEquals(1f, ReaderMath.clampZoom(Float.NaN), 0.001f)
        assertEquals(360, ReaderMath.renderWidthPx(1080, 2.0f, preview = true))
        assertTrue(ReaderMath.renderWidthPx(1080, 2.0f, preview = false) >= 2000)
    }
}
