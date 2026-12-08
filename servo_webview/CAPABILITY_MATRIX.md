# ServoWebView Capability Matrix

**Accuracy baseline:** current source + verified tranche. **Partial** means implemented conditionally or incompletely; **No** means no verified implementation. “Compile” is not runtime verification.

| Feature | Android | iOS | Servo JNI | Servo prebuilt | JS | WasmJS |
|---|---|---|---|---|---|---|
| Inline rendering | OS `WebView` | `WKWebView` | Canvas + Servo | Canvas + screenshots | `<iframe>` | `<iframe>` basic |
| URL + HTML + file | URL + HTML + `file://` | URL + HTML + `file://` | Conditional | Conditional | Conditional | Conditional |
| Content recreate + rewire | Partial | Partial | Full `state` recreate | Full `state` recreate | `state` recreate | `state` recreate |
| `mimeType`, `encoding`, `baseUrl`, `additionalHttpHeaders` | Partial | Partial | Partial | Partial | Partial | Partial |
| `javaScriptEnabled` | Yes | Yes | Injection + evaluation only | Injection + evaluation only | `sandbox` when false | `sandbox` when false |
| Scripts + console | Console + scripts; rendering native | Console + scripts; rendering native | Console + scripts; rendering native | Console + scripts; screenshots | Conditional same-origin | Conditional same-origin |
| `window.servoWebView` | `__servoWebViewNative` shim | `webkit.messageHandlers` shim | `MESSAGE_BRIDGE_PREFIX` shim | `M:` shim | `__servoWebViewMsg` shim | `__servoWebViewMsg` shim |
| Message `origin`, `source`, `sandbox` | Source handled Android side; not app-level filtering | Page→app source not filtered in Kotlin handler | Browser-origin | Browser-origin | `source`; `origin` partial; `sandbox` | `source`; `origin` partial; `sandbox` |
| `AT_DOCUMENT_START` | `WebViewCompat`, fallback | `WKUserScript`, injectionTime | No | No verified | Generated `loadHtml`; `loadUrl` no | Generated `loadHtml`; `loadUrl` no |
| `AT_DOCUMENT_END` | `onPageFinished` + native | `WKUserScript` | Servo loaded scripts | Post-load | `load` | `load` |
| `evaluateJavaScript`, `evaluateJavaScriptAsync`, `injectScript` | Canonical (JSON decoded) | Canonical (JSON for collections) | Canonical via `format_js_value`; errors reported | Canonical; errors `null` | Canonical (`JSON.stringify`); errors `null` | Canonical (`JSON.stringify`); errors `null` |
| `onShouldOverrideUrl` | Android hooks | `WKNavigationDelegate` | `request_navigation` if created + intercept | `performLoadUrl` only | `loadUrl` + `loadFile` | `loadUrl` + `loadFile` |
| Downloads (`onDownloadStart`) | `DownloadListener` callback | Attachment response cancelled + callback | Not interceptable | Not interceptable | Not interceptable | Not interceptable |
| File chooser (`<input type=file>`) | System picker via ActivityResultRegistry | Unsupported | Unsupported | Browser-native | Browser-native |
| In-page navigation interception | Partial | Partial | Partial | No | No | No |
| `scrollBy`, `scrollTo`, CSS px | CSS JS; no-JS native | JS; no-JS no-op | JS scroll | JS scroll | JS scroll | JS scroll |
| `setZoom`, `initialZoom`, `supportZoom`, `clampZoom` | CSS `zoom`; no-JS `setInitialScale` | `pageZoom`, pinch | `set_page_zoom` | CSS `zoom` | Transform-scaled iframe (layout-viewport zoom, reflow like pinch) | Transform-scaled iframe (layout-viewport zoom, reflow like pinch) |
| `domStorageEnabled`, `allowFileAccess`, `allowUniversalAccessFromFileUrls`, `userAgent`, `backgroundColorArgb`, `mediaPlaybackRequiresUserGesture`, `initialZoom`, `supportZoom`, `userScripts`, `enableMessageBridge`, `javaScriptEnabled` | Partial | Partial | Partial | Partial | Partial | Partial |
| `stopLoading`, `reload`, `goBack`, `goForward`, `canGoBack`, `canGoForward`, `currentUrl`, `pageTitle`, `progress`, `lastError`, `clearError` | Partial | Partial | Partial | Partial | Partial | Partial |
| Disposal | `removeJavascriptInterface`, `destroy`, `stopLoading` | `removeScriptMessageHandlerForName`, `stopLoading` | `nativeDestroyEngine`, `clearCallbacks`, `detach` | `shutdown`, process kill, session delete | listeners + iframe removal | listeners + iframe removal |

