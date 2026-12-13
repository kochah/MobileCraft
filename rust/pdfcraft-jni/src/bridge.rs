#![forbid(unsafe_code)]

use std::collections::HashMap;
use std::sync::{Arc, Mutex, OnceLock};

use pdfcraft_annot::{
    FillMark, LineEnding, Markup, NewAnnotation, NoteIcon, OverlayLook, Shape, StampGroup, StampKind, Style,
};
use pdfcraft_engine::compare::OfficeFormat;
use pdfcraft_engine::export::{Exporter, ImageFormat};
use pdfcraft_engine::field_flags as form_flags;
use pdfcraft_engine::sign::{
    Appearance, Certificate, DigestAlg, DigitalId, Graphic, Name, PrivateKey, SignError, SignOptions,
    Status as SignatureStatus, Time, pkcs12,
};
use pdfcraft_engine::{
    Changes, DocId, Edit, EditError, FieldConflicts, FieldValue, HeaderFooter, MarkKind, NewField,
    Printing, Protection, Session, SignatureImage, SplitBy, Watermark, displayed_offset,
    signature_image, text_box_at, typed_signature_graphic, typed_signature_shape,
};
use pdfcraft_render::{
    LinkTarget, OpenError, OutlineItem, PageInfo, PageRenderer, PageText, ReadingColors, RenderConfig,
    RenderRequest, RequestKind,
};
use serde::{Deserialize, Serialize};
use serde_json::Value;

const MAX_RENDER_SIDE: u32 = 3072;
const DEFAULT_A4_WIDTH_PT: f64 = 595.28;
const DEFAULT_A4_HEIGHT_PT: f64 = 841.89;

static ENGINE: OnceLock<Mutex<PdfEngine>> = OnceLock::new();
static CRYPTO_INIT: OnceLock<()> = OnceLock::new();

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

