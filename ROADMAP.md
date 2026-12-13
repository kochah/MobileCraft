# MobileCraft Roadmap

All releases strictly follow semantic versioning (`0.x.y-alpha.z` / `0.x.y-beta.z` prior to `1.0.0`).

## Phase 1 — PdfCraft (`0.1.0-alpha.1`, Active)
- Pure-Rust `pdfcraft-engine` via `pdfcraft-jni` (`arm64-v8a`, `x86_64`)
- Touch-first Jetpack Compose reader (continuous scroll, pinch-to-zoom, double-tap zoom, password prompt)
- Full-text search with normalized highlight overlays
- Document outline / bookmarks & metadata inspector
- Touch annotations: freehand highlight, freehand ink draw, sticky notes
- Page organizer: rotate, insert blank page, reorder, extract pages, delete pages
- Document creation & merging: blank PDF, images to PDF, combine PDFs
- Android Storage Access Framework (SAF) open/save/save-as, `ACTION_VIEW` / `ACTION_SEND` "Open With", Share sheet, Undo/Redo

## Phase 2 — Office Productivity Suite (Planned)
- **WordCraft**: Rich document reader & mobile editor (`upstream/wordcraft`)
- **GridCraft**: Spreadsheet viewer & touch formula/cell inspector (`upstream/gridcraft`)
- **DeckCraft**: Presentation viewer & presenter mode (`upstream/deckcraft`)

## Phase 3 — Creative & Tablet Suite (Planned)
- **PhotoCraft**: Non-destructive raster editing with S Pen / stylus pressure (`upstream/photocraft`)
- **VectorCraft**: Vector canvas & SVG/PDF illustration (`upstream/vectorcraft`)
- **LoopCraft**: Beat maker & mobile audio loop workbench (`upstream/loopcraft`)
