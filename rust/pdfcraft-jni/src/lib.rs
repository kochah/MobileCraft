pub mod bridge;

#[cfg(target_os = "android")]
mod android_jni {
    use std::panic::{AssertUnwindSafe, catch_unwind};
    use std::sync::OnceLock;

    use jni::JNIEnv;
    use jni::objects::{JByteArray, JClass, JIntArray, JObjectArray, JString};
    use jni::sys::{jboolean, jint, jlong, JNI_TRUE};
    use serde::Serialize;

    use crate::bridge::{self, BridgeError, InkCommandJson, NoteCommandJson};

    static LOGGER_INIT: OnceLock<()> = OnceLock::new();

    fn init_logger() {
        LOGGER_INIT.get_or_init(|| {
            android_logger::init_once(
                android_logger::Config::default()
                    .with_max_level(log::LevelFilter::Info)
                    .with_tag("PdfCraftRust"),
            );
        });
    }

    #[derive(Serialize)]
    #[serde(untagged)]
    enum Envelope<T: Serialize> {
        Ok { ok: bool, data: T },
        Err { ok: bool, code: &'static str, message: String },
    }

    fn ok_json<T: Serialize>(data: T) -> String {
        serde_json::to_string(&Envelope::Ok { ok: true, data })
            .unwrap_or_else(|e| err_json(&BridgeError::internal(format!("json encode failed: {e}"))))
    }

