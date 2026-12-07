use std::cell::Cell;
use std::path::Path;
use std::rc::Rc;
use std::sync::mpsc::{Receiver, Sender};
use std::sync::{Arc, Once};
use std::thread::JoinHandle;
use std::time::Duration;

use dpi::PhysicalSize;
use euclid::Scale;
use servo::{
    DeviceIntRect, DevicePoint, InputEvent, JSValue, Key, KeyState, KeyboardEvent, MouseButton,
    MouseButtonAction, MouseButtonEvent, MouseMoveEvent, NamedKey, Preferences, RenderingContext,
    Servo, ServoBuilder, SoftwareRenderingContext, UserContentManager, UserScript, WebViewBuilder,
    WheelDelta, WheelEvent, WheelMode,
};
use url::Url;

use crate::bridge::{
    BridgeDelegate, BridgeEventLoopWaker, JvmCallbackBridge, MESSAGE_BRIDGE_PREFIX, WakeSignal,
};

static CRYPTO_INIT: Once = Once::new();

const MIN_ZOOM: f32 = 0.25;
const MAX_ZOOM: f32 = 5.0;

pub const SERVO_BRIDGE_USER_SCRIPT: &str = concat!(
    "(function(){if(!window.servoWebView){window.servoWebView={postMessage:function(m){",
    "var payload=typeof m==='string'?m:JSON.stringify(m);",
    "console.debug('__SERVO_WEBVIEW_MSG__:'+payload);",
    "}};}})();"
);

pub struct EngineConfig {
    pub width: u32,
    pub height: u32,
    pub scale_factor: f32,
    pub initial_url: Option<String>,
    pub user_agent: Option<String>,
    pub initial_zoom: f32,
    pub enable_message_bridge: bool,
    pub intercept_navigation: bool,
    pub initial_scripts: Vec<String>,
}

pub enum EngineCommand {
    LoadUrl(String),
    LoadHtml {
        html: String,
        base_url: Option<String>,
        mime_type: String,
    },
    LoadFile(String),
    Reload,
    GoBack,
    GoForward,
    Resize { width: u32, height: u32, scale_factor: f32 },
    SetZoom(f32),
    AddUserScript(String),
    EvaluateJavaScript { script: String, request_id: i64 },
    MouseMove { x: f32, y: f32 },
    MouseButton { button: i32, pressed: bool, x: f32, y: f32 },
    Wheel { delta_x: f32, delta_y: f32, x: f32, y: f32 },
    Key { key_code: i32, unicode_char: i32, pressed: bool },
    Shutdown,
}

pub struct EngineHandle {
    sender: Sender<EngineCommand>,
    wake_signal: Arc<WakeSignal>,
    pub thread: Option<JoinHandle<()>>,
}

impl EngineHandle {
    pub fn new(
        sender: Sender<EngineCommand>,
        wake_signal: Arc<WakeSignal>,
        thread: JoinHandle<()>,
    ) -> Self {
        Self {
            sender,
            wake_signal,
            thread: Some(thread),
        }
    }

    pub fn send(&self, cmd: EngineCommand) {
        if self.sender.send(cmd).is_ok() {
            self.wake_signal.wake();
        }
    }
}

fn is_tag_name_byte(byte: u8) -> bool {
    byte.is_ascii_alphanumeric() || matches!(byte, b'-' | b'_' | b':')
}

fn contains_tag(lower_html: &str, tag_name: &str) -> bool {
    let needle = format!("<{tag_name}");
    let bytes = lower_html.as_bytes();
    let mut search_from = 0usize;
    while let Some(relative_pos) = lower_html[search_from..].find(&needle) {
        let pos = search_from + relative_pos;
        let after_name = pos + needle.len();
        let boundary_ok = bytes
            .get(after_name)
            .is_none_or(|byte| !is_tag_name_byte(*byte));
        if boundary_ok {
            return true;
        }
        search_from = after_name;
    }
    false
}

/// Return the byte offset immediately after `>` for an opening tag.
/// This is intentionally a lightweight insertion-point scanner, not an HTML parser.
fn find_opening_tag_end(lower_html: &str, tag_name: &str) -> Option<usize> {
    let needle = format!("<{tag_name}");
    let bytes = lower_html.as_bytes();
    let mut search_from = 0usize;
    while let Some(relative_pos) = lower_html[search_from..].find(&needle) {
        let pos = search_from + relative_pos;
        let after_name = pos + needle.len();
        let boundary_ok = bytes
            .get(after_name)
            .is_some_and(|byte| byte.is_ascii_whitespace() || *byte == b'>');
        if boundary_ok {
            let close_relative = lower_html[after_name..].find('>')?;
            return Some(after_name + close_relative + 1);
        }
        search_from = after_name;
    }
    None
}