## Precise splits

### Content + settings

- **Android:** `mimeType`, `encoding`, `baseUrl`, `additionalHttpHeaders`, `javaScriptEnabled`, `domStorageEnabled`, `allowFileAccess`, `allowUniversalAccessFromFileUrls`, `mediaPlaybackRequiresUserGesture`.
- **iOS:** UTF-8 `loadHTMLString`, `baseURL`, `additionalHttpHeaders`, `javaScriptEnabled`; `mimeType`, `encoding`, `domStorageEnabled`, `allowUniversalAccessFromFileUrls`, full `allowFileAccess`.
- **Servo:** `mimeType`, `encoding`, `baseUrl`, `additionalHttpHeaders`, `javaScriptEnabled`.
- **JS + Wasm:** `mimeType`, `encoding`, `additionalHttpHeaders`, cross-origin.
- `mimeType`, `encoding`, `baseUrl`.

### Scripts

- `ScriptInjectionTime`, `injectionTime`, `AT_DOCUMENT_START`, `AT_DOCUMENT_END`, `WebViewUserScript`.
- Android + iOS + JS/Wasm + Servo document-start partial.

### Console + errors

- Console `debug`, `log`, `info`, `warn`, `error`, `renderArgs`, `safeToString`, `stringifyArg`, `orig`.
- Console `undefined`, `null`, `BigInt`, `Symbol`, `function`, `cyclic`, multiline + per argument.
- `WebViewError`, `lastError`, `clearError`, `loadingState`, `Stopped`, `Complete`, `Started`, `HeadParsed`.

### `evaluateJavaScript`

Return is `String?` with one canonical contract on every backend: JS string → contents, number/boolean → plain text, object/array → JSON text, JS `null`/`undefined` → Kotlin `null`. Errors and disposed-view evaluations also complete with `null` (iOS and Servo JNI additionally record them in `lastError`); errors are therefore still indistinguishable from a legitimate `null` result by return value alone — check `lastError` where available.

### Pending

See `develop/plan/servo-webview-full-repair-plan.md` `F01–F25`, WP + tests.

### Native loading (JVM)

- Libraries are loaded only from the explicit `servo.native.path`/`SERVO_NATIVE_PATH` override, the packaged jar resource, `System.loadLibrary`, the per-user cache (`~/.servo_webview/native/`), or the auto-download fallback. The working directory is deliberately **not** searched.
- Auto-downloaded libraries are verified by platform file magic (`MZ`/`ELF`/Mach-O) and non-empty size before caching/`System.load`. Disable with `servo.auto.download=false` where policy requires pinned, pre-provisioned binaries.
- Prebuilt `servoshell` is located via `servo.bin.path`/`SERVO_BIN_PATH` or `~/.servo_webview/prebuilt/<platform>/` only.

### Bridge + files (hardening)

- iOS: bridge messages are accepted from the main frame only; `loadFile` grants read access to the single file, not its parent directory; in-page `file://` navigation is blocked when `allowFileAccess=false`.
- Android: `allowFileAccess=false` gates `loadFile` and `file://` `loadUrl`; SSL errors are cancelled (never proceeded), HTTP main-frame errors and renderer termination surface via `lastError` instead of a stuck blank page.
- JS/Wasm: the message-bridge shim is injected best-effort after `load` for same-origin documents (cross-origin pages cannot be bridged from an iframe host).
- Android bridge now prefers `WebViewCompat.addWebMessageListener` (main-frame messages only, same policy as iOS) with the legacy `addJavascriptInterface` bridge only as an older-WebView fallback; document-start `ScriptHandler`s are retained and removed on release, and a renderer-process death recreates the native view.
- Popups/JS dialogs are not presented by the library on any backend. Android rejects new-window requests and reports them via `onConsoleMessage` (WARN) and opens the system picker for file choosers; iOS rejects new-window requests and dismisses JS dialogs (alert/confirm/prompt) with completion handlers, reporting both via console WARN; JVM/JS/Wasm leave them to platform defaults (browsers handle iframe file inputs natively).
- `WebViewSettings.bridgeAllowedOrigins` restricts bridge callers where an origin is exposed (Android WebMessageListener rules, iOS main-frame request origin, JS/Wasm `MessageEvent.origin`); unenforceable on JVM and the legacy Android fallback.

**Source note:** verify output + rendering per platform.
