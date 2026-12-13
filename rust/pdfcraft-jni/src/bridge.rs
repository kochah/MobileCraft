#![forbid(unsafe_code)]

use std::collections::HashMap;
use std::sync::{Arc, Mutex, OnceLock};

use pdfcraft_annot::{NewAnnotation, NoteIcon, Shape, Style};
use pdfcraft_engine::{DocId, Edit, EditError, Session};
use pdfcraft_render::{
    OpenError, OutlineItem, PageRenderer, PageText, ReadingColors, RenderConfig, RenderRequest, RequestKind,
};
use serde::{Deserialize, Serialize};

const MAX_RENDER_SIDE: u32 = 3072;
const DEFAULT_A4_WIDTH_PT: f64 = 595.28;
const DEFAULT_A4_HEIGHT_PT: f64 = 841.89;

static ENGINE: OnceLock<Mutex<PdfEngine>> = OnceLock::new();

pub fn with_engine<T>(f: impl FnOnce(&mut PdfEngine) -> Result<T, BridgeError>) -> Result<T, BridgeError> {
    let mutex = ENGINE.get_or_init(|| Mutex::new(PdfEngine::new()));
    let mut guard = mutex.lock().map_err(|_| BridgeError::internal("engine lock poisoned"))?;
    f(&mut guard)
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BridgeError {
    pub code: &'static str,
    pub message: String,
}

impl BridgeError {
    pub fn new(code: &'static str, message: impl Into<String>) -> Self {
        Self { code, message: message.into() }
    }

    pub fn invalid(message: impl Into<String>) -> Self {
        Self::new("INVALID_ARGUMENT", message)
    }

    pub fn not_found(message: impl Into<String>) -> Self {
        Self::new("NO_DOCUMENT", message)
    }

    pub fn internal(message: impl Into<String>) -> Self {
        Self::new("INTERNAL", message)
    }
}

impl From<OpenError> for BridgeError {
    fn from(err: OpenError) -> Self {
        match err {
            OpenError::NeedsPassword => Self::new("NEEDS_PASSWORD", err.to_string()),
            OpenError::WrongPassword => Self::new("WRONG_PASSWORD", err.to_string()),
            OpenError::Invalid(m) => Self::new("INVALID_PDF", m),
            OpenError::Unsupported(m) => Self::new("UNSUPPORTED", m),
        }
    }
}

impl From<EditError> for BridgeError {
    fn from(err: EditError) -> Self {
        match err {
            EditError::NoDocument => Self::not_found(err.to_string()),
            EditError::WrongPassword => Self::new("WRONG_PASSWORD", err.to_string()),
            EditError::ReadOnly(m) => Self::new("READ_ONLY", m),
            EditError::NotPermitted(m) => Self::new("NOT_PERMITTED", format!("Document permissions disallow {m}")),
            other => Self::new("EDIT_ERROR", other.to_string()),
        }
    }
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PageMetaJson {
    pub index: usize,
    pub width: f32,
    pub height: f32,
    pub rotation: u16,
    pub label: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct OutlineNodeJson {
    pub title: String,
    pub page: Option<usize>,
    pub level: usize,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AnnotationMetaJson {
    pub page: usize,
    pub index: usize,
    pub subtype: String,
    pub contents: String,
    pub author: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DocSummaryJson {
    pub doc_id: i64,
    pub name: String,
    pub page_count: usize,
    pub dirty: bool,
    pub can_undo: bool,
    pub can_redo: bool,
    pub undo_label: Option<String>,
    pub redo_label: Option<String>,
    pub editable: bool,
    pub encrypted: bool,
    pub read_only_reason: Option<String>,
    pub pdf_version: String,
    pub file_size: usize,
    pub title: Option<String>,
    pub author: Option<String>,
    pub subject: Option<String>,
    pub dark_reading: bool,
    pub pages: Vec<PageMetaJson>,
    pub outline: Vec<OutlineNodeJson>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SearchHitJson {
    pub page: usize,
    pub snippet: String,
    pub rects: Vec<[f32; 4]>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct InkCommandJson {
    pub page: usize,
    pub strokes: Vec<Vec<[f64; 2]>>,
    pub color: [f64; 3],
    pub width_pt: f64,
    pub highlight: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct NoteCommandJson {
    pub page: usize,
    pub x: f64,
    pub y: f64,
    pub text: String,
    pub color: [f64; 3],
}

#[derive(Debug, Clone)]
pub struct RenderedBitmap {
    pub width: u32,
    pub height: u32,
    pub rgba: Vec<u8>,
}

struct CachedRenderer {
    generation: u64,
    renderer: PageRenderer,
    text_cache: HashMap<usize, Arc<PageText>>,
}

pub struct PdfEngine {
    session: Session,
    renderers: HashMap<u64, CachedRenderer>,
}

impl Default for PdfEngine {
    fn default() -> Self {
        Self::new()
    }
}

impl PdfEngine {
    pub fn new() -> Self {
        Self {
            session: Session::new(),
            renderers: HashMap::new(),
        }
    }

    pub fn open_bytes(&mut self, name: &str, bytes: Vec<u8>, password: Option<&str>) -> Result<DocSummaryJson, BridgeError> {
        let id = self.session.open(name, None, Arc::new(bytes), password)?;
        self.doc_summary(id)
    }

    pub fn open_new_bytes(&mut self, name: &str, bytes: Vec<u8>) -> Result<DocSummaryJson, BridgeError> {
        let id = self.session.open_new(name, Arc::new(bytes))?;
        self.doc_summary(id)
    }

    pub fn close(&mut self, doc_id: i64) {
        if let Some(id) = to_doc_id(doc_id) {
            self.session.close(id);
            self.renderers.remove(&id.0);
        }
    }

    pub fn doc_summary(&self, doc_id: DocId) -> Result<DocSummaryJson, BridgeError> {
        let doc = self.session.get(doc_id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
        let mut outline = Vec::new();
        flatten_outline(&doc.info.outline, 0, &mut outline);
        let pages = doc
            .info
            .pages
            .iter()
            .enumerate()
            .map(|(index, p)| PageMetaJson {
                index,
                width: p.width,
                height: p.height,
                rotation: p.rotation,
                label: p.label.clone(),
            })
            .collect();
        let dark_reading = self
            .session
            .reading_colors(doc_id)
            .and_then(|c| c.params)
            .is_some();

        Ok(DocSummaryJson {
            doc_id: doc.id.0 as i64,
            name: doc.name.clone(),
            page_count: doc.info.pages.len(),
            dirty: doc.dirty,
            can_undo: doc.can_undo().is_some(),
            can_redo: doc.can_redo().is_some(),
            undo_label: doc.can_undo().map(str::to_owned),
            redo_label: doc.can_redo().map(str::to_owned),
            editable: doc.editable(),
            encrypted: doc.info.encrypted,
            read_only_reason: doc.read_only_reason.clone(),
            pdf_version: doc.info.pdf_version.clone(),
            file_size: doc.bytes.len(),
            title: doc.info.title.clone(),
            author: doc.info.author.clone(),
            subject: doc.info.subject.clone(),
            dark_reading,
            pages,
            outline,
        })
    }

    pub fn summary_for(&self, doc_id: i64) -> Result<DocSummaryJson, BridgeError> {
        let id = require_doc_id(doc_id)?;
        self.doc_summary(id)
    }

    pub fn render_page(
        &mut self,
        doc_id: i64,
        page: usize,
        max_width_px: u32,
        max_height_px: u32,
        preview: bool,
    ) -> Result<RenderedBitmap, BridgeError> {
        let id = require_doc_id(doc_id)?;
        let (w_pt, h_pt) = {
            let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
            let page_info = doc.info.pages.get(page).ok_or_else(|| BridgeError::invalid("Page index out of range"))?;
            (page_info.width.max(1.0), page_info.height.max(1.0))
        };

        let max_w = max_width_px.clamp(32, MAX_RENDER_SIDE) as f32;
        let max_h = max_height_px.clamp(32, MAX_RENDER_SIDE) as f32;
        let requested_scale = (max_w / w_pt).min(max_h / h_pt);
        let scale = pdfcraft_render::effective_scale(w_pt, h_pt, requested_scale);

        let entry = self.ensure_renderer(id)?;
        let rendered = entry.renderer.render(RenderRequest {
            page,
            kind: RequestKind::Pixels,
            tile: None,
            scale,
            tag: 0,
            preview,
        });
        if let Some(err) = rendered.error {
            return Err(BridgeError::new("RENDER_ERROR", err));
        }
        Ok(RenderedBitmap {
            width: rendered.width,
            height: rendered.height,
            rgba: rendered.rgba.as_ref().to_vec(),
        })
    }

    pub fn extract_page_text(&mut self, doc_id: i64, page: usize) -> Result<String, BridgeError> {
        let id = require_doc_id(doc_id)?;
        let text = self.page_text(id, page)?;
        Ok(text.plain_text())
    }

    pub fn search_text(
        &mut self,
        doc_id: i64,
        query: &str,
        case_sensitive: bool,
        max_hits: usize,
    ) -> Result<Vec<SearchHitJson>, BridgeError> {
        let id = require_doc_id(doc_id)?;
        let query = query.trim();
        if query.is_empty() {
            return Ok(Vec::new());
        }
        let page_sizes: Vec<(f32, f32)> = {
            let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
            doc.info.pages.iter().map(|p| (p.width.max(1.0), p.height.max(1.0))).collect()
        };

        let cap = max_hits.clamp(1, 500);
        let mut hits = Vec::new();
        for (page, &(pw, ph)) in page_sizes.iter().enumerate() {
            if hits.len() >= cap {
                break;
            }
            let remaining = cap - hits.len();
            let text = self.page_text(id, page)?;
            for range in text.find_opts_limited(query, case_sensitive, false, remaining) {
                let rects = text
                    .line_rects(range.clone())
                    .into_iter()
                    .map(|r| [
                        (r[0] / pw).clamp(0.0, 1.0),
                        (r[1] / ph).clamp(0.0, 1.0),
                        (r[2] / pw).clamp(0.0, 1.0),
                        (r[3] / ph).clamp(0.0, 1.0),
                    ])
                    .collect();
                let ctx_start = range.start.saturating_sub(14);
                let ctx_end = (range.end + 28).min(text.glyphs.len());
                let snippet = text.text_of(ctx_start..ctx_end).replace('\n', " ");
                hits.push(SearchHitJson { page, snippet, rects });
            }
        }
        Ok(hits)
    }

    pub fn add_ink_annotation(&mut self, doc_id: i64, cmd: InkCommandJson) -> Result<DocSummaryJson, BridgeError> {
        let id = require_doc_id(doc_id)?;
        let strokes_user = {
            let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
            let page_info = doc.info.pages.get(cmd.page).ok_or_else(|| BridgeError::invalid("Page index out of range"))?;
            let pw = f64::from(page_info.width);
            let ph = f64::from(page_info.height);
            let mut out = Vec::new();
            for stroke in cmd.strokes {
                let pts: Vec<[f64; 2]> = stroke
                    .into_iter()
                    .filter(|p| p[0].is_finite() && p[1].is_finite())
                    .map(|p| page_info.view_to_user_f64(p[0].clamp(0.0, 1.0) * pw, p[1].clamp(0.0, 1.0) * ph))
                    .collect();
                if !pts.is_empty() {
                    out.push(pts);
                }
            }
            out
        };
        if strokes_user.is_empty() {
            return Err(BridgeError::invalid("Annotation stroke has no valid points"));
        }
        let shape = if cmd.highlight {
            Shape::FreehandHighlight { strokes: strokes_user }
        } else {
            Shape::Ink { strokes: strokes_user }
        };
        let mut style = Style::default_for(&shape);
        style.color = clamp_rgb(cmd.color);
        style.width = cmd.width_pt.clamp(1.0, 48.0);
        if cmd.highlight {
            style.opacity = 0.35;
        }
        let edit = Edit::AddAnnotation(NewAnnotation {
            page: cmd.page,
            shape,
            style,
            contents: String::new(),
            author: String::from("MobileCraft"),
        });
        self.session.apply(id, edit)?;
        self.doc_summary(id)
    }

    pub fn add_sticky_note(&mut self, doc_id: i64, cmd: NoteCommandJson) -> Result<DocSummaryJson, BridgeError> {
        let id = require_doc_id(doc_id)?;
        if !cmd.x.is_finite() || !cmd.y.is_finite() {
            return Err(BridgeError::invalid("Invalid sticky note coordinates"));
        }
        let at = {
            let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
            let page_info = doc.info.pages.get(cmd.page).ok_or_else(|| BridgeError::invalid("Page index out of range"))?;
            page_info.view_to_user_f64(
                cmd.x.clamp(0.0, 1.0) * f64::from(page_info.width),
                cmd.y.clamp(0.0, 1.0) * f64::from(page_info.height),
            )
        };
        let shape = Shape::Note { at, icon: NoteIcon::Comment };
        let mut style = Style::default_for(&shape);
        style.color = clamp_rgb(cmd.color);
        let edit = Edit::AddAnnotation(NewAnnotation {
            page: cmd.page,
            shape,
            style,
            contents: cmd.text,
            author: String::from("MobileCraft"),
        });
        self.session.apply(id, edit)?;
        self.doc_summary(id)
    }

    pub fn list_annotations(&self, doc_id: i64, page: usize) -> Result<Vec<AnnotationMetaJson>, BridgeError> {
        let id = require_doc_id(doc_id)?;
        let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
        let out = doc
            .info
            .annotations
            .iter()
            .filter(|a| a.page == page && a.is_comment())
            .map(|a| AnnotationMetaJson {
                page: a.page,
                index: a.index,
                subtype: a.subtype.clone(),
                contents: a.contents.clone().unwrap_or_default(),
                author: a.author.clone().unwrap_or_default(),
            })
            .collect();
        Ok(out)
    }

    pub fn delete_annotation(&mut self, doc_id: i64, page: usize, index: usize) -> Result<DocSummaryJson, BridgeError> {
        let id = require_doc_id(doc_id)?;
        self.session.apply(id, Edit::DeleteAnnotation { page, index })?;
        self.doc_summary(id)
    }

    pub fn rotate_pages(&mut self, doc_id: i64, pages: Vec<usize>, degrees: i64) -> Result<DocSummaryJson, BridgeError> {
        let id = require_doc_id(doc_id)?;
        self.session.apply(id, Edit::RotatePages { pages, degrees })?;
        self.doc_summary(id)
    }

    pub fn delete_pages(&mut self, doc_id: i64, pages: Vec<usize>) -> Result<DocSummaryJson, BridgeError> {
        let id = require_doc_id(doc_id)?;
        self.session.apply(id, Edit::DeletePages { pages })?;
        self.doc_summary(id)
    }

    pub fn move_page(&mut self, doc_id: i64, from: usize, to: usize) -> Result<DocSummaryJson, BridgeError> {
        let id = require_doc_id(doc_id)?;
        self.session.apply(id, Edit::MovePages { pages: vec![from], to })?;
        self.doc_summary(id)
    }

    pub fn insert_blank_page(&mut self, doc_id: i64, at: usize) -> Result<DocSummaryJson, BridgeError> {
        let id = require_doc_id(doc_id)?;
        self.session.apply(
            id,
            Edit::InsertBlankPage {
                at,
                width: DEFAULT_A4_WIDTH_PT,
                height: DEFAULT_A4_HEIGHT_PT,
            },
        )?;
        self.doc_summary(id)
    }

    pub fn extract_pages(&self, doc_id: i64, pages: Vec<usize>) -> Result<Vec<u8>, BridgeError> {
        let id = require_doc_id(doc_id)?;
        let out = self.session.extract(id, &pages)?;
        Ok(out.as_ref().clone())
    }

    pub fn combine_pdfs(&self, sources: Vec<(String, Vec<u8>)>) -> Result<Vec<u8>, BridgeError> {
        let arc_sources: Vec<(String, Arc<Vec<u8>>)> = sources.into_iter().map(|(n, b)| (n, Arc::new(b))).collect();
        let out = self.session.combine(&arc_sources)?;
        Ok(out.as_ref().clone())
    }

    pub fn create_blank_pdf(&self, pages: usize) -> Result<Vec<u8>, BridgeError> {
        let out = self.session.create_blank(DEFAULT_A4_WIDTH_PT, DEFAULT_A4_HEIGHT_PT, pages.clamp(1, 200))?;
        Ok(out.as_ref().clone())
    }

    pub fn create_from_images(&self, images: Vec<(String, Vec<u8>)>) -> Result<Vec<u8>, BridgeError> {
        let out = self.session.create_from_images(&images)?;
        Ok(out.as_ref().clone())
    }

    pub fn create_sample_pdf(&self) -> Result<Vec<u8>, BridgeError> {
        let body = concat!(
            "PdfCraft for Android — MobileCraft Preview\n\n",
            "Welcome to PdfCraft running natively on Android with a pure-Rust engine.\n",
            "Every PDF page is parsed, searched, annotated, and rasterized locally on your device ",
            "with zero cloud dependencies and zero telemetry.\n\n",
            "Key mobile capabilities:\n",
            "- Smooth continuous scrolling, pinch-to-zoom, and double-tap zoom\n",
            "- Full-text search across every page with exact highlight boxes\n",
            "- Touch annotations: freehand highlighter, ink pen, and sticky notes\n",
            "- Page organizer: rotate, insert blank pages, reorder, extract, and delete\n",
            "- Combine multiple PDFs or convert photos into a portable PDF\n\n",
            "Try searching for 'Android', 'Rust', or 'annotations' using the search bar, ",
            "or switch to Annotate mode to highlight and draw directly onto this page.\n\n",
            "Lorem ipsum dolor sit amet, consectetur adipiscing elit. Sed do eiusmod tempor ",
            "incididunt ut labore et dolore magna aliqua. Ut enim ad minim veniam, quis ",
            "nostrud exercitation ullamco laboris nisi ut aliquip ex ea commodo consequat.\n\n",
            "--- Page break context ---\n\n",
        );
        let repeated = format!("{body}{body}{body}");
        let bytes = self.session.create_from_text("PdfCraft Mobile Sample", &repeated)?;

        // Add a second blank page + a starter highlight & sticky note in a temporary session so the sample showcases features.
        let mut tmp = Session::new();
        let id = tmp.open("Sample.pdf", None, bytes, None)?;
        let _ = tmp.apply(
            id,
            Edit::InsertBlankPage {
                at: 1,
                width: DEFAULT_A4_WIDTH_PT,
                height: DEFAULT_A4_HEIGHT_PT,
            },
        );
        let _ = tmp.apply(
            id,
            Edit::AddAnnotation(NewAnnotation {
                page: 0,
                shape: Shape::Note {
                    at: [520.0, 710.0],
                    icon: NoteIcon::Comment,
                },
                style: Style::default_for(&Shape::Note {
                    at: [520.0, 710.0],
                    icon: NoteIcon::Comment,
                }),
                contents: String::from("Tap Annotate below to draw, highlight, or add notes."),
                author: String::from("PdfCraft"),
            }),
        );
        let saved = tmp.save_bytes(id)?;
        Ok(saved.as_ref().clone())
    }

    pub fn set_dark_reading(&mut self, doc_id: i64, enabled: bool) -> Result<DocSummaryJson, BridgeError> {
        let id = require_doc_id(doc_id)?;
        let colors = if enabled {
            ReadingColors::WHITE_ON_BLACK
        } else {
            ReadingColors::default()
        };
        let _ = self.session.set_reading_colors(id, colors);
        self.doc_summary(id)
    }

    pub fn undo(&mut self, doc_id: i64) -> Result<DocSummaryJson, BridgeError> {
        let id = require_doc_id(doc_id)?;
        let _ = self.session.undo(id)?;
        self.doc_summary(id)
    }

    pub fn redo(&mut self, doc_id: i64) -> Result<DocSummaryJson, BridgeError> {
        let id = require_doc_id(doc_id)?;
        let _ = self.session.redo(id)?;
        self.doc_summary(id)
    }

    pub fn save_bytes(&mut self, doc_id: i64) -> Result<Vec<u8>, BridgeError> {
        let id = require_doc_id(doc_id)?;
        let bytes = self.session.save_bytes(id)?;
        let path = self.session.get(id).and_then(|d| d.path.clone());
        self.session.mark_saved(id, bytes.clone(), path)?;
        Ok(bytes.as_ref().clone())
    }

    fn ensure_renderer(&mut self, id: DocId) -> Result<&mut CachedRenderer, BridgeError> {
        let (generation, display, config) = {
            let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
            let cfg = self
                .session
                .render_config(id)
                .unwrap_or_else(RenderConfig::default)
                .on_screen();
            (doc.edit_generation(), doc.display.clone(), cfg)
        };
        let needs_rebuild = match self.renderers.get(&id.0) {
            Some(cached) => cached.generation != generation,
            None => true,
        };
        if needs_rebuild {
            let renderer = PageRenderer::new(display, config);
            self.renderers.insert(
                id.0,
                CachedRenderer {
                    generation,
                    renderer,
                    text_cache: HashMap::new(),
                },
            );
        }
        self.renderers
            .get_mut(&id.0)
            .ok_or_else(|| BridgeError::internal("renderer missing after insert"))
    }

    fn page_text(&mut self, id: DocId, page: usize) -> Result<Arc<PageText>, BridgeError> {
        let entry = self.ensure_renderer(id)?;
        if let Some(cached) = entry.text_cache.get(&page) {
            return Ok(cached.clone());
        }
        let rendered = entry.renderer.render(RenderRequest {
            page,
            kind: RequestKind::Text,
            tile: None,
            scale: 1.0,
            tag: 0,
            preview: false,
        });
        if let Some(err) = rendered.error {
            return Err(BridgeError::new("TEXT_ERROR", err));
        }
        let text = rendered.text.unwrap_or_default();
        entry.text_cache.insert(page, text.clone());
        Ok(text)
    }
}

fn to_doc_id(doc_id: i64) -> Option<DocId> {
    u64::try_from(doc_id).ok().filter(|v| *v > 0).map(DocId)
}

fn require_doc_id(doc_id: i64) -> Result<DocId, BridgeError> {
    to_doc_id(doc_id).ok_or_else(|| BridgeError::not_found("Invalid document handle"))
}

fn clamp_rgb(rgb: [f64; 3]) -> [f64; 3] {
    [
        rgb[0].clamp(0.0, 1.0),
        rgb[1].clamp(0.0, 1.0),
        rgb[2].clamp(0.0, 1.0),
    ]
}

fn flatten_outline(items: &[OutlineItem], level: usize, out: &mut Vec<OutlineNodeJson>) {
    for item in items {
        out.push(OutlineNodeJson {
            title: item.title.clone(),
            page: item.page,
            level,
        });
        flatten_outline(&item.children, level + 1, out);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sample_render_search_annotate_organize_save_roundtrip() {
        let mut engine = PdfEngine::new();
        let sample = engine.create_sample_pdf().expect("sample pdf");
        assert!(sample.starts_with(b"%PDF-"));

        let summary = engine.open_bytes("sample.pdf", sample, None).expect("open sample");
        assert!(summary.page_count >= 2);
        assert!(!summary.dirty);

        // Render page 0
        let bmp = engine.render_page(summary.doc_id, 0, 720, 1280, false).expect("render");
        assert!(bmp.width > 100 && bmp.height > 100);
        assert_eq!(bmp.rgba.len(), (bmp.width as usize) * (bmp.height as usize) * 4);

        // Search text
        let hits = engine.search_text(summary.doc_id, "Android", false, 20).expect("search");
        assert!(!hits.is_empty());
        assert_eq!(hits[0].page, 0);
        assert!(!hits[0].rects.is_empty());
        for rect in &hits[0].rects {
            assert!(rect[0] >= 0.0 && rect[2] <= 1.0 && rect[1] >= 0.0 && rect[3] <= 1.0);
        }

        // Add ink highlight
        let after_ink = engine
            .add_ink_annotation(
                summary.doc_id,
                InkCommandJson {
                    page: 0,
                    strokes: vec![vec![[0.1, 0.2], [0.4, 0.2], [0.6, 0.22]]],
                    color: [1.0, 0.94, 0.0],
                    width_pt: 12.0,
                    highlight: true,
                },
            )
            .expect("add ink");
        assert!(after_ink.dirty);
        assert!(after_ink.can_undo);

        // Add sticky note
        let after_note = engine
            .add_sticky_note(
                summary.doc_id,
                NoteCommandJson {
                    page: 0,
                    x: 0.5,
                    y: 0.5,
                    text: "Verified on host".to_owned(),
                    color: [1.0, 0.82, 0.0],
                },
            )
            .expect("add note");
        let annots = engine.list_annotations(summary.doc_id, 0).expect("list annots");
        assert!(annots.len() >= 2);
        assert!(after_note.can_undo);

        // Rotate page 0
        let after_rot = engine.rotate_pages(summary.doc_id, vec![0], 90).expect("rotate");
        assert_ne!(after_rot.pages[0].rotation, summary.pages[0].rotation);

        // Undo rotation
        let after_undo = engine.undo(summary.doc_id).expect("undo");
        assert_eq!(after_undo.pages[0].rotation, summary.pages[0].rotation);
        assert!(after_undo.can_redo);

        // Redo rotation
        let after_redo = engine.redo(summary.doc_id).expect("redo");
        assert_ne!(after_redo.pages[0].rotation, summary.pages[0].rotation);

        // Insert blank page, extract, combine, save & reopen
        let before_count = after_redo.page_count;
        let after_ins = engine.insert_blank_page(summary.doc_id, 1).expect("insert blank");
        assert_eq!(after_ins.page_count, before_count + 1);

        let extracted = engine.extract_pages(summary.doc_id, vec![0]).expect("extract");
        let combined = engine
            .combine_pdfs(vec![("part1.pdf".into(), extracted.clone()), ("part2.pdf".into(), extracted)])
            .expect("combine");
        let c_sum = engine.open_bytes("combined.pdf", combined, None).expect("open combined");
        assert_eq!(c_sum.page_count, 2);

        let saved = engine.save_bytes(summary.doc_id).expect("save bytes");
        let reopened = engine.open_bytes("reopened.pdf", saved, None).expect("reopen saved");
        assert_eq!(reopened.page_count, before_count + 1);

        engine.close(c_sum.doc_id);
        engine.close(reopened.doc_id);
        engine.close(summary.doc_id);
    }
}