    fn err_json(err: &BridgeError) -> String {
        serde_json::to_string(&Envelope::<()>::Err {
            ok: false,
            code: err.code,
            message: err.message.clone(),
        })
        .unwrap_or_else(|_| r#"{"ok":false,"code":"INTERNAL","message":"serialization failure"}"#.to_owned())
    }

    fn run_json<T: Serialize>(env: &mut JNIEnv, f: impl FnOnce() -> Result<T, BridgeError>) -> jni::sys::jstring {
        init_logger();
        let json = match catch_unwind(AssertUnwindSafe(f)) {
            Ok(Ok(val)) => ok_json(val),
            Ok(Err(err)) => err_json(&err),
            Err(_) => err_json(&BridgeError::internal("native panic")),
        };
        match env.new_string(json) {
            Ok(s) => s.into_raw(),
            Err(_) => std::ptr::null_mut(),
        }
    }

    fn get_opt_string(env: &mut JNIEnv, s: JString) -> Option<String> {
        if s.is_null() {
            return None;
        }
        env.get_string(&s).ok().map(|js| js.into())
    }

    fn get_string_or_empty(env: &mut JNIEnv, s: JString) -> String {
        get_opt_string(env, s).unwrap_or_default()
    }

    fn read_int_vec(env: &mut JNIEnv, arr: JIntArray) -> Result<Vec<usize>, BridgeError> {
        if arr.is_null() {
            return Ok(Vec::new());
        }
        let len = env.get_array_length(&arr).map_err(|e| BridgeError::invalid(e.to_string()))? as usize;
        let mut buf = vec![0i32; len];
        env.get_int_array_region(&arr, 0, &mut buf)
            .map_err(|e| BridgeError::invalid(e.to_string()))?;
        buf.into_iter()
            .map(|v| usize::try_from(v).map_err(|_| BridgeError::invalid("negative page index")))
            .collect()
    }

    fn read_named_blobs(
        env: &mut JNIEnv,
        names: JObjectArray,
        blobs: JObjectArray,
    ) -> Result<Vec<(String, Vec<u8>)>, BridgeError> {
        let count = env.get_array_length(&names).map_err(|e| BridgeError::invalid(e.to_string()))?;
        let blob_count = env.get_array_length(&blobs).map_err(|e| BridgeError::invalid(e.to_string()))?;
        if count != blob_count {
            return Err(BridgeError::invalid("mismatched names and byte arrays"));
        }
        let mut out = Vec::with_capacity(count as usize);
        for i in 0..count {
            let name_obj = env
                .get_object_array_element(&names, i)
                .map_err(|e| BridgeError::invalid(e.to_string()))?;
            let blob_obj = env
                .get_object_array_element(&blobs, i)
                .map_err(|e| BridgeError::invalid(e.to_string()))?;
            let name = get_string_or_empty(env, JString::from(name_obj));
            let bytes = env
                .convert_byte_array(JByteArray::from(blob_obj))
                .map_err(|e| BridgeError::invalid(e.to_string()))?;
            out.push((name, bytes));
        }
        Ok(out)
    }

    fn to_java_bytes<'a>(env: &mut JNIEnv<'a>, bytes: &[u8]) -> jni::sys::jbyteArray {
        match env.byte_array_from_slice(bytes) {
            Ok(arr) => arr.into_raw(),
            Err(_) => std::ptr::null_mut(),
        }
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeOpenBytes<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        name: JString<'local>,
        bytes: JByteArray<'local>,
        password: JString<'local>,
    ) -> jni::sys::jstring {
        let name = get_string_or_empty(&mut env, name);
        let pw = get_opt_string(&mut env, password);
        let raw = env.convert_byte_array(&bytes);
        run_json(&mut env, || {
            let data = raw.map_err(|e| BridgeError::invalid(e.to_string()))?;
            bridge::with_engine(|eng| eng.open_bytes(&name, data, pw.as_deref()))
        })
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeClose(
        _env: JNIEnv,
        _class: JClass,
        doc_id: jlong,
    ) {
        let _ = catch_unwind(AssertUnwindSafe(|| {
            let _ = bridge::with_engine(|eng| {
                eng.close(doc_id);
                Ok(())
            });
        }));
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeRenderPage<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        doc_id: jlong,
        page: jint,
        max_w: jint,
        max_h: jint,
        preview: jboolean,
    ) -> jni::sys::jbyteArray {
        init_logger();
        let res = catch_unwind(AssertUnwindSafe(|| {
            let p = usize::try_from(page).map_err(|_| BridgeError::invalid("negative page"))?;
            let mw = u32::try_from(max_w.max(32)).unwrap_or(1080);
            let mh = u32::try_from(max_h.max(32)).unwrap_or(1920);
            bridge::with_engine(|eng| eng.render_page(doc_id, p, mw, mh, preview == JNI_TRUE))
        }));
        match res {
            Ok(Ok(bmp)) => {
                let mut packed = Vec::with_capacity(8 + bmp.rgba.len());
                packed.extend_from_slice(&bmp.width.to_le_bytes());
                packed.extend_from_slice(&bmp.height.to_le_bytes());
                packed.extend_from_slice(&bmp.rgba);
                to_java_bytes(&mut env, &packed)
            }
            _ => std::ptr::null_mut(),
        }
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeExtractPageText<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        doc_id: jlong,
        page: jint,
    ) -> jni::sys::jstring {
        run_json(&mut env, || {
            let p = usize::try_from(page).map_err(|_| BridgeError::invalid("negative page"))?;
            bridge::with_engine(|eng| eng.extract_page_text(doc_id, p))
        })
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeSearchText<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        doc_id: jlong,
        query: JString<'local>,
        case_sensitive: jboolean,
        max_hits: jint,
    ) -> jni::sys::jstring {
        let q = get_string_or_empty(&mut env, query);
        run_json(&mut env, || {
            let cap = usize::try_from(max_hits.max(1)).unwrap_or(200);
            bridge::with_engine(|eng| eng.search_text(doc_id, &q, case_sensitive == JNI_TRUE, cap))
        })
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeAddInk<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        doc_id: jlong,
        payload_json: JString<'local>,
    ) -> jni::sys::jstring {
        let raw = get_string_or_empty(&mut env, payload_json);
        run_json(&mut env, || {
            let cmd: InkCommandJson = serde_json::from_str(&raw).map_err(|e| BridgeError::invalid(e.to_string()))?;
            bridge::with_engine(|eng| eng.add_ink_annotation(doc_id, cmd))
        })
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeAddNote<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        doc_id: jlong,
        payload_json: JString<'local>,
    ) -> jni::sys::jstring {
        let raw = get_string_or_empty(&mut env, payload_json);
        run_json(&mut env, || {
            let cmd: NoteCommandJson = serde_json::from_str(&raw).map_err(|e| BridgeError::invalid(e.to_string()))?;
            bridge::with_engine(|eng| eng.add_sticky_note(doc_id, cmd))
        })
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeListAnnotations<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        doc_id: jlong,
        page: jint,
    ) -> jni::sys::jstring {
        run_json(&mut env, || {
            let p = usize::try_from(page).map_err(|_| BridgeError::invalid("negative page"))?;
            bridge::with_engine(|eng| eng.list_annotations(doc_id, p))
        })
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeDeleteAnnotation<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        doc_id: jlong,
        page: jint,
        index: jint,
    ) -> jni::sys::jstring {
        run_json(&mut env, || {
            let p = usize::try_from(page).map_err(|_| BridgeError::invalid("negative page"))?;
            let idx = usize::try_from(index).map_err(|_| BridgeError::invalid("negative index"))?;
            bridge::with_engine(|eng| eng.delete_annotation(doc_id, p, idx))
        })
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeRotatePages<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        doc_id: jlong,
        pages: JIntArray<'local>,
        degrees: jint,
    ) -> jni::sys::jstring {
        let parsed_pages = read_int_vec(&mut env, pages);
        run_json(&mut env, || {
            let p = parsed_pages?;
            bridge::with_engine(|eng| eng.rotate_pages(doc_id, p, i64::from(degrees)))
        })
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeDeletePages<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        doc_id: jlong,
        pages: JIntArray<'local>,
    ) -> jni::sys::jstring {
        let parsed_pages = read_int_vec(&mut env, pages);
        run_json(&mut env, || {
            let p = parsed_pages?;
            bridge::with_engine(|eng| eng.delete_pages(doc_id, p))
        })
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeMovePage<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        doc_id: jlong,
        from: jint,
        to: jint,
    ) -> jni::sys::jstring {
        run_json(&mut env, || {
            let f = usize::try_from(from).map_err(|_| BridgeError::invalid("negative page"))?;
            let t = usize::try_from(to).map_err(|_| BridgeError::invalid("negative target"))?;
            bridge::with_engine(|eng| eng.move_page(doc_id, f, t))
        })
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeInsertBlankPage<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        doc_id: jlong,
        at: jint,
    ) -> jni::sys::jstring {
        run_json(&mut env, || {
            let pos = usize::try_from(at).map_err(|_| BridgeError::invalid("negative position"))?;
            bridge::with_engine(|eng| eng.insert_blank_page(doc_id, pos))
        })
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeSetDarkReading<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        doc_id: jlong,
        enabled: jboolean,
    ) -> jni::sys::jstring {
        run_json(&mut env, || {
            bridge::with_engine(|eng| eng.set_dark_reading(doc_id, enabled == JNI_TRUE))
        })
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeUndo<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        doc_id: jlong,
    ) -> jni::sys::jstring {
        run_json(&mut env, || bridge::with_engine(|eng| eng.undo(doc_id)))
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeRedo<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        doc_id: jlong,
    ) -> jni::sys::jstring {
        run_json(&mut env, || bridge::with_engine(|eng| eng.redo(doc_id)))
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeSaveBytes<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        doc_id: jlong,
    ) -> jni::sys::jbyteArray {
        init_logger();
        match catch_unwind(AssertUnwindSafe(|| bridge::with_engine(|eng| eng.save_bytes(doc_id)))) {
            Ok(Ok(bytes)) => to_java_bytes(&mut env, &bytes),
            _ => std::ptr::null_mut(),
        }
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeExtractPages<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        doc_id: jlong,
        pages: JIntArray<'local>,
    ) -> jni::sys::jbyteArray {
        init_logger();
        let parsed = read_int_vec(&mut env, pages);
        match catch_unwind(AssertUnwindSafe(|| {
            let p = parsed?;
            bridge::with_engine(|eng| eng.extract_pages(doc_id, p))
        })) {
            Ok(Ok(bytes)) => to_java_bytes(&mut env, &bytes),
            _ => std::ptr::null_mut(),
        }
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeGetDocSummary<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        doc_id: jlong,
    ) -> jni::sys::jstring {
        run_json(&mut env, || bridge::with_engine(|eng| eng.summary_for(doc_id)))
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeCreateSamplePdf<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
    ) -> jni::sys::jbyteArray {
        init_logger();
        match catch_unwind(AssertUnwindSafe(|| bridge::with_engine(|eng| eng.create_sample_pdf()))) {
            Ok(Ok(bytes)) => to_java_bytes(&mut env, &bytes),
            _ => std::ptr::null_mut(),
        }
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeCreateBlankPdf<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        pages: jint,
    ) -> jni::sys::jbyteArray {
        init_logger();
        match catch_unwind(AssertUnwindSafe(|| {
            let count = usize::try_from(pages.max(1)).unwrap_or(1);
            bridge::with_engine(|eng| eng.create_blank_pdf(count))
        })) {
            Ok(Ok(bytes)) => to_java_bytes(&mut env, &bytes),
            _ => std::ptr::null_mut(),
        }
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeCreateFromImages<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        names: JObjectArray<'local>,
        blobs: JObjectArray<'local>,
    ) -> jni::sys::jbyteArray {
        init_logger();
        let inputs = read_named_blobs(&mut env, names, blobs);
        match catch_unwind(AssertUnwindSafe(|| {
            let imgs = inputs?;
            bridge::with_engine(|eng| eng.create_from_images(imgs))
        })) {
            Ok(Ok(bytes)) => to_java_bytes(&mut env, &bytes),
            _ => std::ptr::null_mut(),
        }
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_mobilecraft_pdfcraft_engine_NativePdfEngine_nativeCombinePdfs<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        names: JObjectArray<'local>,
        blobs: JObjectArray<'local>,
    ) -> jni::sys::jbyteArray {
        init_logger();
        let inputs = read_named_blobs(&mut env, names, blobs);
        match catch_unwind(AssertUnwindSafe(|| {
            let docs = inputs?;
            bridge::with_engine(|eng| eng.combine_pdfs(docs))
        })) {
            Ok(Ok(bytes)) => to_java_bytes(&mut env, &bytes),
            _ => std::ptr::null_mut(),
        }
    }
}
