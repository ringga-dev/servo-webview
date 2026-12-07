use std::cell::Cell;
use std::sync::{Arc, Condvar, Mutex};
use std::time::Duration;

use jni::JavaVM;
use jni::objects::{GlobalRef, JByteArray, JObject, JValue};
use jni::sys::{jint, jlong};
use servo::{ConsoleLogLevel, EventLoopWaker, LoadStatus, NavigationRequest, WebView, WebViewDelegate};
use url::Url;

pub const MESSAGE_BRIDGE_PREFIX: &str = "__SERVO_WEBVIEW_MSG__:";

pub struct WakeSignal {
    lock: Mutex<bool>,
    cvar: Condvar,
}

impl WakeSignal {
    pub fn new() -> Self {
        Self {
            lock: Mutex::new(false),
            cvar: Condvar::new(),
        }
    }

    pub fn wake(&self) {
        if let Ok(mut pending) = self.lock.lock() {
            *pending = true;
            self.cvar.notify_all();
        }
    }

    pub fn wait_timeout(&self, timeout: Duration) {
        if let Ok(mut pending) = self.lock.lock() {
            if !*pending {
                let (guard, _) = self
                    .cvar
                    .wait_timeout(pending, timeout)
                    .unwrap_or_else(|e| e.into_inner());
                pending = guard;
            }
            *pending = false;
        }
    }
}

#[derive(Clone)]
pub struct BridgeEventLoopWaker(pub Arc<WakeSignal>);

impl EventLoopWaker for BridgeEventLoopWaker {
    fn clone_box(&self) -> Box<dyn EventLoopWaker> {
        Box::new(self.clone())
    }

    fn wake(&self) {
        self.0.wake();
    }
}

pub struct JvmCallbackBridge {
    jvm: JavaVM,
    callback: GlobalRef,
}

impl JvmCallbackBridge {
    pub fn new(jvm: JavaVM, callback: GlobalRef) -> Self {
        Self { jvm, callback }
    }

    pub fn notify_frame(&self, rgba: &[u8], width: u32, height: u32) {
        if rgba.is_empty() {
            return;
        }
        let Ok(mut env) = self.jvm.attach_current_thread() else {
            return;
        };
        let needed = rgba.len() as jint;
        let Ok(arr_val) = env.call_method(
            self.callback.as_obj(),
            "acquireFrameArray",
            "(I)[B",
            &[JValue::Int(needed)],
        ) else {
            return;
        };
        let Ok(arr_obj) = arr_val.l() else {
            return;
        };
        if arr_obj.is_null() {
            return;
        }
        let jbytes = JByteArray::from(arr_obj);
        // SAFETY: `i8` and `u8` have identical size and alignment; JNI expects `jbyte` (`i8`).
        let byte_slice =
            unsafe { std::slice::from_raw_parts(rgba.as_ptr() as *const i8, rgba.len()) };
        if env.set_byte_array_region(&jbytes, 0, byte_slice).is_ok() {
            let _ = env.call_method(
                self.callback.as_obj(),
                "onFrameReady",
                "(II)V",
                &[JValue::Int(width as jint), JValue::Int(height as jint)],
            );
        }
    }

    pub fn notify_url_changed(&self, url: &str) {
        if let Ok(mut env) = self.jvm.attach_current_thread() {
            if let Ok(jurl) = env.new_string(url) {
                let _ = env.call_method(
                    self.callback.as_obj(),
                    "onUrlChanged",
                    "(Ljava/lang/String;)V",
                    &[JValue::Object(&jurl)],
                );
            }
        }
    }

    pub fn notify_title_changed(&self, title: Option<&str>) {
        if let Ok(mut env) = self.jvm.attach_current_thread() {
            match title {
                Some(t) => {
                    if let Ok(jtitle) = env.new_string(t) {
                        let _ = env.call_method(
                            self.callback.as_obj(),
                            "onTitleChanged",
                            "(Ljava/lang/String;)V",
                            &[JValue::Object(&jtitle)],
                        );
                    }
                }
                None => {
                    let null_obj = JObject::null();
                    let _ = env.call_method(
                        self.callback.as_obj(),
                        "onTitleChanged",
                        "(Ljava/lang/String;)V",
                        &[JValue::Object(&null_obj)],
                    );
                }
            }
        }
    }

    pub fn notify_load_status(&self, status: i32, can_go_back: bool, can_go_forward: bool) {
        if let Ok(mut env) = self.jvm.attach_current_thread() {
            let _ = env.call_method(
                self.callback.as_obj(),
                "onLoadStatusChanged",
                "(IZZ)V",
                &[
                    JValue::Int(status as jint),
                    JValue::Bool(if can_go_back { 1 } else { 0 }),
                    JValue::Bool(if can_go_forward { 1 } else { 0 }),
                ],
            );
        }
    }