fn inject_base_url_into_html(html: &str, base_url: Option<&str>, mime_type: &str) -> String {
    let Some(raw_base) = base_url.map(str::trim).filter(|s| !s.is_empty()) else {
        return html.to_string();
    };
    if !mime_type.to_ascii_lowercase().contains("html") {
        return html.to_string();
    }
    let lower = html.to_ascii_lowercase();
    if contains_tag(&lower, "base") {
        return html.to_string();
    }
    let escaped_base = raw_base
        .replace('&', "&amp;")
        .replace('"', "&quot;")
        .replace('<', "&lt;")
        .replace('>', "&gt;");
    let base_tag = format!("<base href=\"{escaped_base}\">");
    if let Some(insert_at) = find_opening_tag_end(&lower, "head") {
        let mut out = String::with_capacity(html.len() + base_tag.len());
        out.push_str(&html[..insert_at]);
        out.push_str(&base_tag);
        out.push_str(&html[insert_at..]);
        out
    } else {
        format!("{base_tag}{html}")
    }
}

fn encode_html_data_url(html: &str, base_url: Option<&str>, mime_type: &str) -> Option<Url> {
    let safe_mime = if mime_type.trim().is_empty() {
        "text/html"
    } else {
        mime_type.trim()
    };
    let prepared_html = inject_base_url_into_html(html, base_url, safe_mime);
    let mut encoded = format!("data:{safe_mime};charset=utf-8,");
    encoded.reserve(prepared_html.len() * 2);
    for byte in prepared_html.as_bytes() {
        match byte {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                encoded.push(*byte as char);
            }
            _ => {
                const HEX: &[u8; 16] = b"0123456789ABCDEF";
                encoded.push('%');
                encoded.push(HEX[(byte >> 4) as usize] as char);
                encoded.push(HEX[(byte & 0x0F) as usize] as char);
            }
        }
    }
    Url::parse(&encoded).ok()
}

fn parse_file_url(path_or_uri: &str) -> Option<Url> {
    let trimmed = path_or_uri.trim();
    if trimmed.starts_with("file://") {
        Url::parse(trimmed).ok()
    } else {
        Url::from_file_path(Path::new(trimmed)).ok()
    }
}

fn json_string(value: &str) -> String {
    let mut out = String::with_capacity(value.len() + 2);
    out.push('"');
    for ch in value.chars() {
        match ch {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            '\u{0008}' => out.push_str("\\b"),
            '\u{000C}' => out.push_str("\\f"),
            c if (c as u32) < 0x20 => {
                out.push_str(&format!("\\u{:04x}", c as u32));
            }
            c => out.push(c),
        }
    }
    out.push('"');
    out
}

/// Serialize Servo `JSValue` as JSON-compatible output where possible.
/// `Undefined` is handled separately by the caller so it can remain distinct from JSON `null`.
fn format_js_value(value: JSValue) -> String {
    match value {
        JSValue::Undefined | JSValue::Null => "null".to_string(),
        JSValue::Boolean(b) => b.to_string(),
        JSValue::Number(n) if n.is_finite() => n.to_string(),
        JSValue::Number(_) => "null".to_string(),
        JSValue::String(s) => json_string(&s),
        JSValue::Array(items) => {
            let items = items
                .into_iter()
                .map(format_js_value)
                .collect::<Vec<_>>()
                .join(",");
            format!("[{items}]")
        }
        JSValue::Object(map) => {
            let entries = map
                .into_iter()
                .map(|(k, v)| format!("{}:{}", json_string(&k), format_js_value(v)))
                .collect::<Vec<_>>()
                .join(",");
            format!("{{{entries}}}")
        }
        // DOM references are not JSON cloneable. Do not invent a custom object representation.
        JSValue::Element(_) | JSValue::ShadowRoot(_) | JSValue::Frame(_) | JSValue::Window(_) => {
            "null".to_string()
        }
    }
}

fn map_key(key_code: i32, unicode_char: i32) -> Option<Key> {
    match key_code {
        8 => Some(Key::Named(NamedKey::Backspace)),
        9 => Some(Key::Named(NamedKey::Tab)),
        10 | 13 => Some(Key::Named(NamedKey::Enter)),
        27 => Some(Key::Named(NamedKey::Escape)),
        37 => Some(Key::Named(NamedKey::ArrowLeft)),
        38 => Some(Key::Named(NamedKey::ArrowUp)),
        39 => Some(Key::Named(NamedKey::ArrowRight)),
        40 => Some(Key::Named(NamedKey::ArrowDown)),
        127 => Some(Key::Named(NamedKey::Delete)),
        _ => char::from_u32(unicode_char as u32)
            .filter(|c| !c.is_control())
            .map(|c| Key::Character(c.to_string())),
    }
}