impl From<SignError> for BridgeError {
    fn from(err: SignError) -> Self {
        match err {
            SignError::WrongPassword => Self::new("WRONG_PASSWORD", err.to_string()),
            other => Self::new("SIGN_ERROR", other.to_string()),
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
    pub path: Vec<usize>,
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
pub struct CommentItemJson {
    pub page: usize,
    pub index: usize,
    pub subtype: String,
    pub contents: String,
    pub author: String,
    pub modified: Option<String>,
    pub is_reply: bool,
    pub parent_page: Option<usize>,
    pub parent_index: Option<usize>,
    pub rect_normalized: [f32; 4],
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct FormOptionJson {
    pub export: String,
    pub label: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct FormFieldJson {
    pub name: String,
    pub kind: String,
    pub value: String,
    pub display_value: String,
    pub read_only: bool,
    pub required: bool,
    pub multiline: bool,
    pub password: bool,
    pub checked: bool,
    pub options: Vec<FormOptionJson>,
    pub radio_options: Vec<String>,
    pub page: Option<usize>,
    pub rect_normalized: Option<[f32; 4]>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SignatureItemJson {
    pub field: String,
    pub signed: bool,
    pub read_only: bool,
    pub page: Option<usize>,
    pub rect_normalized: Option<[f32; 4]>,
    pub signer: Option<String>,
    pub date: Option<String>,
    pub reason: Option<String>,
    pub location: Option<String>,
    pub status: String,
    pub summary: String,
    pub details: Vec<String>,
    pub algorithm: Option<String>,
    pub is_self_signed: bool,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SecurityInfoJson {
    pub encrypted: bool,
    pub method: String,
    pub owner: bool,
    pub pending: bool,
    pub allows_printing: bool,
    pub allows_copying: bool,
    pub allows_modification: bool,
    pub allows_annotation: bool,
    pub allows_form_filling: bool,
    pub allows_assembly: bool,
    pub allows_page_extraction: bool,
    pub allows_security_change: bool,
    pub can_unlock: bool,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PageLinkJson {
    pub rect_normalized: [f32; 4],
    pub target_page: Option<usize>,
    pub uri: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LayerItemJson {
    pub index: usize,
    pub name: String,
    pub visible: bool,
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
    pub is_signed: bool,
    pub signature_count: usize,
    pub form_field_count: usize,
    pub comment_count: usize,
    pub redaction_count: usize,
    pub layer_count: usize,
    pub comments_hidden: bool,
    pub has_watermark: bool,
    pub has_header_footer: bool,
    pub can_unlock_owner: bool,
    pub allows_printing: bool,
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

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DrawnSignatureCmdJson {
    pub page: usize,
    pub rect: [f64; 4],
    pub strokes: Vec<Vec<[f64; 2]>>,
    pub color: [f64; 3],
    pub width_pt: f64,
    #[serde(default)]
    pub author: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TypedSignatureCmdJson {
    pub page: usize,
    pub nx: f64,
    pub ny: f64,
    pub text: String,
    pub height_pt: f64,
    pub color: [f64; 3],
    #[serde(default)]
    pub author: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FillMarkCmdJson {
    pub page: usize,
    pub nx: f64,
    pub ny: f64,
    pub mark: String,
    pub color: [f64; 3],
    #[serde(default)]
    pub author: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TypewriterCmdJson {
    pub page: usize,
    pub nx: f64,
    pub ny: f64,
    pub text: String,
    pub font_size: f64,
    pub color: [f64; 3],
    #[serde(default)]
    pub author: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct StampCmdJson {
    pub page: usize,
    pub nx: f64,
    pub ny: f64,
    pub stamp: String,
    #[serde(default)]
    pub author: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ShapeCmdJson {
    pub page: usize,
    pub kind: String,
    pub rect: [f64; 4],
    pub color: [f64; 3],
    pub width_pt: f64,
    #[serde(default)]
    pub text: String,
    #[serde(default)]
    pub overlay: String,
    #[serde(default)]
    pub author: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AnnotationUpdateCmdJson {
    pub page: usize,
    pub index: usize,
    pub text: String,
    #[serde(default)]
    pub author: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct HideCommentsCmdJson {
    pub hide: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FlattenCmdJson {
    pub comments: bool,
    pub fields: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SetFieldValueCmdJson {
    pub name: String,
    pub kind: String,
    #[serde(default)]
    pub text_value: Option<String>,
    #[serde(default)]
    pub bool_value: Option<bool>,
    #[serde(default)]
    pub choices: Vec<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProtectCmdJson {
    #[serde(default)]
    pub open_password: Option<String>,
    #[serde(default)]
    pub permissions_password: Option<String>,
    #[serde(default = "default_printing_mode")]
    pub printing: String,
    #[serde(default = "default_changes_mode")]
    pub changes: String,
    #[serde(default)]
    pub copy: bool,
    #[serde(default = "default_true")]
    pub accessibility: bool,
}

fn default_printing_mode() -> String {
    "high".into()
}

fn default_changes_mode() -> String {
    "none".into()
}

fn default_true() -> bool {
    true
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UnlockCmdJson {
    pub password: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WatermarkCmdJson {
    pub text: String,
    pub opacity: f64,
    pub rotation: f64,
    pub font_size: f64,
    pub behind: bool,
    pub color: [f64; 3],
    pub replace: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct HeaderFooterCmdJson {
    pub text: [String; 6],
    pub font_size: f64,
    pub start_number: u32,
    pub replace: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RemoveMarksCmdJson {
    pub kind: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PagesCmdJson {
    pub pages: Vec<usize>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BookmarkAddCmdJson {
    pub title: String,
    pub page: usize,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BookmarkRenameCmdJson {
    pub path: Vec<usize>,
    pub title: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BookmarkDeleteCmdJson {
    pub path: Vec<usize>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PageQueryCmdJson {
    pub page: usize,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LayerVisibleCmdJson {
    pub index: usize,
    pub visible: bool,
}

#[derive(Debug, Clone, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct DigitalSignCmdJson {
    #[serde(default)]
    pub field: Option<String>,
    #[serde(default)]
    pub page: usize,
    #[serde(default)]
    pub rect: Option<[f64; 4]>,
    #[serde(default)]
    pub reason: Option<String>,
    #[serde(default)]
    pub location: Option<String>,
    #[serde(default)]
    pub certify: Option<u8>,
    #[serde(default)]
    pub drawn_strokes: Vec<Vec<[f64; 2]>>,
    #[serde(default)]
    pub typed_text: Option<String>,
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
    last_error: Option<String>,
}

impl Default for PdfEngine {
    fn default() -> Self {
        Self::new()
    }
}

impl PdfEngine {
    pub fn new() -> Self {
        #[cfg(not(target_arch = "wasm32"))]
        CRYPTO_INIT.get_or_init(pdfcraft_engine::sign::init_crypto);
        Self {
            session: Session::new(),
            renderers: HashMap::new(),
            last_error: None,
        }
    }

    pub fn set_last_error(&mut self, err: &BridgeError) {
        self.last_error = Some(err.message.clone());
    }

    pub fn take_last_error(&mut self) -> Option<String> {
        self.last_error.take()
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
        let mut path = Vec::new();
        flatten_outline(&doc.info.outline, 0, &mut path, &mut outline);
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
        let marks = doc.marks();
        let comment_count = doc.info.annotations.iter().filter(|a| a.is_comment()).count();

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
            is_signed: doc.is_signed(),
            signature_count: doc.signatures.len(),
            form_field_count: doc.form.len(),
            comment_count,
            redaction_count: doc.redaction_marks(),
            layer_count: doc.info.layers.len(),
            comments_hidden: doc.comments_hidden(),
            has_watermark: marks.contains(&MarkKind::Watermark),
            has_header_footer: marks.contains(&MarkKind::HeaderFooter),
            can_unlock_owner: doc.can_unlock(),
            allows_printing: doc.allows_printing(),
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
        let at = self.norm_point_to_user(id, cmd.page, cmd.x, cmd.y)?;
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
            "PdfCraft for Android — MobileCraft 0.2.0\n\n",
            "Welcome to MobileCraft PDF running natively on Android with the pure-Rust PdfCraft engine.\n",
            "Every PDF operation executes locally on your device with zero cloud dependencies.\n\n",
            "Highlights in this release:\n",
            "- Fill & Sign: handwritten touch signature pad, typed script signatures, image stamps & quick marks\n",
            "- Digital Signatures: create or import PKCS#12 (.p12/.pfx) IDs and cryptographically sign PDFs\n",
            "- Interactive Forms: fill text fields, checkboxes, radios, dropdowns, and reset forms\n",
            "- Comments & Markup: sticky notes, highlighter, shapes, text boxes, replies & redactions\n",
            "- Document Tools: AES-256 passwords, watermarks, headers/footers, optimizer, Word/HTML/RTF/Image export & Print\n",
            "- Page Organizer: rotate, reorder, duplicate, reverse, insert PDFs, extract, split & delete\n\n",
            "Try searching for 'Signature', 'Android', or 'Security', or scroll to Page 2 to test ",
            "interactive form fields and digital signature signing.\n\n",
            "--- MobileCraft Reference Document ---\n\n",
        );
        let repeated = format!("{body}{body}");
        let bytes = self.session.create_from_text("MobileCraft PDF Sample", &repeated)?;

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
            Edit::AddField {
                page: 1,
                rect: [72.0, 680.0, 360.0, 706.0],
                kind: NewField::Text { multiline: false },
                name: Some("FullName".into()),
            },
        );
        let _ = tmp.apply(
            id,
            Edit::AddField {
                page: 1,
                rect: [72.0, 635.0, 92.0, 655.0],
                kind: NewField::CheckBox,
                name: Some("Approved".into()),
            },
        );
        let _ = tmp.apply(
            id,
            Edit::AddField {
                page: 1,
                rect: [72.0, 520.0, 320.0, 595.0],
                kind: NewField::Signature,
                name: Some("ApproverSignature".into()),
            },
        );
        let _ = tmp.apply(
            id,
            Edit::AddBookmark {
                parent: Vec::new(),
                index: 0,
                title: "Overview".into(),
                page: 0,
                left: None,
                top: None,
            },
        );
        let _ = tmp.apply(
            id,
            Edit::AddBookmark {
                parent: Vec::new(),
                index: 1,
                title: "Form & Approval".into(),
                page: 1,
                left: None,
                top: None,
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
                contents: String::from("Use Sign, Annotate, Organize, or Tools below."),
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

    pub fn add_image_signature(
        &mut self,
        doc_id: i64,
        page: usize,
        nx: f64,
        ny: f64,
        image_bytes: &[u8],
        author: &str,
    ) -> Result<DocSummaryJson, BridgeError> {
        let id = require_doc_id(doc_id)?;
        let sig_img = SignatureImage::from_bytes(image_bytes)
            .map_err(|e| BridgeError::invalid(e.to_string()))?;
        let at = self.norm_point_to_user(id, page, nx, ny)?;
        let edit = {
            let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
            let page_info = doc.info.pages.get(page).ok_or_else(|| BridgeError::invalid("Page index out of range"))?;
            let who = if author.trim().is_empty() { "MobileCraft" } else { author.trim() };
            sig_img
                .edit(page, page_info, at, false, who)
                .ok_or_else(|| BridgeError::invalid("Unable to place signature image"))?
        };
        self.session.apply(id, edit)?;
        self.doc_summary(id)
    }

    pub fn insert_pages_from_pdf(
        &mut self,
        doc_id: i64,
        name: String,
        pdf_bytes: Vec<u8>,
        at: usize,
    ) -> Result<DocSummaryJson, BridgeError> {
        let id = require_doc_id(doc_id)?;
        self.session.apply(
            id,
            Edit::InsertPagesFrom {
                name,
                bytes: Arc::new(pdf_bytes),
                pages: None,
                at,
                field_conflicts: FieldConflicts::Rename,
            },
        )?;
        self.doc_summary(id)
    }

    pub fn create_self_signed_digital_id(
        &self,
        common_name: &str,
        org: &str,
        email: &str,
        password: &str,
    ) -> Result<Vec<u8>, BridgeError> {
        let cn = common_name.trim();
        if cn.is_empty() {
            return Err(BridgeError::invalid("Common name is required"));
        }
        if password.chars().count() < pkcs12::MIN_PASSWORD_CHARS {
            return Err(BridgeError::invalid(format!(
                "Password must be at least {} characters",
                pkcs12::MIN_PASSWORD_CHARS
            )));
        }
        let key = PrivateKey::generate_p256()?;
        let dn = Name::build(cn, "", org.trim(), email.trim(), "");
        let now = self.session.now_secs().max(1_700_000_000);
        let from = Time::from_unix(now);
        let digest = DigestAlg::Sha256.digest(&[&now.to_le_bytes(), &key.public_key().spki()]);
        let mut serial = digest[..16].to_vec();
        serial[0] = (serial[0] & 0x7F) | 0x01;
        let cert = Certificate::self_signed(&dn, &key, from, 5, &serial)?;
        let digital_id = DigitalId {
            key,
            certificate: cert,
            chain: Vec::new(),
            friendly_name: Some(cn.to_owned()),
        };
        Ok(pkcs12::write(&digital_id, password)?)
    }

    pub fn sign_with_pkcs12(
        &mut self,
        doc_id: i64,
        p12_bytes: &[u8],
        password: &str,
        cmd: DigitalSignCmdJson,
        graphic_image_bytes: Option<&[u8]>,
    ) -> Result<DocSummaryJson, BridgeError> {
        let id = require_doc_id(doc_id)?;
        let digital_id = pkcs12::open(p12_bytes, password)?;
        let rect_user = if cmd.field.as_deref().is_none_or(|f| f.trim().is_empty()) {
            match cmd.rect {
                Some(r) => Some(self.norm_rect_to_user_f64(id, cmd.page, r)?),
                None => None,
            }
        } else {
            None
        };

        let graphic = if !cmd.drawn_strokes.is_empty() {
            let y_up: Vec<Vec<[f64; 2]>> = cmd
                .drawn_strokes
                .into_iter()
                .map(|stroke| {
                    stroke
                        .into_iter()
                        .filter(|p| p[0].is_finite() && p[1].is_finite())
                        .map(|p| [p[0].clamp(0.0, 1.0), 1.0 - p[1].clamp(0.0, 1.0)])
                        .collect::<Vec<_>>()
                })
                .filter(|s| !s.is_empty())
                .collect();
            if y_up.is_empty() { None } else { Some(Graphic::Strokes(y_up)) }
        } else if let Some(typed) = cmd.typed_text.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            typed_signature_graphic(typed)
        } else if let Some(img) = graphic_image_bytes.filter(|b| !b.is_empty()) {
            Some(
                SignatureImage::from_bytes(img)
                    .map_err(|e| BridgeError::invalid(e.to_string()))?
                    .graphic(),
            )
        } else {
            None
        };

        let reason = cmd.reason.map(|s| s.trim().to_owned()).filter(|s| !s.is_empty());
        let location = cmd.location.map(|s| s.trim().to_owned()).filter(|s| !s.is_empty());
        let field = cmd.field.map(|s| s.trim().to_owned()).filter(|s| !s.is_empty());

        let opts = SignOptions {
            field,
            page: cmd.page,
            rect: rect_user,
            new_field_name: None,
            reason: reason.clone(),
            location: location.clone(),
            contact: None,
            date: String::new(),
            certify: cmd.certify.filter(|c| (1..=3).contains(c)),
            appearance: Appearance {
                name: true,
                date: true,
                reason: reason.is_some(),
                location: location.is_some(),
                distinguished_name: false,
                labels: true,
            },
            graphic,
            ..SignOptions::default()
        };

        let signed_bytes = self.session.sign(id, &digital_id, opts)?;
        let path = self.session.get(id).and_then(|d| d.path.clone());
        self.session.mark_signed(id, signed_bytes, path)?;
        self.renderers.remove(&id.0);
        self.doc_summary(id)
    }

    pub fn export_document(&self, doc_id: i64, format: &str, page: usize, dpi: u32) -> Result<Vec<u8>, BridgeError> {
        let id = require_doc_id(doc_id)?;
        let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
        let fmt = format.trim().to_ascii_lowercase();
        match fmt.as_str() {
            "docx" | "pptx" | "html" | "rtf" | "md" | "txt" => {
                doc.check_copying()?;
            }
            _ => {}
        }
        match fmt.as_str() {
            "docx" => Ok(doc.export_office(OfficeFormat::Docx)),
            "pptx" => Ok(doc.export_office(OfficeFormat::Pptx)),
            "html" => Ok(doc.export_office(OfficeFormat::Html)),
            "rtf" => Ok(doc.export_office(OfficeFormat::Rtf)),
            "md" => Ok(doc.export_office(OfficeFormat::Markdown)),
            "txt" => {
                let all_pages: Vec<usize> = (0..doc.info.pages.len()).collect();
                let mut exporter = Exporter::new(doc);
                exporter
                    .text_of(&all_pages)
                    .map(String::into_bytes)
                    .map_err(|e| BridgeError::new("EXPORT_ERROR", e))
            }
            "png" => {
                let mut exporter = Exporter::new(doc);
                exporter
                    .image(page, f64::from(dpi.clamp(72, 300)), ImageFormat::Png)
                    .map_err(|e| BridgeError::new("EXPORT_ERROR", e))
            }
            "jpeg" | "jpg" => {
                let mut exporter = Exporter::new(doc);
                exporter
                    .image(page, f64::from(dpi.clamp(72, 300)), ImageFormat::Jpeg { quality: 90 })
                    .map_err(|e| BridgeError::new("EXPORT_ERROR", e))
            }
            _ => Err(BridgeError::invalid(format!("Unsupported export format: {format}"))),
        }
    }

    pub fn optimize_pdf(&self, doc_id: i64) -> Result<Vec<u8>, BridgeError> {
        let id = require_doc_id(doc_id)?;
        let (bytes, _merged, _refused) = self.session.reduced_bytes(id)?;
        Ok(bytes.as_ref().clone())
    }

    pub fn split_pdf(&self, doc_id: i64, pages_per_part: usize) -> Result<Vec<(usize, usize, Vec<u8>)>, BridgeError> {
        let id = require_doc_id(doc_id)?;
        let parts = self.session.split(id, &SplitBy::PageCount(pages_per_part.max(1)))?;
        Ok(parts
            .into_iter()
            .map(|(start, end, bytes)| (start, end, bytes.as_ref().clone()))
            .collect())
    }

    pub fn dispatch_action(&mut self, doc_id: i64, action: &str, payload_json: &str) -> Result<Value, BridgeError> {
        let id = require_doc_id(doc_id)?;
        let parse_err = |e: serde_json::Error| BridgeError::invalid(e.to_string());
        match action {
            "add_drawn_signature" => {
                let cmd: DrawnSignatureCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                let strokes_user = self.map_pad_strokes(id, cmd.page, cmd.rect, cmd.strokes)?;
                let shape = Shape::Signature { strokes: strokes_user };
                let mut style = Style::default_for(&shape);
                style.color = clamp_rgb(cmd.color);
                style.width = cmd.width_pt.clamp(0.8, 12.0);
                let author = if cmd.author.trim().is_empty() { "MobileCraft".into() } else { cmd.author };
                self.session.apply(
                    id,
                    Edit::AddAnnotation(NewAnnotation {
                        page: cmd.page,
                        shape,
                        style,
                        contents: String::new(),
                        author,
                    }),
                )?;
                to_json_value(self.doc_summary(id)?)
            }
            "add_typed_signature" => {
                let cmd: TypedSignatureCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                let text = cmd.text.trim();
                if text.is_empty() {
                    return Err(BridgeError::invalid("Signature text cannot be empty"));
                }
                let (at, rotation) = {
                    let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
                    let page_info = doc.info.pages.get(cmd.page).ok_or_else(|| BridgeError::invalid("Page index out of range"))?;
                    (norm_to_user(page_info, cmd.nx, cmd.ny)?, i64::from(page_info.rotation))
                };
                let shape = typed_signature_shape(at, text, cmd.height_pt.clamp(12.0, 96.0), rotation)
                    .ok_or_else(|| BridgeError::invalid("Text has no script outlines (use Latin letters/digits)"))?;
                let mut style = Style::default_for(&shape);
                style.color = clamp_rgb(cmd.color);
                let author = if cmd.author.trim().is_empty() { "MobileCraft".into() } else { cmd.author };
                self.session.apply(
                    id,
                    Edit::AddAnnotation(NewAnnotation {
                        page: cmd.page,
                        shape,
                        style,
                        contents: String::new(),
                        author,
                    }),
                )?;
                to_json_value(self.doc_summary(id)?)
            }
            "add_fill_mark" => {
                let cmd: FillMarkCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                let mark = match cmd.mark.as_str() {
                    "check" => FillMark::Check,
                    "cross" => FillMark::Cross,
                    "dot" => FillMark::Dot,
                    "line" => FillMark::Line,
                    other => return Err(BridgeError::invalid(format!("Unknown fill mark: {other}"))),
                };
                let (at, rotation) = {
                    let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
                    let page_info = doc.info.pages.get(cmd.page).ok_or_else(|| BridgeError::invalid("Page index out of range"))?;
                    (norm_to_user(page_info, cmd.nx, cmd.ny)?, i64::from(page_info.rotation))
                };
                let shape = Shape::Mark { rect: mark.rect_at(at, rotation), mark };
                let mut style = Style::default_for(&shape);
                style.color = clamp_rgb(cmd.color);
                let author = if cmd.author.trim().is_empty() { "MobileCraft".into() } else { cmd.author };
                self.session.apply(
                    id,
                    Edit::AddAnnotation(NewAnnotation {
                        page: cmd.page,
                        shape,
                        style,
                        contents: String::new(),
                        author,
                    }),
                )?;
                to_json_value(self.doc_summary(id)?)
            }
            "add_typewriter" => {
                let cmd: TypewriterCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                if cmd.text.trim().is_empty() {
                    return Err(BridgeError::invalid("Text cannot be empty"));
                }
                let font_size = cmd.font_size.clamp(6.0, 48.0);
                let (at, rotation) = {
                    let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
                    let page_info = doc.info.pages.get(cmd.page).ok_or_else(|| BridgeError::invalid("Page index out of range"))?;
                    (norm_to_user(page_info, cmd.nx, cmd.ny)?, i64::from(page_info.rotation))
                };
                let width = ((cmd.text.chars().count() as f64) * font_size * 0.65 + 24.0).clamp(80.0, 320.0);
                let height = (font_size * 1.65).max(20.0);
                let rect = text_box_at(rotation, at, width, height)
                    .ok_or_else(|| BridgeError::invalid("Invalid typewriter placement"))?;
                let shape = Shape::Typewriter { rect, font_size };
                let mut style = Style::default_for(&shape);
                style.color = clamp_rgb(cmd.color);
                let author = if cmd.author.trim().is_empty() { "MobileCraft".into() } else { cmd.author };
                self.session.apply(
                    id,
                    Edit::AddAnnotation(NewAnnotation {
                        page: cmd.page,
                        shape,
                        style,
                        contents: cmd.text,
                        author,
                    }),
                )?;
                to_json_value(self.doc_summary(id)?)
            }
            "add_stamp" => {
                let cmd: StampCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                let stamp = StampKind::ALL
                    .into_iter()
                    .find(|s| s.name().eq_ignore_ascii_case(&cmd.stamp) || s.label().eq_ignore_ascii_case(&cmd.stamp))
                    .ok_or_else(|| BridgeError::invalid(format!("Unknown stamp: {}", cmd.stamp)))?;
                let (at, rotation) = {
                    let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
                    let page_info = doc.info.pages.get(cmd.page).ok_or_else(|| BridgeError::invalid("Page index out of range"))?;
                    (norm_to_user(page_info, cmd.nx, cmd.ny)?, i64::from(page_info.rotation))
                };
                let (w, h) = stamp.size();
                let left_at = displayed_offset(rotation, at, -w / 2.0, 0.0);
                let rect = signature_image::upright_box(rotation, left_at, w, h)
                    .ok_or_else(|| BridgeError::invalid("Invalid stamp placement"))?;
                let author = if cmd.author.trim().is_empty() { "MobileCraft".into() } else { cmd.author };
                let by = (stamp.group() == StampGroup::Dynamic).then(|| self.session.stamp_by_line(&author));
                let shape = Shape::Stamp { rect, stamp, by };
                let style = Style::default_for(&shape);
                self.session.apply(
                    id,
                    Edit::AddAnnotation(NewAnnotation {
                        page: cmd.page,
                        shape,
                        style,
                        contents: String::new(),
                        author,
                    }),
                )?;
                to_json_value(self.doc_summary(id)?)
            }
            "flatten_fill_sign" => {
                self.session.apply(id, Edit::FlattenFillSign)?;
                to_json_value(self.doc_summary(id)?)
            }
            "add_shape" => {
                let cmd: ShapeCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                let (p0, p1, view_rect, user_rect, quad) = {
                    let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
                    let page_info = doc.info.pages.get(cmd.page).ok_or_else(|| BridgeError::invalid("Page index out of range"))?;
                    if !cmd.rect.iter().all(|v| v.is_finite()) {
                        return Err(BridgeError::invalid("Non-finite shape bounds"));
                    }
                    let pw = f64::from(page_info.width);
                    let ph = f64::from(page_info.height);
                    let vx0 = cmd.rect[0].clamp(0.0, 1.0) * pw;
                    let vy0 = cmd.rect[1].clamp(0.0, 1.0) * ph;
                    let vx1 = cmd.rect[2].clamp(0.0, 1.0) * pw;
                    let vy1 = cmd.rect[3].clamp(0.0, 1.0) * ph;
                    let p0 = page_info.view_to_user_f64(vx0, vy0);
                    let p1 = page_info.view_to_user_f64(vx1, vy1);
                    let vr = [
                        vx0.min(vx1) as f32,
                        vy0.min(vy1) as f32,
                        vx0.max(vx1) as f32,
                        vy0.max(vy1) as f32,
                    ];
                    let ur = page_info.view_rect_to_user(vr).map(f64::from);
                    let q = page_info.view_rect_to_quad(vr);
                    (p0, p1, vr, ur, q)
                };
                let _ = view_rect;
                let shape = match cmd.kind.as_str() {
                    "rect" => Shape::Rectangle { rect: user_rect },
                    "oval" => Shape::Oval { rect: user_rect },
                    "line" => Shape::Line { from: p0, to: p1, start: LineEnding::None, end: LineEnding::None },
                    "arrow" => Shape::Line { from: p0, to: p1, start: LineEnding::None, end: LineEnding::OpenArrow },
                    "textbox" => Shape::TextBox { rect: user_rect, font_size: 12.0 },
                    "highlight" => Shape::TextMarkup { kind: Markup::Highlight, quads: vec![quad] },
                    "underline" => Shape::TextMarkup { kind: Markup::Underline, quads: vec![quad] },
                    "strikeout" => Shape::TextMarkup { kind: Markup::StrikeOut, quads: vec![quad] },
                    "squiggly" => Shape::TextMarkup { kind: Markup::Squiggly, quads: vec![quad] },
                    "redact" => {
                        let look = OverlayLook::default();
                        Shape::Redact { quads: vec![quad], overlay: cmd.overlay.clone(), look }
                    }
                    other => return Err(BridgeError::invalid(format!("Unknown shape kind: {other}"))),
                };
                let mut style = Style::default_for(&shape);
                if cmd.kind != "redact" {
                    style.color = clamp_rgb(cmd.color);
                    style.width = cmd.width_pt.clamp(0.5, 24.0);
                    if cmd.kind == "highlight" {
                        style.opacity = 0.35;
                    }
                }
                let author = if cmd.author.trim().is_empty() { "MobileCraft".into() } else { cmd.author };
                self.session.apply(
                    id,
                    Edit::AddAnnotation(NewAnnotation {
                        page: cmd.page,
                        shape,
                        style,
                        contents: cmd.text,
                        author,
                    }),
                )?;
                to_json_value(self.doc_summary(id)?)
            }
            "list_all_annotations" => {
                let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
                let items: Vec<CommentItemJson> = doc
                    .info
                    .annotations
                    .iter()
                    .filter(|a| a.subtype != "Popup" && a.state.is_none())
                    .map(|a| {
                        let rect_normalized = doc
                            .info
                            .pages
                            .get(a.page)
                            .map(|p| user_rect_to_norm(p, a.shown_rect(p.rotation)))
                            .unwrap_or([0.0; 4]);
                        CommentItemJson {
                            page: a.page,
                            index: a.index,
                            subtype: a.subtype.clone(),
                            contents: a.contents.clone().unwrap_or_default(),
                            author: a.author.clone().unwrap_or_default(),
                            modified: a.modified.clone(),
                            is_reply: a.is_reply(),
                            parent_page: a.parent.map(|(p, _)| p),
                            parent_index: a.parent.map(|(_, idx)| idx),
                            rect_normalized,
                        }
                    })
                    .collect();
                to_json_value(items)
            }
            "update_annotation_text" => {
                let cmd: AnnotationUpdateCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                self.session.apply(
                    id,
                    Edit::SetAnnotationContents { page: cmd.page, index: cmd.index, text: cmd.text },
                )?;
                to_json_value(self.doc_summary(id)?)
            }
            "reply_annotation" => {
                let cmd: AnnotationUpdateCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                let author = if cmd.author.trim().is_empty() { "MobileCraft".into() } else { cmd.author };
                self.session.apply(
                    id,
                    Edit::ReplyToAnnotation { page: cmd.page, index: cmd.index, text: cmd.text, author },
                )?;
                to_json_value(self.doc_summary(id)?)
            }
            "set_hide_comments" => {
                let cmd: HideCommentsCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                let _ = self.session.set_hide_comments(id, cmd.hide);
                to_json_value(self.doc_summary(id)?)
            }
            "apply_redactions" => {
                self.session.apply(id, Edit::ApplyRedactions { pages: None })?;
                to_json_value(self.doc_summary(id)?)
            }
            "clear_redactions" => {
                self.session.apply(id, Edit::ClearRedactions)?;
                to_json_value(self.doc_summary(id)?)
            }
            "flatten_document" => {
                let cmd: FlattenCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                self.session.apply(id, Edit::Flatten { comments: cmd.comments, fields: cmd.fields })?;
                to_json_value(self.doc_summary(id)?)
            }
            "sanitize_document" => {
                self.session.apply(id, Edit::Sanitize)?;
                to_json_value(self.doc_summary(id)?)
            }
            "list_form_fields" => {
                let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
                let fields: Vec<FormFieldJson> = doc
                    .form
                    .iter()
                    .filter(|f| f.kind != pdfcraft_engine::FormFieldKind::PushButton)
                    .map(|f| {
                        let kind = match f.kind {
                            pdfcraft_engine::FormFieldKind::Text => "text",
                            pdfcraft_engine::FormFieldKind::CheckBox => "checkbox",
                            pdfcraft_engine::FormFieldKind::Radio => "radio",
                            pdfcraft_engine::FormFieldKind::Combo => "combo",
                            pdfcraft_engine::FormFieldKind::List => "list",
                            pdfcraft_engine::FormFieldKind::Signature => "signature",
                            pdfcraft_engine::FormFieldKind::PushButton => "button",
                        }
                        .to_owned();
                        let checked = f.kind == pdfcraft_engine::FormFieldKind::CheckBox
                            && (0..f.widgets.len()).any(|i| f.widget_on(i));
                        let radio_options = if f.kind == pdfcraft_engine::FormFieldKind::Radio {
                            (0..f.widgets.len())
                                .filter_map(|i| f.export_of(i).or_else(|| f.widgets[i].on_state.as_deref()).map(str::to_owned))
                                .collect()
                        } else {
                            Vec::new()
                        };
                        let first_widget = f.widgets.first();
                        let page = first_widget.and_then(|w| w.page);
                        let rect_normalized = first_widget.and_then(|w| {
                            let p = w.page.and_then(|pi| doc.info.pages.get(pi))?;
                            Some(user_rect_to_norm(p, w.rect.map(|v| v as f32)))
                        });
                        FormFieldJson {
                            name: f.name.clone(),
                            kind,
                            value: f.value.first().cloned().unwrap_or_default(),
                            display_value: f.display_value(),
                            read_only: f.read_only(),
                            required: f.has(form_flags::REQUIRED),
                            multiline: f.has(form_flags::MULTILINE),
                            password: f.has(form_flags::PASSWORD),
                            checked,
                            options: f
                                .options
                                .iter()
                                .map(|(e, d)| FormOptionJson { export: e.clone(), label: d.clone() })
                                .collect(),
                            radio_options,
                            page,
                            rect_normalized,
                        }
                    })
                    .collect();
                to_json_value(fields)
            }
            "set_field_value" => {
                let cmd: SetFieldValueCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                let value = match cmd.kind.as_str() {
                    "checkbox" => FieldValue::Check(cmd.bool_value.unwrap_or(false)),
                    "radio" => FieldValue::Radio(cmd.text_value.filter(|s| !s.is_empty())),
                    "combo" | "list" => FieldValue::Choice(if !cmd.choices.is_empty() {
                        cmd.choices
                    } else {
                        cmd.text_value.into_iter().collect()
                    }),
                    _ => FieldValue::Text(cmd.text_value.unwrap_or_default()),
                };
                self.session.apply(id, Edit::SetFieldValue { name: cmd.name, value })?;
                to_json_value(self.doc_summary(id)?)
            }
            "reset_form" => {
                self.session.apply(id, Edit::ResetForm { names: None })?;
                to_json_value(self.doc_summary(id)?)
            }
            "list_signatures" => {
                let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
                let sigs: Vec<SignatureItemJson> = doc
                    .signatures
                    .iter()
                    .map(|s| {
                        let status = if !s.signed {
                            "unsigned"
                        } else {
                            match s.status {
                                SignatureStatus::Valid => "valid",
                                SignatureStatus::Unknown => "unknown",
                                SignatureStatus::Invalid => "invalid",
                            }
                        }
                        .to_owned();
                        let rect_normalized = s.rect.and_then(|r| {
                            let p = s.page.and_then(|pi| doc.info.pages.get(pi))?;
                            Some(user_rect_to_norm(p, r.map(|v| v as f32)))
                        });
                        SignatureItemJson {
                            field: s.field.clone(),
                            signed: s.signed,
                            read_only: s.read_only,
                            page: s.page,
                            rect_normalized,
                            signer: s.signer.clone(),
                            date: s.date.clone(),
                            reason: s.reason.clone(),
                            location: s.location.clone(),
                            status,
                            summary: s.summary().to_owned(),
                            details: s.details.iter().map(|d| d.message.clone()).collect(),
                            algorithm: s.algorithm.clone(),
                            is_self_signed: s.certificate.as_ref().is_some_and(Certificate::is_self_signed),
                        }
                    })
                    .collect();
                to_json_value(sigs)
            }
            "get_security" => {
                let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
                let summary = doc.security_summary();
                let info = SecurityInfoJson {
                    encrypted: doc.info.encrypted || summary.is_some(),
                    method: summary.as_ref().map(|s| s.method.clone()).unwrap_or_else(|| "None".into()),
                    owner: summary.as_ref().map(|s| s.owner).unwrap_or(true),
                    pending: summary.as_ref().is_some_and(|s| s.pending),
                    allows_printing: doc.allows_printing(),
                    allows_copying: doc.allows_copying(),
                    allows_modification: doc.allows_modification(),
                    allows_annotation: doc.allows_annotation(),
                    allows_form_filling: doc.allows_form_filling(),
                    allows_assembly: doc.allows_assembly(),
                    allows_page_extraction: doc.allows_page_extraction(),
                    allows_security_change: doc.allows_security_change(),
                    can_unlock: doc.can_unlock(),
                };
                to_json_value(info)
            }
            "protect_document" => {
                let cmd: ProtectCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                let printing = match cmd.printing.as_str() {
                    "none" => Printing::None,
                    "low" => Printing::Low,
                    _ => Printing::High,
                };
                let changes = match cmd.changes.as_str() {
                    "pages" => Changes::Pages,
                    "fillSign" => Changes::FillSign,
                    "commentFillSign" => Changes::CommentFillSign,
                    "anyExceptExtract" => Changes::AnyExceptExtract,
                    _ => Changes::None,
                };
                let prot = Protection {
                    open_password: cmd.open_password.filter(|s| !s.is_empty()),
                    permissions_password: cmd.permissions_password.filter(|s| !s.is_empty()),
                    printing,
                    changes,
                    copy: cmd.copy,
                    accessibility: cmd.accessibility,
                    ..Protection::default()
                };
                self.session.apply(id, Edit::Protect(prot))?;
                to_json_value(self.doc_summary(id)?)
            }
            "remove_protection" => {
                self.session.apply(id, Edit::RemoveProtection)?;
                to_json_value(self.doc_summary(id)?)
            }
            "unlock_owner" => {
                let cmd: UnlockCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                self.session.unlock(id, &cmd.password)?;
                to_json_value(self.doc_summary(id)?)
            }
            "add_watermark" => {
                let cmd: WatermarkCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                let count = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?.info.pages.len();
                let settings = Watermark {
                    text: cmd.text,
                    source: None,
                    scale: 0.5,
                    font_size: cmd.font_size.clamp(0.0, 200.0),
                    color: clamp_rgb(cmd.color),
                    opacity: cmd.opacity.clamp(0.05, 1.0),
                    rotation: cmd.rotation,
                    behind: cmd.behind,
                    offset: [0.0, 0.0],
                };
                self.session.apply(
                    id,
                    Edit::AddWatermark {
                        pages: (0..count).collect(),
                        settings,
                        replace: cmd.replace,
                        file: None,
                    },
                )?;
                to_json_value(self.doc_summary(id)?)
            }
            "add_header_footer" => {
                let cmd: HeaderFooterCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                let count = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?.info.pages.len();
                let settings = HeaderFooter {
                    text: cmd.text,
                    font_size: cmd.font_size.clamp(6.0, 36.0),
                    start_number: cmd.start_number.max(1),
                    ..HeaderFooter::default()
                };
                self.session.apply(
                    id,
                    Edit::AddHeaderFooter {
                        pages: (0..count).collect(),
                        settings,
                        replace: cmd.replace,
                    },
                )?;
                to_json_value(self.doc_summary(id)?)
            }
            "remove_marks" => {
                let cmd: RemoveMarksCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                let kind = match cmd.kind.as_str() {
                    "watermark" => MarkKind::Watermark,
                    "headerFooter" => MarkKind::HeaderFooter,
                    "background" => MarkKind::Background,
                    other => return Err(BridgeError::invalid(format!("Unknown mark kind: {other}"))),
                };
                self.session.apply(id, Edit::RemoveMarks { kind })?;
                to_json_value(self.doc_summary(id)?)
            }
            "duplicate_pages" => {
                let cmd: PagesCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                self.session.apply(id, Edit::DuplicatePages { pages: cmd.pages, at: None })?;
                to_json_value(self.doc_summary(id)?)
            }
            "reverse_pages" => {
                let cmd: PagesCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                self.session.apply(id, Edit::ReversePages { pages: cmd.pages })?;
                to_json_value(self.doc_summary(id)?)
            }
            "add_bookmark" => {
                let cmd: BookmarkAddCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                let index = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?.info.outline.len();
                self.session.apply(
                    id,
                    Edit::AddBookmark {
                        parent: Vec::new(),
                        index,
                        title: cmd.title,
                        page: cmd.page,
                        left: None,
                        top: None,
                    },
                )?;
                to_json_value(self.doc_summary(id)?)
            }
            "rename_bookmark" => {
                let cmd: BookmarkRenameCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                self.session.apply(id, Edit::RenameBookmark { path: cmd.path, title: cmd.title })?;
                to_json_value(self.doc_summary(id)?)
            }
            "delete_bookmark" => {
                let cmd: BookmarkDeleteCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                self.session.apply(id, Edit::DeleteBookmark { path: cmd.path })?;
                to_json_value(self.doc_summary(id)?)
            }
            "list_page_links" => {
                let cmd: PageQueryCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
                let page_info = doc.info.pages.get(cmd.page).ok_or_else(|| BridgeError::invalid("Page index out of range"))?;
                let links: Vec<PageLinkJson> = doc
                    .info
                    .links
                    .iter()
                    .filter(|l| l.page == cmd.page)
                    .filter_map(|l| {
                        let (target_page, uri) = match &l.target {
                            LinkTarget::Page(p, _) => (Some(*p), None),
                            LinkTarget::Uri(u) => (None, Some(u.clone())),
                            _ => return None,
                        };
                        Some(PageLinkJson {
                            rect_normalized: user_rect_to_norm(page_info, l.rect),
                            target_page,
                            uri,
                        })
                    })
                    .collect();
                to_json_value(links)
            }
            "list_layers" => {
                let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
                let layers: Vec<LayerItemJson> = doc
                    .info
                    .layers
                    .iter()
                    .enumerate()
                    .map(|(index, l)| LayerItemJson {
                        index,
                        name: l.name.clone(),
                        visible: l.visible,
                    })
                    .collect();
                to_json_value(layers)
            }
            "set_layer_visible" => {
                let cmd: LayerVisibleCmdJson = serde_json::from_str(payload_json).map_err(parse_err)?;
                let changed = self.session.set_layer_visible(id, cmd.index, cmd.visible);
                if changed {
                    self.renderers.remove(&id.0);
                }
                to_json_value(self.doc_summary(id)?)
            }
            "reset_layers" => {
                let changed = self.session.reset_layers(id);
                if changed {
                    self.renderers.remove(&id.0);
                }
                to_json_value(self.doc_summary(id)?)
            }
            other => Err(BridgeError::invalid(format!("Unknown engine action: {other}"))),
        }
    }

    fn norm_point_to_user(&self, id: DocId, page: usize, nx: f64, ny: f64) -> Result<[f64; 2], BridgeError> {
        let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
        let page_info = doc.info.pages.get(page).ok_or_else(|| BridgeError::invalid("Page index out of range"))?;
        norm_to_user(page_info, nx, ny)
    }

    fn norm_rect_to_user_f64(&self, id: DocId, page: usize, rect: [f64; 4]) -> Result<[f64; 4], BridgeError> {
        let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
        let page_info = doc.info.pages.get(page).ok_or_else(|| BridgeError::invalid("Page index out of range"))?;
        if !rect.iter().all(|v| v.is_finite()) {
            return Err(BridgeError::invalid("Invalid coordinates"));
        }
        let pw = f64::from(page_info.width);
        let ph = f64::from(page_info.height);
        let x0 = (rect[0].min(rect[2]).clamp(0.0, 1.0) * pw) as f32;
        let y0 = (rect[1].min(rect[3]).clamp(0.0, 1.0) * ph) as f32;
        let x1 = (rect[0].max(rect[2]).clamp(0.0, 1.0) * pw) as f32;
        let y1 = (rect[1].max(rect[3]).clamp(0.0, 1.0) * ph) as f32;
        Ok(page_info.view_rect_to_user([x0, y0, x1, y1]).map(f64::from))
    }

    fn map_pad_strokes(
        &self,
        id: DocId,
        page: usize,
        rect: [f64; 4],
        strokes: Vec<Vec<[f64; 2]>>,
    ) -> Result<Vec<Vec<[f64; 2]>>, BridgeError> {
        let doc = self.session.get(id).ok_or_else(|| BridgeError::not_found("Document not open"))?;
        let page_info = doc.info.pages.get(page).ok_or_else(|| BridgeError::invalid("Page index out of range"))?;
        if !rect.iter().all(|v| v.is_finite()) {
            return Err(BridgeError::invalid("Invalid signature box"));
        }
        let pw = f64::from(page_info.width);
        let ph = f64::from(page_info.height);
        let rx0 = rect[0].min(rect[2]).clamp(0.0, 1.0);
        let ry0 = rect[1].min(rect[3]).clamp(0.0, 1.0);
        let rw = (rect[2] - rect[0]).abs().max(0.02);
        let rh = (rect[3] - rect[1]).abs().max(0.02);
        let mut mapped = Vec::new();
        for stroke in strokes {
            let pts: Vec<[f64; 2]> = stroke
                .into_iter()
                .filter(|p| p[0].is_finite() && p[1].is_finite())
                .map(|p| {
                    let vx = (rx0 + p[0].clamp(0.0, 1.0) * rw) * pw;
                    let vy = (ry0 + p[1].clamp(0.0, 1.0) * rh) * ph;
                    page_info.view_to_user_f64(vx, vy)
                })
                .collect();
            if !pts.is_empty() {
                mapped.push(pts);
            }
        }
        if mapped.is_empty() {
            return Err(BridgeError::invalid("Signature has no valid strokes"));
        }
        Ok(mapped)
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

fn to_json_value<T: Serialize>(value: T) -> Result<Value, BridgeError> {
    serde_json::to_value(value).map_err(|e| BridgeError::internal(e.to_string()))
}

fn norm_to_user(page_info: &PageInfo, nx: f64, ny: f64) -> Result<[f64; 2], BridgeError> {
    if !nx.is_finite() || !ny.is_finite() {
        return Err(BridgeError::invalid("Invalid coordinates"));
    }
    Ok(page_info.view_to_user_f64(
        nx.clamp(0.0, 1.0) * f64::from(page_info.width),
        ny.clamp(0.0, 1.0) * f64::from(page_info.height),
    ))
}

fn user_rect_to_norm(page_info: &PageInfo, rect: [f32; 4]) -> [f32; 4] {
    let pw = page_info.width.max(1.0);
    let ph = page_info.height.max(1.0);
    let a = page_info.user_to_view(rect[0], rect[1]);
    let b = page_info.user_to_view(rect[2], rect[3]);
    [
        (a[0].min(b[0]) / pw).clamp(0.0, 1.0),
        (a[1].min(b[1]) / ph).clamp(0.0, 1.0),
        (a[0].max(b[0]) / pw).clamp(0.0, 1.0),
        (a[1].max(b[1]) / ph).clamp(0.0, 1.0),
    ]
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

fn flatten_outline(
    items: &[OutlineItem],
    level: usize,
    path: &mut Vec<usize>,
    out: &mut Vec<OutlineNodeJson>,
) {
    for (idx, item) in items.iter().enumerate() {
        path.push(idx);
        out.push(OutlineNodeJson {
            title: item.title.clone(),
            page: item.page,
            level,
            path: path.clone(),
        });
        flatten_outline(&item.children, level + 1, path, out);
        path.pop();
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn sample_render_search_annotate_organize_save_roundtrip() {
        let mut engine = PdfEngine::new();
        let sample = engine.create_sample_pdf().expect("sample pdf");
        assert!(sample.starts_with(b"%PDF-"));

        let summary = engine.open_bytes("sample.pdf", sample, None).expect("open sample");
        assert!(summary.page_count >= 2);
        assert!(!summary.dirty);
        assert!(summary.form_field_count >= 2);
        assert!(summary.signature_count >= 1);
        assert!(!summary.outline.is_empty());

        let bmp = engine.render_page(summary.doc_id, 0, 720, 1280, false).expect("render");
        assert!(bmp.width > 100 && bmp.height > 100);
        assert_eq!(bmp.rgba.len(), (bmp.width as usize) * (bmp.height as usize) * 4);

        let hits = engine.search_text(summary.doc_id, "Android", false, 20).expect("search");
        assert!(!hits.is_empty());
        assert_eq!(hits[0].page, 0);
        assert!(!hits[0].rects.is_empty());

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
        assert!(after_note.comment_count >= 2);

        let after_rot = engine.rotate_pages(summary.doc_id, vec![0], 90).expect("rotate");
        assert_ne!(after_rot.pages[0].rotation, summary.pages[0].rotation);
        let after_undo = engine.undo(summary.doc_id).expect("undo");
        assert_eq!(after_undo.pages[0].rotation, summary.pages[0].rotation);
        let after_redo = engine.redo(summary.doc_id).expect("redo");
        assert_ne!(after_redo.pages[0].rotation, summary.pages[0].rotation);

        let saved = engine.save_bytes(summary.doc_id).expect("save bytes");
        let reopened = engine.open_bytes("reopened.pdf", saved, None).expect("reopen saved");
        assert_eq!(reopened.page_count, after_redo.page_count);

        engine.close(reopened.doc_id);
        engine.close(summary.doc_id);
    }

    #[test]
    fn fill_sign_forms_markup_redaction_and_bookmarks_work() {
        let mut engine = PdfEngine::new();
        let sample = engine.create_sample_pdf().expect("sample");
        let summary = engine.open_bytes("sample.pdf", sample, None).expect("open");
        let doc_id = summary.doc_id;

        // Fill & Sign: drawn signature, typed signature, check mark, typewriter, stamp, image signature
        let res = engine
            .dispatch_action(
                doc_id,
                "add_drawn_signature",
                &json!({
                    "page": 0,
                    "rect": [0.1, 0.65, 0.45, 0.78],
                    "strokes": [[[0.05, 0.8], [0.5, 0.2], [0.95, 0.7]]],
                    "color": [0.05, 0.1, 0.45],
                    "widthPt": 2.0,
                    "author": "Tester"
                })
                .to_string(),
            )
            .expect("drawn sig");
        assert!(res["dirty"].as_bool().unwrap());

        engine
            .dispatch_action(
                doc_id,
                "add_typed_signature",
                &json!({
                    "page": 0,
                    "nx": 0.5,
                    "ny": 0.7,
                    "text": "Ada Lovelace",
                    "heightPt": 28.0,
                    "color": [0.0, 0.0, 0.0],
                    "author": "Tester"
                })
                .to_string(),
            )
            .expect("typed sig");

        engine
            .dispatch_action(
                doc_id,
                "add_fill_mark",
                &json!({ "page": 1, "nx": 0.3, "ny": 0.3, "mark": "check", "color": [0.1, 0.5, 0.2] }).to_string(),
            )
            .expect("fill mark");

        engine
            .dispatch_action(
                doc_id,
                "add_typewriter",
                &json!({ "page": 1, "nx": 0.2, "ny": 0.4, "text": "Approved 2026", "fontSize": 12.0, "color": [0.0, 0.0, 0.0] }).to_string(),
            )
            .expect("typewriter");

        engine
            .dispatch_action(
                doc_id,
                "add_stamp",
                &json!({ "page": 0, "nx": 0.7, "ny": 0.2, "stamp": "Approved", "author": "Tester" }).to_string(),
            )
            .expect("stamp");

        let png = engine.export_document(doc_id, "png", 0, 72).expect("export png");
        assert!(!png.is_empty());
        engine
            .add_image_signature(doc_id, 1, 0.6, 0.7, &png, "Tester")
            .expect("image sig");

        engine
            .dispatch_action(doc_id, "flatten_fill_sign", "{}")
            .expect("flatten fill sign");

        // Forms fill & reset
        let fields_val = engine.dispatch_action(doc_id, "list_form_fields", "{}").expect("list fields");
        let fields = fields_val.as_array().unwrap();
        assert!(fields.iter().any(|f| f["name"] == "FullName"));
        assert!(fields.iter().any(|f| f["name"] == "Approved"));

        engine
            .dispatch_action(
                doc_id,
                "set_field_value",
                &json!({ "name": "FullName", "kind": "text", "textValue": "Grace Hopper" }).to_string(),
            )
            .expect("set text field");
        engine
            .dispatch_action(
                doc_id,
                "set_field_value",
                &json!({ "name": "Approved", "kind": "checkbox", "boolValue": true }).to_string(),
            )
            .expect("set checkbox");

        let fields_after = engine.dispatch_action(doc_id, "list_form_fields", "{}").expect("fields after");
        let arr = fields_after.as_array().unwrap();
        assert_eq!(arr.iter().find(|f| f["name"] == "FullName").unwrap()["value"], "Grace Hopper");
        assert_eq!(arr.iter().find(|f| f["name"] == "Approved").unwrap()["checked"], true);

        engine.dispatch_action(doc_id, "reset_form", "{}").expect("reset form");

        // Shapes, comments & reply, hide comments
        for kind in ["rect", "oval", "arrow", "textbox", "highlight", "strikeout"] {
            engine
                .dispatch_action(
                    doc_id,
                    "add_shape",
                    &json!({
                        "page": 0,
                        "kind": kind,
                        "rect": [0.15, 0.25, 0.45, 0.32],
                        "color": [0.8, 0.1, 0.1],
                        "widthPt": 2.0,
                        "text": "Review note",
                        "overlay": "",
                        "author": "Reviewer"
                    })
                    .to_string(),
                )
                .expect(kind);
        }
        let comments = engine.dispatch_action(doc_id, "list_all_annotations", "{}").expect("list comments");
        let first_comment = &comments.as_array().unwrap()[0];
        let c_page = first_comment["page"].as_u64().unwrap() as usize;
        let c_idx = first_comment["index"].as_u64().unwrap() as usize;
        engine
            .dispatch_action(
                doc_id,
                "update_annotation_text",
                &json!({ "page": c_page, "index": c_idx, "text": "Updated body" }).to_string(),
            )
            .expect("update comment");
        engine
            .dispatch_action(
                doc_id,
                "reply_annotation",
                &json!({ "page": c_page, "index": c_idx, "text": "LGTM", "author": "Peer" }).to_string(),
            )
            .expect("reply comment");
        engine
            .dispatch_action(doc_id, "set_hide_comments", &json!({ "hide": true }).to_string())
            .expect("hide comments");
        engine
            .dispatch_action(doc_id, "set_hide_comments", &json!({ "hide": false }).to_string())
            .expect("show comments");

        // Redaction mark & apply
        let r_sum = engine
            .dispatch_action(
                doc_id,
                "add_shape",
                &json!({
                    "page": 0,
                    "kind": "redact",
                    "rect": [0.1, 0.1, 0.3, 0.15],
                    "color": [0.0, 0.0, 0.0],
                    "widthPt": 1.0,
                    "overlay": "REDACTED"
                })
                .to_string(),
            )
            .expect("mark redact");
        assert!(r_sum["redactionCount"].as_u64().unwrap() >= 1);
        let applied = engine.dispatch_action(doc_id, "apply_redactions", "{}").expect("apply redact");
        assert_eq!(applied["redactionCount"], 0);

        // Bookmarks CRUD
        let b_added = engine
            .dispatch_action(doc_id, "add_bookmark", &json!({ "title": "Appendix", "page": 1 }).to_string())
            .expect("add bookmark");
        let last_path = b_added["outline"].as_array().unwrap().last().unwrap()["path"].clone();
        engine
            .dispatch_action(
                doc_id,
                "rename_bookmark",
                &json!({ "path": last_path, "title": "Final Section" }).to_string(),
            )
            .expect("rename bookmark");
        engine
            .dispatch_action(doc_id, "delete_bookmark", &json!({ "path": last_path }).to_string())
            .expect("delete bookmark");

        engine.close(doc_id);
    }

    #[test]
    fn digital_signing_security_export_marks_split_and_optimize_work() {
        let mut engine = PdfEngine::new();
        let sample = engine.create_sample_pdf().expect("sample");
        let summary = engine.open_bytes("sample.pdf", sample.clone(), None).expect("open");
        let doc_id = summary.doc_id;

        // Watermark & Header/Footer
        let wm = engine
            .dispatch_action(
                doc_id,
                "add_watermark",
                &json!({
                    "text": "CONFIDENTIAL",
                    "opacity": 0.35,
                    "rotation": 45.0,
                    "fontSize": 0.0,
                    "behind": false,
                    "color": [0.7, 0.1, 0.1],
                    "replace": true
                })
                .to_string(),
            )
            .expect("watermark");
        assert_eq!(wm["hasWatermark"], true);
        engine
            .dispatch_action(doc_id, "remove_marks", &json!({ "kind": "watermark" }).to_string())
            .expect("remove watermark");

        let hf = engine
            .dispatch_action(
                doc_id,
                "add_header_footer",
                &json!({
                    "text": ["MobileCraft", "", "", "", "Page <<1 of n>>", ""],
                    "fontSize": 9.0,
                    "startNumber": 1,
                    "replace": true
                })
                .to_string(),
            )
            .expect("header footer");
        assert_eq!(hf["hasHeaderFooter"], true);

        // Organizer extras + Split + Optimize + Exports
        let dup = engine
            .dispatch_action(doc_id, "duplicate_pages", &json!({ "pages": [0] }).to_string())
            .expect("duplicate");
        assert_eq!(dup["pageCount"], 3);
        engine
            .dispatch_action(doc_id, "reverse_pages", &json!({ "pages": [0, 1, 2] }).to_string())
            .expect("reverse");
        let ins = engine
            .insert_pages_from_pdf(doc_id, "extra.pdf".into(), sample, 0)
            .expect("insert pages from pdf");
        assert_eq!(ins.page_count, 5);

        let parts = engine.split_pdf(doc_id, 2).expect("split");
        assert_eq!(parts.len(), 3);
        let optimized = engine.optimize_pdf(doc_id).expect("optimize");
        assert!(optimized.starts_with(b"%PDF-"));

        for fmt in ["docx", "html", "rtf", "md", "txt", "png", "jpeg"] {
            let exported = engine.export_document(doc_id, fmt, 0, 72).expect(fmt);
            assert!(!exported.is_empty(), "{fmt} empty");
        }

        // Self-signed PKCS#12 creation & cryptographic PDF signing
        let p12 = engine
            .create_self_signed_digital_id("Alice Example", "MobileCraft", "alice@example.com", "TestPass123!")
            .expect("create p12");
        let wrong_pw = engine.sign_with_pkcs12(
            doc_id,
            &p12,
            "WrongPassword",
            DigitalSignCmdJson {
                field: Some("ApproverSignature".into()),
                ..Default::default()
            },
            None,
        );
        assert_eq!(wrong_pw.unwrap_err().code, "WRONG_PASSWORD");

        let signed_sum = engine
            .sign_with_pkcs12(
                doc_id,
                &p12,
                "TestPass123!",
                DigitalSignCmdJson {
                    field: Some("ApproverSignature".into()),
                    reason: Some("Approved".into()),
                    location: Some("Taipei".into()),
                    drawn_strokes: vec![vec![[0.1, 0.7], [0.5, 0.3], [0.9, 0.6]]],
                    ..Default::default()
                },
                None,
            )
            .expect("sign pdf");
        assert!(signed_sum.is_signed);

        let sigs = engine.dispatch_action(doc_id, "list_signatures", "{}").expect("list sigs");
        assert!(sigs.as_array().unwrap().iter().any(|s| s["signed"] == true));

        let signed_bytes = engine.save_bytes(doc_id).expect("save signed");
        let reopened_signed = engine.open_bytes("signed.pdf", signed_bytes, None).expect("reopen signed");
        assert!(reopened_signed.is_signed);
        engine.close(reopened_signed.doc_id);
        engine.close(doc_id);

        // Security AES-256 roundtrip on a fresh doc (protection rewrites whole doc so do after signing test)
        let fresh = engine.create_blank_pdf(1).expect("blank");
        let sec_sum = engine.open_bytes("secret.pdf", fresh, None).expect("open fresh");
        engine
            .dispatch_action(
                sec_sum.doc_id,
                "protect_document",
                &json!({
                    "openPassword": "OpenUser!1",
                    "permissionsPassword": "OwnerPerm!2",
                    "printing": "high",
                    "changes": "none",
                    "copy": true,
                    "accessibility": true
                })
                .to_string(),
            )
            .expect("protect");
        let encrypted_bytes = engine.save_bytes(sec_sum.doc_id).expect("save encrypted");
        engine.close(sec_sum.doc_id);

        let needs_pw = engine.open_bytes("secret.pdf", encrypted_bytes.clone(), None);
        assert_eq!(needs_pw.unwrap_err().code, "NEEDS_PASSWORD");

        let unlocked = engine
            .open_bytes("secret.pdf", encrypted_bytes, Some("OwnerPerm!2"))
            .expect("open with owner pw");
        let sec_info = engine.dispatch_action(unlocked.doc_id, "get_security", "{}").expect("sec info");
        assert_eq!(sec_info["encrypted"], true);
        assert!(sec_info["method"].as_str().unwrap().contains("AES"));

        engine
            .dispatch_action(unlocked.doc_id, "remove_protection", "{}")
            .expect("remove protection");
        let unprotected = engine.save_bytes(unlocked.doc_id).expect("save unprotected");
        engine.close(unlocked.doc_id);
        let reopened_plain = engine.open_bytes("plain.pdf", unprotected, None).expect("open without pw");
        assert!(!reopened_plain.encrypted);
        engine.close(reopened_plain.doc_id);
    }
}