    pub fn notify_js_result(&self, request_id: i64, result: Option<&str>, error: Option<&str>) {
        if let Ok(mut env) = self.jvm.attach_current_thread() {
            let jres = result.and_then(|s| env.new_string(s).ok());
            let jerr = error.and_then(|s| env.new_string(s).ok());
            let null_obj = JObject::null();
            let res_arg = jres.as_ref().map(|s| s.as_ref()).unwrap_or(&null_obj);
            let err_arg = jerr.as_ref().map(|s| s.as_ref()).unwrap_or(&null_obj);
            let _ = env.call_method(
                self.callback.as_obj(),
                "onJavaScriptResult",
                "(JLjava/lang/String;Ljava/lang/String;)V",
                &[
                    JValue::Long(request_id as jlong),
                    JValue::Object(res_arg),
                    JValue::Object(err_arg),
                ],
            );
        }
    }

    pub fn notify_message(&self, message: &str) {
        if let Ok(mut env) = self.jvm.attach_current_thread() {
            if let Ok(jmsg) = env.new_string(message) {
                let _ = env.call_method(
                    self.callback.as_obj(),
                    "onMessage",
                    "(Ljava/lang/String;)V",
                    &[JValue::Object(&jmsg)],
                );
            }
        }
    }

    pub fn notify_console_message(&self, level: i32, message: &str) {
        if let Ok(mut env) = self.jvm.attach_current_thread() {
            if let Ok(jmsg) = env.new_string(message) {
                let _ = env.call_method(
                    self.callback.as_obj(),
                    "onConsoleMessage",
                    "(ILjava/lang/String;)V",
                    &[JValue::Int(level as jint), JValue::Object(&jmsg)],
                );
            }
        }
    }

    pub fn should_override_url(&self, url: &str) -> bool {
        let Ok(mut env) = self.jvm.attach_current_thread() else {
            return false;
        };
        let Ok(jurl) = env.new_string(url) else {
            return false;
        };
        let res = env.call_method(
            self.callback.as_obj(),
            "onShouldOverrideUrl",
            "(Ljava/lang/String;)Z",
            &[JValue::Object(&jurl)],
        );
        if env.exception_check().unwrap_or(false) {
            let _ = env.exception_clear();
            return false;
        }
        res.ok()
            .and_then(|v| v.z().ok())
            .unwrap_or(false)
    }

    pub fn notify_error(&self, message: &str) {
        if let Ok(mut env) = self.jvm.attach_current_thread() {
            if let Ok(jmsg) = env.new_string(message) {
                let _ = env.call_method(
                    self.callback.as_obj(),
                    "onError",
                    "(Ljava/lang/String;)V",
                    &[JValue::Object(&jmsg)],
                );
            }
        }
    }
}

pub struct BridgeDelegate {
    pub bridge: Arc<JvmCallbackBridge>,
    pub frame_dirty: Cell<bool>,
    pub animating: Cell<bool>,
    pub initial_ready: Cell<bool>,
    pub intercept_navigation: bool,
    pub enable_message_bridge: bool,
}

impl WebViewDelegate for BridgeDelegate {
    fn notify_new_frame_ready(&self, webview: WebView) {
        webview.paint();
        self.frame_dirty.set(true);
    }

    fn notify_url_changed(&self, _webview: WebView, url: Url) {
        self.bridge.notify_url_changed(url.as_str());
    }

    fn notify_page_title_changed(&self, _webview: WebView, title: Option<String>) {
        self.bridge.notify_title_changed(title.as_deref());
    }

    fn notify_animating_changed(&self, _webview: WebView, animating: bool) {
        self.animating.set(animating);
    }

    fn notify_load_status_changed(&self, webview: WebView, status: LoadStatus) {
        if matches!(status, LoadStatus::Complete | LoadStatus::Stopped) {
            self.initial_ready.set(true);
        }
        let code = match status {
            LoadStatus::Started | LoadStatus::HeadParsed => 0,
            LoadStatus::Complete => 1,
            LoadStatus::Stopped => 2,
        };
        self.bridge
            .notify_load_status(code, webview.can_go_back(), webview.can_go_forward());
    }

    fn request_navigation(&self, _webview: WebView, navigation_request: NavigationRequest) {
        if self.intercept_navigation
            && self
                .bridge
                .should_override_url(navigation_request.url.as_str())
        {
            navigation_request.deny();
        } else {
            navigation_request.allow();
        }
    }

    fn show_console_message(&self, _webview: WebView, level: ConsoleLogLevel, message: String) {
        // Route only payloads produced when the bridge shim was injected. When disabled,
        // a page writing this prefix to console must not forge page→app messages.
        if self.enable_message_bridge {
            if let Some(payload) = message.strip_prefix(MESSAGE_BRIDGE_PREFIX) {
                self.bridge.notify_message(payload);
                return;
            }
        }
        let level_code = match level {
            ConsoleLogLevel::Log | ConsoleLogLevel::Dir | ConsoleLogLevel::Table => 0,
            ConsoleLogLevel::Debug | ConsoleLogLevel::Trace => 1,
            ConsoleLogLevel::Info => 2,
            ConsoleLogLevel::Warn => 3,
            ConsoleLogLevel::Error => 4,
        };
        self.bridge.notify_console_message(level_code, &message);
    }

    fn notify_crashed(&self, _webview: WebView, reason: String, _backtrace: Option<String>) {
        self.bridge
            .notify_error(&format!("Servo pipeline crashed: {reason}"));
    }
}