fn load_navigation_command(webview: &servo::WebView, bridge: &JvmCallbackBridge, cmd: EngineCommand) {
    match cmd {
        EngineCommand::LoadUrl(url) => {
            if let Ok(parsed) = Url::parse(&url) {
                webview.load(parsed);
            } else {
                bridge.notify_error(&format!("Invalid URL: {url}"));
            }
        }
        EngineCommand::LoadHtml {
            html,
            base_url,
            mime_type,
        } => {
            if let Some(data_url) = encode_html_data_url(&html, base_url.as_deref(), &mime_type) {
                webview.load(data_url);
            } else {
                bridge.notify_error("Failed to encode HTML content as data URL");
            }
        }
        EngineCommand::LoadFile(path) => {
            if let Some(file_url) = parse_file_url(&path) {
                webview.load(file_url);
            } else {
                bridge.notify_error(&format!("Invalid local file path: {path}"));
            }
        }
        _ => {}
    }
}

pub fn run_engine_loop(
    config: EngineConfig,
    bridge: Arc<JvmCallbackBridge>,
    wake_signal: Arc<WakeSignal>,
    receiver: Receiver<EngineCommand>,
) {
    CRYPTO_INIT.call_once(|| {
        let _ = rustls::crypto::aws_lc_rs::default_provider().install_default();
    });

    let _ = MESSAGE_BRIDGE_PREFIX;

    let rendering_context = match SoftwareRenderingContext::new(PhysicalSize::new(
        config.width.max(1),
        config.height.max(1),
    )) {
        Ok(ctx) => Rc::new(ctx),
        Err(err) => {
            bridge.notify_error(&format!(
                "Failed to initialize Servo SoftwareRenderingContext: {err:?}"
            ));
            return;
        }
    };

    if let Err(err) = rendering_context.make_current() {
        bridge.notify_error(&format!(
            "Failed to make Servo rendering context current: {err:?}"
        ));
        return;
    }

    let mut preferences = Preferences::default();
    if let Some(ua) = config.user_agent {
        preferences.user_agent = ua;
    }

    let servo: Servo = ServoBuilder::default()
        .preferences(preferences)
        .event_loop_waker(Box::new(BridgeEventLoopWaker(wake_signal.clone())))
        .build();

    let user_content_manager = Rc::new(UserContentManager::new(&servo));
    if config.enable_message_bridge {
        user_content_manager.add_script(Rc::new(UserScript::from(SERVO_BRIDGE_USER_SCRIPT)));
    }
    for script in config.initial_scripts {
        user_content_manager.add_script(Rc::new(UserScript::from(script)));
    }

    let delegate = Rc::new(BridgeDelegate {
        bridge: bridge.clone(),
        frame_dirty: Cell::new(false),
        animating: Cell::new(false),
        initial_ready: Cell::new(false),
        intercept_navigation: config.intercept_navigation,
        enable_message_bridge: config.enable_message_bridge,
    });

    let parsed_initial = config
        .initial_url
        .as_deref()
        .and_then(|u| Url::parse(u).ok())
        .unwrap_or_else(|| Url::parse("about:blank").expect("valid about:blank"));

    let webview = WebViewBuilder::new(&servo, rendering_context.clone())
        .url(parsed_initial)
        .hidpi_scale_factor(Scale::new(config.scale_factor.max(0.5)))
        .user_content_manager(user_content_manager.clone())
        .delegate(delegate.clone())
        .build();
    webview.show();

    if (config.initial_zoom - 1.0).abs() > f32::EPSILON {
        webview.set_page_zoom(config.initial_zoom.clamp(MIN_ZOOM, MAX_ZOOM));
    }

    let mut deferred_nav: Option<EngineCommand> = None;

    'engine: loop {
        if delegate.initial_ready.get() {
            if let Some(nav) = deferred_nav.take() {
                load_navigation_command(&webview, &bridge, nav);
            }
        }

        let mut latest_mouse_move: Option<(f32, f32)> = None;
        let mut pending_resize: Option<(u32, u32, f32)> = None;
        let mut pending_wheel: Option<(f32, f32, f32, f32)> = None;
        let mut had_activity = false;

        while let Ok(cmd) = receiver.try_recv() {
            had_activity = true;
            match cmd {
                nav @ (EngineCommand::LoadUrl(_)
                | EngineCommand::LoadHtml { .. }
                | EngineCommand::LoadFile(_)) => {
                    if !delegate.initial_ready.get() {
                        deferred_nav = Some(nav);
                    } else {
                        load_navigation_command(&webview, &bridge, nav);
                    }
                }
                EngineCommand::Reload => webview.reload(),
                EngineCommand::GoBack => {
                    if webview.can_go_back() {
                        webview.go_back(1);
                    }
                }
                EngineCommand::GoForward => {
                    if webview.can_go_forward() {
                        webview.go_forward(1);
                    }
                }
                EngineCommand::Resize {
                    width,
                    height,
                    scale_factor,
                } => {
                    pending_resize = Some((width, height, scale_factor));
                }
                EngineCommand::SetZoom(zoom) => {
                    webview.set_page_zoom(zoom.clamp(MIN_ZOOM, MAX_ZOOM));
                }
                EngineCommand::AddUserScript(script) => {
                    user_content_manager.add_script(Rc::new(UserScript::from(script)));
                }
                EngineCommand::EvaluateJavaScript { script, request_id } => {
                    let cb_bridge = bridge.clone();
                    webview.evaluate_javascript(script, move |result| match result {
                        Ok(JSValue::Undefined) => {
                            cb_bridge.notify_js_result(request_id, None, None)
                        }
                        Ok(value) => cb_bridge.notify_js_result(
                            request_id,
                            Some(&format_js_value(value)),
                            None,
                        ),
                        Err(err) => cb_bridge.notify_js_result(
                            request_id,
                            None,
                            Some(&format!("{err:?}")),
                        ),
                    });
                }
                EngineCommand::MouseMove { x, y } => {
                    latest_mouse_move = Some((x, y));
                }
                EngineCommand::MouseButton {
                    button,
                    pressed,
                    x,
                    y,
                } => {
                    latest_mouse_move = None;
                    let btn = match button {
                        1 => MouseButton::Secondary,
                        2 => MouseButton::Auxiliary,
                        _ => MouseButton::Primary,
                    };
                    let action = if pressed {
                        MouseButtonAction::Down
                    } else {
                        MouseButtonAction::Up
                    };
                    webview.notify_input_event(InputEvent::MouseMove(MouseMoveEvent::new(
                        DevicePoint::new(x, y).into(),
                    )));
                    webview.notify_input_event(InputEvent::MouseButton(MouseButtonEvent::new(
                        action,
                        btn,
                        DevicePoint::new(x, y).into(),
                    )));
                }
                EngineCommand::Wheel {
                    delta_x,
                    delta_y,
                    x,
                    y,
                } => {
                    pending_wheel = match pending_wheel {
                        Some((acc_x, acc_y, _, _)) => Some((acc_x + delta_x, acc_y + delta_y, x, y)),
                        None => Some((delta_x, delta_y, x, y)),
                    };
                }
                EngineCommand::Key {
                    key_code,
                    unicode_char,
                    pressed,
                } => {
                    if let Some(key) = map_key(key_code, unicode_char) {
                        let state = if pressed {
                            KeyState::Down
                        } else {
                            KeyState::Up
                        };
                        webview.notify_input_event(InputEvent::Keyboard(
                            KeyboardEvent::from_state_and_key(state, key),
                        ));
                    }
                }
                EngineCommand::Shutdown => break 'engine,
            }
        }

        if let Some((rw, rh, rscale)) = pending_resize {
            webview.set_hidpi_scale_factor(Scale::new(rscale.max(0.5)));
            webview.resize(PhysicalSize::new(rw.max(1), rh.max(1)));
        }

        if let Some((mx, my)) = latest_mouse_move {
            webview.notify_input_event(InputEvent::MouseMove(MouseMoveEvent::new(
                DevicePoint::new(mx, my).into(),
            )));
        }

        if let Some((dx, dy, wx, wy)) = pending_wheel {
            webview.notify_input_event(InputEvent::Wheel(WheelEvent::new(
                WheelDelta {
                    x: dx as f64,
                    y: dy as f64,
                    z: 0.0,
                    mode: WheelMode::DeltaPixel,
                },
                DevicePoint::new(wx, wy).into(),
            )));
        }

        servo.spin_event_loop();

        if delegate.frame_dirty.replace(false) {
            let size = rendering_context.size2d();
            let rect = DeviceIntRect::from_size(size.to_i32());
            if let Some(image) = rendering_context.read_to_image(rect) {
                let (w, h) = image.dimensions();
                bridge.notify_frame(image.as_raw(), w, h);
            }
        }

        let wait = if delegate.animating.get() || had_activity {
            Duration::from_millis(8)
        } else {
            Duration::from_millis(50)
        };
        wake_signal.wait_timeout(wait);
    }

    drop(webview);
    drop(user_content_manager);
    drop(servo);
}
