# Changelog

All notable changes. ServoWebView uses Semantic Versioning where practical + Mozilla Public License Version 2.0.

**Baseline:** `v0.1.0`. **Next planned patch:** `v0.1.1`. **Not yet released.**

## [Unreleased]

- `v0.1.1` release plan.
- `v0.1.1-rc.1`, final `v0.1.1`.
- `POM_VERSION=0.1.1`, tag `v0.1.1`.

## [0.1.1] - UNRELEASED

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
