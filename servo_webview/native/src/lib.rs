mod bridge;
mod engine;

use std::sync::mpsc;
use std::sync::Arc;
use std::thread;

use jni::JNIEnv;
use jni::objects::{JClass, JObject, JObjectArray, JString};
use jni::sys::{jboolean, jfloat, jint, jlong, JNI_TRUE};

use crate::bridge::{JvmCallbackBridge, WakeSignal};
use crate::engine::{EngineCommand, EngineConfig, EngineHandle, run_engine_loop};

fn jstring_to_option(env: &mut JNIEnv, s: JString) -> Option<String> {
    if s.is_null() {
        return None;
    }
    env.get_string(&s).ok().map(|js| js.into())
}

fn jobject_array_to_strings(env: &mut JNIEnv, array: JObjectArray) -> Vec<String> {
    if array.is_null() {
        return Vec::new();
    }
    let len = env.get_array_length(&array).unwrap_or(0);
    let mut out = Vec::with_capacity(len.max(0) as usize);
    for idx in 0..len {
        if let Ok(elem) = env.get_object_array_element(&array, idx) {
            if !elem.is_null() {
                if let Some(s) = jstring_to_option(env, JString::from(elem)) {
                    out.push(s);
                }
            }
        }
    }
    out
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_ngga_ring_servo_1webview_webview_ServoNativeBridge_nativeCreateEngine(
    mut env: JNIEnv,
    _class: JClass,
    width: jint,
    height: jint,
    scale_factor: jfloat,
    initial_url: JString,
    user_agent: JString,
    initial_zoom: jfloat,
    enable_message_bridge: jboolean,
    intercept_navigation: jboolean,
    initial_scripts: JObjectArray,
    callback: JObject,
) -> jlong {
    let Ok(jvm) = env.get_java_vm() else {
        return 0;
    };
    let Ok(global_callback) = env.new_global_ref(callback) else {
        return 0;
    };

    let config = EngineConfig {
        width: width.max(1) as u32,
        height: height.max(1) as u32,
        scale_factor,
        initial_url: jstring_to_option(&mut env, initial_url),
        user_agent: jstring_to_option(&mut env, user_agent),
        initial_zoom,
        enable_message_bridge: enable_message_bridge == JNI_TRUE,
        intercept_navigation: intercept_navigation == JNI_TRUE,
        initial_scripts: jobject_array_to_strings(&mut env, initial_scripts),
    };

    let bridge = Arc::new(JvmCallbackBridge::new(jvm, global_callback));
    let wake_signal = Arc::new(WakeSignal::new());
    let (sender, receiver) = mpsc::channel();

    let thread_wake = wake_signal.clone();
    let handle = thread::Builder::new()
        .name("servo-engine".to_string())
        .spawn(move || {
            run_engine_loop(config, bridge, thread_wake, receiver);
        });

    match handle {
        Ok(join_handle) => Box::into_raw(Box::new(EngineHandle::new(
            sender,
            wake_signal,
            join_handle,
        ))) as jlong,
        Err(_) => 0,
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_ngga_ring_servo_1webview_webview_ServoNativeBridge_nativeDestroyEngine(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle == 0 {
        return;
    }
    let mut engine = unsafe { Box::from_raw(handle as *mut EngineHandle) };
    engine.send(EngineCommand::Shutdown);
    if let Some(thread) = engine.thread.take() {
        let _ = thread.join();
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_ngga_ring_servo_1webview_webview_ServoNativeBridge_nativeLoadUrl(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    url: JString,
) {
    if handle == 0 {
        return;
    }
    let engine = unsafe { &*(handle as *const EngineHandle) };
    if let Some(url_str) = jstring_to_option(&mut env, url) {
        engine.send(EngineCommand::LoadUrl(url_str));
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_ngga_ring_servo_1webview_webview_ServoNativeBridge_nativeLoadHtml(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    html: JString,
    base_url: JString,
    mime_type: JString,
) {
    if handle == 0 {
        return;
    }
    let engine = unsafe { &*(handle as *const EngineHandle) };
    if let Some(html_str) = jstring_to_option(&mut env, html) {
        let base = jstring_to_option(&mut env, base_url);
        let mime = jstring_to_option(&mut env, mime_type).unwrap_or_else(|| "text/html".to_string());
        engine.send(EngineCommand::LoadHtml {
            html: html_str,
            base_url: base,
            mime_type: mime,
        });
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_ngga_ring_servo_1webview_webview_ServoNativeBridge_nativeLoadFile(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    file_path: JString,
) {
    if handle == 0 {
        return;
    }
    let engine = unsafe { &*(handle as *const EngineHandle) };
    if let Some(path_str) = jstring_to_option(&mut env, file_path) {
        engine.send(EngineCommand::LoadFile(path_str));
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_ngga_ring_servo_1webview_webview_ServoNativeBridge_nativeReload(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle != 0 {
        let engine = unsafe { &*(handle as *const EngineHandle) };
        engine.send(EngineCommand::Reload);
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_ngga_ring_servo_1webview_webview_ServoNativeBridge_nativeGoBack(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle != 0 {
        let engine = unsafe { &*(handle as *const EngineHandle) };
        engine.send(EngineCommand::GoBack);
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_ngga_ring_servo_1webview_webview_ServoNativeBridge_nativeGoForward(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle != 0 {
        let engine = unsafe { &*(handle as *const EngineHandle) };
        engine.send(EngineCommand::GoForward);
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_ngga_ring_servo_1webview_webview_ServoNativeBridge_nativeResize(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    width: jint,
    height: jint,
    scale_factor: jfloat,
) {
    if handle != 0 {
        let engine = unsafe { &*(handle as *const EngineHandle) };
        engine.send(EngineCommand::Resize {
            width: width.max(1) as u32,
            height: height.max(1) as u32,
            scale_factor,
        });
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_ngga_ring_servo_1webview_webview_ServoNativeBridge_nativeSetZoom(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    zoom: jfloat,
) {
    if handle != 0 {
        let engine = unsafe { &*(handle as *const EngineHandle) };
        engine.send(EngineCommand::SetZoom(zoom));
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_ngga_ring_servo_1webview_webview_ServoNativeBridge_nativeAddUserScript(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    script: JString,
) {
    if handle == 0 {
        return;
    }
    let engine = unsafe { &*(handle as *const EngineHandle) };
    if let Some(script_str) = jstring_to_option(&mut env, script) {
        engine.send(EngineCommand::AddUserScript(script_str));
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_ngga_ring_servo_1webview_webview_ServoNativeBridge_nativeEvaluateJavaScript(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    script: JString,
    request_id: jlong,
) {
    if handle == 0 {
        return;
    }
    let engine = unsafe { &*(handle as *const EngineHandle) };
    if let Some(script_str) = jstring_to_option(&mut env, script) {
        engine.send(EngineCommand::EvaluateJavaScript {
            script: script_str,
            request_id,
        });
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_ngga_ring_servo_1webview_webview_ServoNativeBridge_nativeSendMouseMove(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    x: jfloat,
    y: jfloat,
) {
    if handle != 0 {
        let engine = unsafe { &*(handle as *const EngineHandle) };
        engine.send(EngineCommand::MouseMove { x, y });
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_ngga_ring_servo_1webview_webview_ServoNativeBridge_nativeSendMouseButton(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    button: jint,
    pressed: jboolean,
    x: jfloat,
    y: jfloat,
) {
    if handle != 0 {
        let engine = unsafe { &*(handle as *const EngineHandle) };
        engine.send(EngineCommand::MouseButton {
            button,
            pressed: pressed == JNI_TRUE,
            x,
            y,
        });
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_ngga_ring_servo_1webview_webview_ServoNativeBridge_nativeSendWheel(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    delta_x: jfloat,
    delta_y: jfloat,
    x: jfloat,
    y: jfloat,
) {
    if handle != 0 {
        let engine = unsafe { &*(handle as *const EngineHandle) };
        engine.send(EngineCommand::Wheel {
            delta_x,
            delta_y,
            x,
            y,
        });
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_ngga_ring_servo_1webview_webview_ServoNativeBridge_nativeSendKey(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    key_code: jint,
    unicode_char: jint,
    pressed: jboolean,
) {
    if handle != 0 {
        let engine = unsafe { &*(handle as *const EngineHandle) };
        engine.send(EngineCommand::Key {
            key_code,
            unicode_char,
            pressed: pressed == JNI_TRUE,
        });
    }
}
