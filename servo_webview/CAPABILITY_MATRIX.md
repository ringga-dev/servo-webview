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
| `evaluateJavaScript`, `evaluateJavaScriptAsync`, `injectScript` | Platform string | Platform string | `format_js_value`; errors partial | Expression + `return`; errors `null` | `eval`; errors `null` | `eval`; errors `null` |
| `onShouldOverrideUrl` | Android hooks | `WKNavigationDelegate` | `request_navigation` if created + intercept | `performLoadUrl` only | `loadUrl` + `loadFile` | `loadUrl` + `loadFile` |
| In-page navigation interception | Partial | Partial | Partial | No | No | No |
| `scrollBy`, `scrollTo`, CSS px | CSS JS; no-JS native | JS; no-JS no-op | JS scroll | JS scroll | JS scroll | JS scroll |
| `setZoom`, `initialZoom`, `supportZoom`, `clampZoom` | CSS `zoom`; no-JS `setInitialScale` | `pageZoom`, pinch | `set_page_zoom` | CSS `zoom` | CSS `zoom` | CSS `zoom` |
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

Current return is `String?`; **not** unified JSON + `undefined` + `WebViewJsResult`. Android, iOS, Servo JNI, Servo prebuilt, JS + Wasm output differs; errors often `null`.

### Pending

See `develop/plan/servo-webview-full-repair-plan.md` `F01–F25`, WP + tests.

**Source note:** verify output + rendering per platform.
