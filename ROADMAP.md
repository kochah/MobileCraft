# MobileCraft Roadmap

All releases strictly follow semantic versioning (`0.x.y-alpha.z` / `0.x.y-beta.z` prior to `1.0.0`).

## Phase 1 — MobileCraft PDF (`0.2.0-alpha.1`, Active)
- Pure-Rust `pdfcraft-engine` via `pdfcraft-jni` (`arm64-v8a`, `x86_64`, 16 KB page aligned)
- Touch-first Jetpack Compose reader (continuous scroll, pinch-to-zoom, double-tap zoom, night reading, clickable links, password prompt)
- **Fill & Sign**: handwritten signature pad, typed script signatures, image signatures, quick marks (`✓`, `✕`, `●`, `─`), typewriter text, standard/dynamic stamps, flatten Fill & Sign
- **Digital Signatures**: self-signed PKCS#12 (`.p12`) generator, `.p12`/`.pfx` import, cryptographic PDF signing (`ETSI.CAdES.detached`), signature panel & verification status
- **Interactive Forms**: fill text, checkbox, radio, combo, list fields, reset & flatten forms
- **Annotations & Redaction**: highlight, freehand ink, sticky notes, text box, shapes (rect, oval, line, arrow), strikeout, underline, threaded comment replies, hide comments, permanent redaction & sanitize
- **Organizer & Creation**: rotate, blank page, insert PDF, duplicate, reverse, reorder, extract, split PDF (ZIP), combine PDFs, images to PDF
- **Security, Marks, Export & Print**: AES-256 open/permissions protection & owner unlock, watermarks, headers & footers, reduce file size, editable bookmarks, OCG layers, export (`.docx`, `.pptx`, `.html`, `.rtf`, `.md`, `.txt`, `.png`, `.jpg`), Android Print

## Phase 2 — Office Productivity Suite (Planned)
- **WordCraft**: Rich document reader & mobile editor (`upstream/wordcraft`)
- **GridCraft**: Spreadsheet viewer & touch formula/cell inspector (`upstream/gridcraft`)
- **DeckCraft**: Presentation viewer & presenter mode (`upstream/deckcraft`)

## Phase 3 — Creative & Tablet Suite (Planned)
- **PhotoCraft**: Non-destructive raster editing with S Pen / stylus pressure (`upstream/photocraft`)
- **VectorCraft**: Vector canvas & SVG/PDF illustration (`upstream/vectorcraft`)
- **LoopCraft**: Beat maker & mobile audio loop workbench (`upstream/loopcraft`)

## Desktop-Only (Excluded from MobileCraft)
- **LightCraft**: Lightroom-class desktop RAW photo cataloging and library management application — intentionally excluded as unsuitable for mobile phone workflows.
