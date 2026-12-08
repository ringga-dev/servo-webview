# Changelog

All notable changes. ServoWebView uses Semantic Versioning where practical + Mozilla Public License Version 2.0.

**Baseline:** `v0.1.0`. **Release:** `v0.1.2`.

## [Unreleased]

## [0.1.2] - 2026-12-08

### Changed

- Redesigned the multiplatform sample apps (`shared`, `desktopApp`, and `webApp`) with the "Precision Engine Lab" design system: custom Light/Dark theme toggle (`ServoSampleTheme`), geometric vector icons, searchable & categorized home catalog, collapsible API info bar, browser-chrome address bar with integrated progress indicator, dark terminal log viewer, and matching styled HTML demo pages.

- Canonical `evaluateJavaScript` result contract on all backends: strings return their contents, numbers/booleans plain text, objects/arrays JSON text, JS `null`/`undefined` → Kotlin `null`. Android results are JSON-decoded; iOS collections are JSON-serialized; JS/Wasm use `JSON.stringify` instead of `String(value)`.
- `WebViewSettings` KDoc documents per-platform support/limitations and the message-bridge trust model instead of silently accepting unsupported options.
- JVM native/prebuilt loading no longer searches the working directory: explicit `servo.native.path`/`SERVO_NATIVE_PATH` / `servo.bin.path`/`SERVO_BIN_PATH`, packaged jar resource, `System.loadLibrary`, per-user cache (`~/.servo_webview/native|prebuilt/`), or the verified auto-download fallback. Downloaded libraries must pass a platform file-magic integrity check before caching/`System.load`.
- JVM JNI library loading now runs on a background dispatcher (starting banner meanwhile) instead of blocking composition.

### Fixed

- `clampZoom()` normalizes `NaN` to `1.0f` instead of propagating a poisoned zoom.
- `WebViewNavigator`: commands issued after the view was disposed are discarded instead of replayed onto the next view; pending `evaluateJavaScript`/`evaluateJavaScriptAsync` complete with `null` on detach instead of hanging.
- Android: decode JSON JS results; gate `loadFile`/`file://` loads on `allowFileAccess`; blank URL/file guards; programmatic-navigation interception pre-checks; throwing interceptors fail closed; SSL errors cancelled, HTTP main-frame errors and `onRenderProcessGone` reported via `lastError` (renderer death no longer risks killing the host process); `initialZoom` applied before first load when JS is disabled; update block applies all settings; pending JS callbacks drained on release.
- iOS: bridge messages accepted from the main frame only; `loadFile` read access narrowed to the single file; in-page `file://` blocked when `allowFileAccess=false`; evaluation errors recorded in `lastError`; collection results JSON-serialized; `webContentProcessDidTerminate` reported; `supportZoom=false` resets `pageZoom`; pending JS callbacks drained on release.
- JVM (JNI): native calls serialized against destroy (no use-after-free), pending JS callbacks drained with `null` on shutdown, evaluation errors recorded in `lastError`, reload re-issued by content type, blank URL/file guards, user-script dedupe, interceptor exceptions fail closed.
- JVM (prebuilt): controller is single-use per effect so it can restart after `shutdown()`; JSON result extraction scans balanced structures instead of stripping a trailing brace; back/forward metadata no longer truncates the forward stack; history retention bounded; session-delete moved off the disposing thread; user-script dedupe.
- JS/Wasm: bridge shim injected best-effort after `load` for same-origin `loadUrl` documents; JS tracks `currentUrl` after in-page navigation and resets document-start tracking per document; per-script error isolation on load; reload reports loading state and handles `srcdoc` reload; reused iframes clear stale CSS zoom when `supportZoom=false`; blank URL/file guards; user-script dedupe; Wasm honors `backgroundColorArgb` and injects document-start user scripts into `srcdoc`; `onCreated` no longer fires for a missing iframe.
- User scripts are deduped by `(source, injectionTime)` on every backend (`addUserScript` of a script already in `userScripts` no longer runs it twice).
- Publishing to Maven Central without a signing key now fails fast with an actionable message instead of producing an unsigned bundle.
- Android bridge migrated to `WebViewCompat.addWebMessageListener` where supported (main-frame-only enforcement with an origin reported by the platform; legacy `addJavascriptInterface` retained only as fallback for older WebViews), document-start `ScriptHandler`s are retained and removed on release, renderer-process death now recreates the native view, and popup/file-chooser requests are rejected explicitly via console WARN instead of silently doing nothing.
- JVM JNI engine no longer recreates itself when the host `onShouldOverrideUrl` callback toggles null↔non-null (navigation interception is always enabled natively and decided by the callback); prebuilt backend drains bridge/console queues before each navigation so outgoing-document messages are not lost.
- Web (JS/Wasm) zoom now emulates Chrome page/pinch zoom: the iframe layout box is shrunk by `1/zoom` and scaled back up with a transform, so the inner layout viewport changes and content reflows, instead of the CSS `zoom` property merely magnifying the rendering (and overflowing its container).

### Added

- `onDownloadStart` callback + `WebViewDownloadStart` (URL, user-agent, content-disposition, MIME type, length, file name): Android `DownloadListener` and iOS attachment-response interception hand downloads to the host app instead of losing them; never fires on JVM/JS/Wasm (documented).
- Android file chooser: `<input type=file>` now opens the system document picker via the host Activity's `ActivityResultRegistry` (single/multiple honoured, pending callbacks completed on unregister/dispose) instead of being cancelled.
- `WebViewSettings.bridgeAllowedOrigins`: origin allowlist for message-bridge callers (`"*"`, exact origins, host wildcards), enforced in the Android `WebMessageListener` rules, the iOS main-frame request origin check, and JS/Wasm `MessageEvent.origin` filtering; unenforceable on JVM/legacy Android fallback (documented).
- Typed JS evaluation helpers on `WebViewNavigator`: `evaluateJavaScriptAsString/AsInt/AsLong/AsDouble/AsBoolean` over the canonical result contract.
- iOS `loadHtml` honours non-UTF-8 `encoding` and non-HTML `mimeType` via a base64 `data:` URL (relative base-URL resolution unavailable on that path).
- iOS `WKUIDelegate`: popup-window requests rejected and JavaScript alert/confirm/prompt dialogs dismissed with proper completion handlers, both reported via console WARN. File choosers remain unsupported on iOS/JVM (JS/Wasm use native browser pickers inside the iframe).

### Known limitations (unchanged in this tranche)

- Android bridge prefers `WebViewCompat.addWebMessageListener` (main-frame only) but falls back to `addJavascriptInterface` on WebViews without the feature, and JS/Wasm iframe bridges cannot authenticate cross-origin callers; validate payloads and only enable the bridge for trusted content (see `WebViewSettings` KDoc). Popups, file choosers, and JS dialogs are not presented on any backend (Android reports rejections via console WARN).
- JVM Servo engine does not enforce `javaScriptEnabled=false`, `domStorageEnabled`, or `allowFileAccess` inside the page; iOS has no verified DOM-storage disable switch. Documented per-option in `WebViewSettings`.
- `additionalHttpHeaders` remains unsupported on JVM and JS/Wasm backends. 

## [0.1.1] - 2026-12-07

### Added

- WasmJS `<iframe>` rendering + basic `loadUrl`, `loadHtml`, `loadFile`, reload + stop + history + scroll + zoom + lifecycle.
- WasmJS + JS conditional `evaluateJavaScript`, `window.servoWebView`, console + navigation checks + user scripts.
- Android `AT_DOCUMENT_START`, `AT_DOCUMENT_END`, `WebViewCompat`, `DOCUMENT_START_SCRIPT`, `addUserScript`.
- Android `androidx.webkit`, `1.15.0`.
- iOS rendering + lifecycle improvements.

### Fixed

- Shared `normalizeFilePathToUri`, `injectBaseUrlIntoHtml`.
- `clearError`, `lastError`, `loadingState`, `isLoading`.
- `supportZoom`, `initialZoom`, `clampZoom`, `setZoom`.
- `evaluateJavaScriptAsync`, `invokeOnCancellation`, `pendingActions`.
- Android `key(state,navigator)`, controller + `runtimeScripts` rewire + content reload.
- Android `dispatchToAndroidMain`, `Looper`, `Handler`.
- Android `scrollBy`, `scrollTo`, `setZoom`, `onPageFinished`, no double scaling + no-JS `setInitialScale`.
- iOS `key(state,navigator)`, controller + `navigationDelegate` + `WKUserContentController` + `WKScriptMessageHandler`.
- iOS `pageZoom`, `pinchGestureRecognizer`, `supportZoom`, `initialZoom`.
- iOS console `renderArgs`, `safeToString`, `stringifyArg`, `orig`, `undefined`, `null`, `BigInt`, `Symbol`, `function`, `cyclic`, multiline.
- iOS `mediaTypesRequiringUserActionForPlayback`, `WKAudiovisualMediaTypeAll`, `WKAudiovisualMediaTypeNone`, `allowsInlineMediaPlayback`.
- iOS `allowFileAccess`, `file://`, `loadFile`, `URLByDeletingLastPathComponent`.
- iOS `dispatchToIosMain`, `NSThread`, `dispatch_async`.
- Servo `format_js_value`, `json_string`, `Undefined`, `Null`, `Number`, `Boolean`, `String`, `Array`, `Object`.
- Servo `inject_base_url`, `<head>`, `<head ...>`, `<head\n...>`, `<base>`, `<basefont>`.
- Servo `currentUrl`, `data:`, `baseUrl`, `onLoadStatusChanged`, `Stopped`, `Complete`, `Started`, `HeadParsed`, `lastError`, `Finished`, `Error`.
- Servo `MESSAGE_BRIDGE_PREFIX`, `__SERVO_WEBVIEW_MSG__`, `enable_message_bridge`.
- Servo prebuilt `evaluateJavaScript`, `executeEvaluation`, `eval`, `return`, expression + body.
- Servo prebuilt `M:`, `C:`, `encodeURIComponent`, `URLDecoder`, `renderArgs`, multiline.
- Servo prebuilt reload `Finished` only on successful refresh.
- JS + Wasm `source`, `origin`, `"null"`, `sandbox`, `error`.
- CI `Cargo.lock`, `Cargo.toml`, `native/src/**`, `matrix.target`.

### Known limitations

See `develop/plan/servo-webview-full-repair-plan.md`. `F01–F25` remains `Partial`. No claim that all findings + real Android + iOS + native + browser + packaging verification is complete.

### License + docs

- Root `LICENSE`, `NOTICE`, `THIRD_PARTY_NOTICES`.
- `CONTRIBUTING`, `CODE_OF_CONDUCT`, `SECURITY`, `CHANGELOG`.
- `README`, `servo_webview/README`, `servo_webview/CAPABILITY_MATRIX`.
- Correct package + prebuilt + JitPack + WasmJS + rendering + license docs.
- Rendering + disposal + concurrency verification tracked separately.

### Migration from `0.1.0`

No breaking Kotlin API rename. Review rendering + output + native + web changes. `evaluateJavaScript` remains `String?`, not unified JSON. Native runtime rebuild + matching artifacts required.

## [0.1.0]

- Baseline `v0.1.0`.
