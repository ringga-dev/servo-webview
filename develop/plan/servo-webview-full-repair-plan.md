# ServoWebView — Rencana Perbaikan Keseluruhan

**Status:** Implementasi bertahap sedang dijalankan. Tranche perbaikan pertama sudah diterapkan + di-test; sisa finding tetap menjadi backlog.
**Dasar:** Review lengkap `D:\Android\project\servowebview`, khususnya library `servo_webview`, app `androidApp` / `desktopApp` / `iosApp` / `webApp`, shared scaffolding, native Servo JNI, build Gradle, CI, packaging, dokumentasi, dan test.
**Build awal:** JVM test + Android host test + shared test + Android debug + JS + WasmJS compile + Servo JNI test berhasil di Windows.
**Build verifikasi tranche:** Full forced re-run Kotlin test + Android + iOS + JS + Wasm + Android debug berhasil; Servo prebuilt scratch test untuk expression + body berhasil; **native Rust belum dapat di-rebuild karena `link.exe` / MSVC tidak tersedia**.
**Tujuan:** Menyatukan semua finding menjadi rencana perbaikan bertahap, terukur, dan lintas platform.

---

## 1. Ringkasan eksekutif

Project memiliki fondasi API dan implementasi per-platform yang kuat, tetapi saat ini **klaim cross-platform lebih luas daripada perilaku aktual**. Perbaikan tidak boleh hanya menambah test; kontrak perilaku harus ditetapkan lebih dulu, lalu diterapkan konsisten di Android, iOS, JVM Servo JNI, JVM Servo prebuilt, JS, dan WasmJS.

Prioritas tertinggi:

1. Implementasi `wasmJs`, yang saat ini placeholder stub, atau koreksi semua klaim bahwa WasmJS memiliki `<iframe>`.
2. Perbaikan recreation / rewire `WebViewState`, konten, controller, dan delegate Android + iOS; perubahan `rememberWebViewState(url)` dan konten harus memuat halaman baru.
3. Satu kontrak `evaluateJavaScript`: semantic input, output, `null` / `undefined`, object / array, error, threading, cancellation; termasuk ketidaksesuaian `return` pada Servo prebuilt.
4. `javaScriptEnabled=false`, `onShouldOverrideUrl`, `enableMessageBridge`, `additionalHttpHeaders`, `mimeType`, `encoding`, `domStorageEnabled`, `supportZoom`, `initialZoom`, `allowFileAccess`, `allowUniversalAccessFromFileUrls`, `mediaPlaybackRequiresUserGesture`, `ScriptInjectionTime`, dan user scripts.
5. Perbaikan `normalizeFilePathToUri`, scrolling Android, zoom, error + `currentUrl`, `clearError`, `loadingState`, cancellation.
6. Hardening native JVM lifecycle + JNI + Servo process + screenshot rendering + loader cache.
7. Test contract shared per backend, packaging native, R8, release, dan repo hygiene; perbaikan dokumentasi agar tidak menjanjikan no-op.

Keputusan yang harus diambil sebelum coding: kontrak return value `evaluateJavaScript`, semantic expression vs function body, `onShouldOverrideUrl`, injection timing, `currentUrl`, `mimeType`, `encoding`, `baseUrl`, file access, `supportZoom`, `stopLoading`, `clearError`, serta policy `wasmJs`.

---

## 2. Lingkup, batasan, dan prinsip

### Lingkup

- Library `servo_webview` commonMain + Android + iOS + JVM + JS + WasmJS.
- `WebViewState`, `WebViewNavigator`, `WebViewContent`, `WebViewSettings`, `WebViewUserScript`, errors, loading, console, navigation, scripts, scroll, zoom, file, HTML, recreation, disposal.
- JVM Servo `ServoNativeBridge`, `ServoNativeLoader`, `ServoWebView.jvm`, `ServoProcessBackend`, native Rust `lib.rs`, `bridge.rs`, `engine.rs`, `Cargo`, native build scripts.
- JS iframe + Wasm.
- iOS `WKWebView`, Android `WebView`, `MainActivity`, iOS app shell, Compose lifecycle.
- `shared`, `androidApp`, `desktopApp`, `webApp`, `iosApp`, sample `App`.
- Build `build.gradle.kts`, `servo_webview/build.gradle.kts`, shared + app Gradle, version catalog, `gradle.properties`, Gradle wrapper, `.gitignore`, JitPack, GitHub Actions, consumer rules.
- README + KDoc + per-platform capability matrix + tests + packaging.

### Batasan awal

- Plan ini menjadi checklist; tranche implementasi perlu dilacak per finding dengan status `Done`, `Partial`, `Deferred`, `Unsupported`, `Not reproducible`.
- Perbaikan harus **incremental per backend**, tidak big-bang rewrite Servo.
- Kompilasi bukan bukti fungsionalitas; WasmJS compile yang sukses tidak berarti iframe ter-render.
- Kondisi test nyata yang pernah dijalankan di Windows: Servo JNI aktif, test JNI + prebuilt presence, build Android/JVM/JS/Wasm. iOS + Android device + browser real test belum dijalankan.
- `ServoPrebuiltController` hanya boleh dianggap terverifikasi bila test tidak early return ketika executable tidak ditemukan; test harus `skipped`, bukan passed palsu.
- Jangan menghapus prebuilt tanpa mengganti distribution; jangan memindahkan binary secara incidental.
- Jangan menganggap `onShouldOverrideUrl`, `onConsoleMessage`, `onMessage`, `evaluateJavaScript`, `injectionTime`, atau setting common yang compile sebagai berfungsi di semua engine.
- Perbaikan bug boleh mengubah perilaku yang salah; fitur baru disarankan **additive** dahulu; breaking contract diletakkan major version.

### Prinsip implementasi

- **Contract first:** tentukan semantic dan support per target sebelum edit.
- **Shared contract tests:** test yang sama per backend; skipped harus eksplisit.
- **No silent no-op:** jika field/method tidak disupport, docs + capability + error; jangan diam-diam menerima.
- **Main thread + lifecycle:** callback / native lifecycle harus punya owner + threading + disposal.
- **Security by default:** bridge source, origin, frame, enable flag, file access, JS, navigation; content untrusted dianggap tidak percaya.
- **Verifiable honesty:** laporan test hanya mencatat perintah + hasil nyata; cached/skipped dibedakan.
- **Documentation:** README + KDoc harus sesuai implementasi, bukan aspirasi.

---

## 3. Kontrak target

Kontrak berikut harus disepakati dan ditulis test sebelum implementasi. Rekomendasi di bawah adalah arah perbaikan; jika compatibility lebih penting, implementasi additive baru + deprecation, bukan silently break.

### 3.1 `evaluateJavaScript`

#### Kontrak lama yang harus dijaga

`WebViewNavigator.evaluateJavaScript` dan `evaluateJavaScriptAsync` saat ini menerima **script**, bukan kontrak return value JSON. Sebelum breaking change, pertahankan wrapper `String?` lama. **Jangan menganggap `String?` otomatis berarti JSON.** Kontrak baru harus eksplisit.

#### Kontrak rekomendasi untuk perbaikan lintas platform

- **Semantic input:** `evaluateJavaScript` berarti evaluasi **JavaScript expression**. Statement / function body ditangani `evaluateJavaScriptBody` terpisah; `injectScript` remains fire-and-forget. Bila compatibility menuntut satu method menerima expression + statement, adapter harus mencoba keduanya secara eksplisit, bukan sekadar membiarkan Servo prebuilt return `null`.
- **Semantic output untuk `evaluateJavaScript`:** hasil return `String?`, berisi **JSON serialization** value. `"null"` = JSON `null`; Kotlin `null` = no result / unsupported / `undefined`, atau `undefined` terpisah hanya di API baru.
- **Distinguish:** `undefined` vs JSON `null`, no result, unsupported, disposed, invalid script, thrown error, cancelled. Object / array / string / number / boolean di-JSON serialize; string tidak di-`.toString()` tanpa JSON. Binary / DOM node / function / circular object return error eksplisit, bukan output custom `{a: 1}` atau `[object Object]`.
- **`valueJson`, bukan `resultJson`.** API additive rekomendasi:

```kotlin
enum class WebViewJsError {
    SyntaxError,
    JavaScriptException,
    Timeout,
    Disposed,
    Unsupported,
    Cancelled,
    Network,
    Unknown,
}

data class WebViewJsResult(
    val valueJson: String?,             // JSON value; "null" untuk JSON null
    val undefined: Boolean = false,    // dikenali terpisah dari JSON null
    val error: WebViewJsError? = null,
    val errorDescription: String? = null,
    val errorStack: String? = null,
)

suspend fun WebViewNavigator.evaluateJavaScriptResultAsync(
    script: String,
): WebViewJsResult
```

  `valueJson == null`, `undefined == false`, `error == null` = no result. `valueJson == null`, `undefined == true`, `error == null` = `undefined`. `valueJson == "null"`, `undefined == false`, `error == null` = JSON `null`. `error != null` = evaluation failed. Nama final bisa disederhanakan, tetapi ketiga kasus ini harus dapat dibedakan.
- **Mapping legacy:** `evaluateJavaScriptResultAsync(script).valueJson`, atau wrapper legacy `evaluateJavaScript`, boleh return `null` untuk undefined / no result / error; `"null"` untuk JSON null. Legacy `String?` tidak boleh return `"undefined"` atau format custom.
- **Statement expression adapters:**
  - Android `evaluateJavascript`. Input expression `document.title`, `1 + 1`, `({a:1})`, `[1,2]`; output Android JSON di-normalize. Script yang perlu statement dijalankan statement mode + `return` hanya bila kontrak body mode.
  - iOS `WKWebView`. Convert `NSString`, `NSNumber`, `NSNull`, `NSArray`, `NSDictionary`, `Boolean`, dsb. ke JSON. Perhatikan `NSNumber` boolean vs number + integer vs floating + `Decimal`. `WKWebView` error diteruskan, bukan sekadar `onResult(null)`.
  - Servo JNI `format_js_value`. Ubah output `JSValue` ke JSON, bukan `{a: 1}` custom. Verifikasi variant Servo 0.8 `JSValue`; `Undefined`, `Null`, `Boolean`, `Number`, `String`, `Array`, `Object`, `Date`, `Promise`, `Function`, `Symbol`, `Other`, `Error` dimap `undefined`, `unsupported`, `error`.
  - Servo prebuilt `execute/sync`. Contoh verified pada backend saat ini: `document.title` => `null`; `return document.title;` => title; `1 + 1` => `null`; `return 1 + 1;` => `2`. Implement expression adapter. Rekomendasi expression mode `return eval(<script-json>);`, `<script-json>` adalah JS string escaped; **verify** `document.title`, expression + statement, `return`, `let`, `const`, `var`, `if`, `for`, `function`, `async`, embedded `return`, multiline, comment + trailing semicolon. Jika `return eval` tidak bisa dibedakan syntax error, pilih documented function-body mode, bukan klaim expression universal.
  - JS iframe `eval`, hasil `JSON.stringify`. Hindari `result?.toString`. `eval` exception diteruskan + `error`.
  - Wasm setelah iframe diimplementasi, shared kontrak.
- `scroll`, `zoom`, `addUserScript`, `injectScript`, `reload`, `navigation`, `onMessage`, `onConsole` tidak boleh bergantung return value `evaluateJavaScript`; test side effect + return terpisah.
- Cancellation: lihat `evaluateJavaScriptAsync`, `WebViewNavigator`, `jsCallbacks`, `pendingActions`, `requestId`, `invokeOnCancellation`.

**Acceptance shared:** `document.title`, `1 + 1`, `1 + 1;`, `return 1 + 1;`, `document.title;`, `return document.title;`, `({a:1})`, `[1,2]`, `"x"`, `true`, `false`, `1`, `1.5`, `-1`, `0`, `1e3`, `null`, `undefined`, `void 0`, assignment, statement, `let` / `const`, `if`, `for`, `function`, `async`, syntax error, thrown error, rejected Promise bila disupport, circular object, DOM node, `BigInt`, `Symbol`, `NaN`, `Infinity`, empty script, `return`, disposal, cancellation, timeout.
- `document.title` menghasilkan JSON string.
- `return document.title;` hanya syntax requirement jika **body mode**, bukan perbedaan tersembunyi.
- Output **harus** dapat di-parse `kotlinx.serialization.json.Json`, JS `JSON.parse`, atau `json.loads`.
- `undefined`, `null`, no result, error tidak boleh collapsed tanpa dokumentasi.

### 3.2 `onShouldOverrideUrl`

- Semantic return `true` = cancel navigation; `false` = allow.
- Hook berlaku minimal untuk **semua navigasi main-frame**: programmatic `loadUrl`, in-page click, form, `location`, `reload`, history, redirect, SPA navigation; bila in-page navigation disupport, tulis explicit. iframe policy diputuskan eksplisit.
- URL scheme: `http`, `https`, `data`, `file`, `about`, `javascript`, custom scheme; `data:` HTML internal tidak boleh menghalangi rendering `loadHtml`, kecuali kontrak mengatakan semua navigasi.
- `onShouldOverrideUrl` reaktif: bisa ditambah / diubah / dihapus setelah composition tanpa recreate engine. JVM `interceptNavigation` harus ikut update. `rememberUpdatedState` saja tidak cukup jika flag native hanya diset saat create.
- Callback **threading**: Android main, iOS main, JVM Servo engine thread / prebuilt worker; synchronous `Boolean`; user callback harus thread-safe; tidak pakai `SwingUtilities` untuk return value. Dokumentasikan.
- `onShouldOverrideUrl` tidak boleh diandalkan untuk mengizinkan content kalau engine-level security flag `allowFileAccess`, sandbox, JavaScript setting belum mengizinkan.
- `MissingServoBanner`, `Prebuilt`, `Jni`, dan `navigator` disposal/recreate key `navigator` + `state`.

### 3.3 `onMessage`, console, `enableMessageBridge`

- `enableMessageBridge=false` wajib menonaktifkan seluruh page→app message, tidak hanya menonaktifkan shim injection.
- Bridge `window.servoWebView.postMessage`. Payload:
  - string dikirim raw;
  - non-string `JSON.stringify` bila memang disupport;
  - `undefined`, `BigInt`, circular, function `JSON.stringify` failure di-handle; jangan `.postMessage(undefined)` ambigu.
- JS verify `event.source === iframe.contentWindow`; verify origin policy; `targetOrigin`, bukan `"*"`, kecuali srcdoc `"null"` + source check; shape `{__servoWebViewMsg,payload}`; payload type.
- `forMainFrameOnly` / all-frames diputuskan; default hanya main frame jika aman.
- Servo JNI transport dengan `MESSAGE_BRIDGE_PREFIX` harus namespaced / framed; console output user dengan `__SERVO_WEBVIEW_MSG__:` tidak boleh hijacked; jangan `split('\n')` transport tanpa escaping / JSON array. Console + message payload multiline + embedded `M:` / `C:` di test.
- Console shim menyimpan `undefined`, `null`, strings, number, object, circular, multi-arg, multiline; `JSON.stringify` failure tidak membuang semua console event; `console.debug`, `log`, `info`, `warn`, `error`.
- `onConsoleMessage` support JS + Wasm, console source, level mapping; no console event dari cross-origin kecuali injection disupport + doc.
- Bridge names `servoWebView`, `__servoWebViewNative`, `__servoMsgQueue`, `__servoConsoleQueue`, `__SERVO_WEBVIEW_MSG__`, `__servoWebViewMsg`, `servoConsole`.

### 3.4 `ScriptInjectionTime`

- `AT_DOCUMENT_START`, `AT_DOCUMENT_END`; current document behavior jika `addUserScript` saat `Finished`.
- Initial `userScripts`, `navigator.addUserScript`, reload, SPA, iframe, dispose.
- **Android document-start harus benar-benar document start**, mis. `WebViewCompat.addDocumentStartJavaScript`, bukan `onPageStarted.evaluateJavascript`. Bridge shim juga harus document-start.
- **Servo JNI** harus mem-pass injection-time ke `UserScript`, `nativeAddUserScript`, `nativeCreateEngine`, bukan source only.
- **Servo prebuilt** harus inject document-start sebelum navigation; document-end + current document.
- **JS** document-start untuk `srcdoc`; document-end; `loadUrl` sandbox + cross-origin dibedakan.
- Semantic `forMainFrameOnly`, script order, URL matching bila ditambah.
- Script yang membutuhkan `window.servoWebView`, console hook, `<base>`, `localStorage`, DOM pada document start di test.
- Script injection `javaScriptEnabled=false`, `enableMessageBridge=false`, `mimeType`, `baseUrl`, disposal.

### 3.5 Settings

| Setting | Kontrak target |
|---|---|
| `javaScriptEnabled` | Harus menonaktifkan JS halaman + injected + evaluation di semua engine. Jika tidak bisa, mark unsupported; nama `javaScriptEnabled` tidak boleh berarti hanya app bridge. |
| `domStorageEnabled` | `localStorage`, `sessionStorage`, IndexedDB scope disetiap engine; `false` mematikan DOM storage; `true` isolasi session. iOS `WKWebsiteDataStore`; Servo preference; iframe sandbox/origin; JS. Cookie policy dipisahkan jika perlu. |
| `allowFileAccess` | Kontrol read local files, sibling resources, `file://`; `false` memblokir `loadFile`, `file://`, local resource; `true` scope directory vs unrestricted diputuskan. iOS read access + `loadFileURL`; Android `allowFileAccess`; Servo `file://`; JS only `file://` policy. |
| `allowUniversalAccessFromFileUrls` | `file://` page akses `http`, `https`, `file`, custom; **jangan mengaktifkan `allowFileAccessFromFileURLs` kecuali memang diperlukan**; default false; iOS `WKWebView` policy + `loadFileURL allowingReadAccessToURL`; Servo `file://` security; JS sandbox. Separate `allowFileAccessFromFileUrls` jika API perlu. |
| `mimeType` | Type eksplisit; `text/html`, `text/plain`, `application/xhtml+xml`, `image/svg+xml`, `text/css`, dll. `mimeType` non-HTML tidak inject base/bridge. iOS `WKWebView.loadHTMLString` vs `loadFileURL`, `loadData`, `loadRequest`, Servo `encode_html_data_url`, JS `srcdoc`, Android `loadDataWithBaseURL`. |
| `encoding` | Kontrak UTF-8 minimum. Jangan hanya memberi `charset=` tanpa konversi. Android encoding, Servo content bytes, JS srcdoc, iOS. `safeEncoding`; `URLEncoder(UTF_8)` bukan otomatis `charset=ISO-8859-1`. Reject unsupported encoding. |
| `baseUrl` | Origin / relative resource / link resolution; `<base href>` injection; local `file://`, `http`, `https`, `data`, `null`. iOS baseURL + read access; Android `loadDataWithBaseURL`; Servo `injectBaseUrlIntoHtml`; JS `srcdoc`. `<base>` insertion correctness. |
| `supportZoom` | Jika false, **initial + runtime + reapply + native pinch + browser zoom** tidak mengaktifkan zoom. `setZoom` no-op. Default `effectiveZoom=1`. |
| `initialZoom` | `effectiveZoom = if(supportZoom) initialZoom.clampZoom() else 1`; per-platform mapping CSS `zoom`, Android scale, Servo `set_page_zoom`, WKWebView `pageZoom`, iframe. Preserve `state.zoom`. |
| `userAgent`, `backgroundColorArgb`, `mediaPlaybackRequiresUserGesture`, `initialZoom`, `settings.userScripts`, `initialContent`, `additionalHttpHeaders`, `mimeType`, `encoding`, `baseUrl`, `onShouldOverrideUrl`, `onConsoleMessage`, `onMessage` | Matrix per platform; no silent drop. |

### 3.6 `WebViewContent`, `currentUrl`, `loadingState`, `lastError`, `clearError`

- `rememberWebViewState`, `rememberWebViewStateWithHtml`, `rememberWebViewStateWithFile`, `navigator.loadUrl`, `navigator.loadHtml`, `navigator.loadFile`, `navigator.reload`.
- **State recreation:** perubahan instance `state`, `url`, `html`, `baseUrl`, `mimeType`, `encoding`, `filePath`, `settings`, `navigator`, `content` harus punya perilaku eksplisit. Recommended `update`, bukan hanya `DisposableEffect`.
- `currentUrl` untuk `data:` `loadHtml`, `file://`, `FILE://`, `http`, `https`, `about`, `data`, local + remote.
- **JVM JNI `currentUrl` untuk inline HTML tidak boleh menjadi full percent-encoded `data:` HTML.** Filter `data:`, simpan real `baseUrl` / `currentDocumentUrl`, pisahkan `currentUrl` vs `documentSource`.
- `currentUrl` normalization `normalizeFilePathToUri` + platform native canonical.
- `loadingState`: `Idle`, `Loading`, `Finished`, `Error`. `Stopped`, cancelled, failed, blocked, invalid URL. `onLoadStatusChanged`, `onPageStarted`, `onPageFinished`, `onReceivedError`, `didStart`, `didFinish`, `didFail`, `didFailProvisional`, `notify_load_status_changed`.
- `keepError`, `lastError`, `WebViewError(code,description,url)`, `lastError?.url`, `state.currentUrl`. Preserve `Error` sampai navigation baru. `onError`, `onConsole`, `onMessage`.
- `clearError` contract: hanya `lastError`, atau juga `loadingState=Idle/Finished`. Rekomendasi `clearError()` reset `lastError` + `loadingState=Idle`, tidak menghapus content.
- `progress`, `pageTitle`, `canGoBack`, `canGoForward`, `isLoading`, `zoom`, `engineType`, `engineName`.
- `stopLoading`: JVM currently no-op. Entah implement atau API returns `Boolean` / `Unsupported`; doc.

### 3.7 `scrollBy`, `scrollTo`, zoom, input

- `scrollBy`, `scrollTo` unit **CSS pixels**. Android implement `window.scrollBy` / `window.scrollTo`, bukan `View.scrollBy`.
- `x`, `y`; negative values; `Int`; overflow. `scrollTo` absolute; `scrollBy` relative.
- JVM JNI + prebuilt `deltaX`, `deltaY`, `scrollDelta`, `sendWheel`, `WorkerTask.Scroll`, `normalizeScrollDelta`, `toCssPoint`, CSS pixel vs physical, DPR, `scaleFactor`, `activeCssWidth`, `activeCssHeight`, Compose `PointerEventType.Scroll`, `scrollDelta`, factor, **sign direction**, `MouseButton`, `MouseMove`, `MouseButtonEvent`, `WheelEvent`, `WheelMode::DeltaPixel`, `keyCode`, `unicodeChar`, `Key`, `NamedKey`, `KeyboardEvent`, `mapKey`, `mapComposeKeyToWebDriverString`, `PointerButton`.
- Scroll test per backend + JNI + prebuilt; scrolling up/down, left/right, horizontal, vertical, trackpad, mouse wheel, page scroll, nested scroll; viewport + DPR + zoom.
- `setZoom` clamp `0.25..5`; supportZoom; initial; reapply; `state.zoom`; Android `setInitialScale`, iOS `pageZoom` / CSS `zoom`, Servo `set_page_zoom`, JS `style.zoom`, page `viewport`.
- Cross-platform rendering pixel-identical tidak dijanjikan; test semantic scroll + zoom, bukan screenshot exact.

### 3.8 File, HTML, URL

- `normalizeFilePathToUri`. Rekomendasi platform-native canonicalization.
- Trim; `\` vs `/`; Windows drive; UNC; Windows `X:`; relative resolve CWD / app directory / baseUrl; absolute; `file://`; `FILE://`; `file://localhost`; `file:///`; `file://host`; `file:///C:/`; `file://C:`; percent-encoded `%20`, `%23`, `%3F`, `%25`, `%2F`, `%5C`; spaces; unicode; `#`; `?`; `&`; `'`; `"`; `<`; `>`; `*`; `~`; `.` / `..`; symlinks; non-existing file; directory.
- `file://` scheme case-insensitive; **checks di common / iOS / Servo / JS konsisten**.
- **Percent-encode** `file://` URI bila input raw path; jangan percent-encode `%` bila sudah valid percent-encoded. Jangan double encode.
- Local file read access: root directory vs file directory vs unrestricted; sibling assets; CSS / image / script; recursive.
- HTML `injectBaseUrlIntoHtml`. Rekomendasi HTML parser.
- `<head>`; `<head lang>`, `<head class>`, `<head\n>`, `<head >`, case; `<HEAD>`; `<base>`, `<base href>`, `<base target>`, `<base>` in comment / script; existing base inside body; `<html>`; fragments; `<!doctype>`; `<title>`; relative `href`; `&`, `"`, `<`, `>`; `&quot;`, `&amp;`; `<base href="...">`.
- `mimeType.contains("html")`; `text/html`, `application/xhtml+xml`, uppercase; non-HTML.
- `encodeHtmlDataUrl`, Rust `encode_html_data_url`, `URLEncoder`, percent-encoding, `+`, `%20`, `%2B`, `%7E`, `~`, UTF-8, `charset`, `safeMime`, `safeEncoding`.
- Data URL injection base + bridge + user scripts order.
- `baseUrl` `<base>` insertion **harus sebelum resource references**, bukan setelah resource tag.
- URL parse `Url::parse`, `Url::from_file_path`, `NSURL.URLWithString`, `NSURL.fileURLWithPath`, Android `Uri`, JS `iframe.src`. Invalid URL error vs exception.

---

## 4. Inventory semua finding

Legenda: **P1** tinggi / fungsionalitas dasar; **P2** sedang / consistency + robustness; **P3** rendah / hygiene + docs. *Confirmed* berarti source test / test run; *Inspect* berarti code review; *Verify* berarti perlu konfirmasi.

| ID | Prioritas | Area | Temuan | Bukti | Perbaikan utama | Verification |
|---|---|---|---|---|---|---|
| F01 | P1 | WasmJS | **Stub**, tidak render iframe; hampir semua method no-op; callbacks diabaikan; type mengaku `WEB_IFRAME`. | `ServoWebView.wasmJs.kt`, `WebViewTypes.wasmJs`, KDoc, README | Implement shared iframe, atau explicitly unsupported + correct docs. | Render HTML / URL / file, JS, bridge, console, navigation, scrolling, zoom, disposal. |
| F02 | P1 | Android/iOS recreation | `state`, controller, delegate, runtimeScripts, content tidak rewire; changing `rememberWebViewState(url)` tidak reload; effects keyed `state` saja memisahkan dispose tanpa re-attach. | `ServoWebView.android`, `ServoWebView.ios`, `WebViewState`, `DisposableEffect`, `UIKitView`, `AndroidView` | Recreate keyed view atau full `update`, rebind state + navigator + controller + delegate, sync content. | URL, HTML, file, settings, navigator, state replacement, recomposition, disposal. |
| F03 | P1 | JavaScript flag | `javaScriptEnabled=false` tidak mematikan page JS JVM + JS; hanya app evaluation/injection. | `ServoWebView.jvm`, `ServoProcessBackend`, `native engine`, `ServoWebView.js`, `WebViewSettings` | Wire native disable + iframe + API checks; unsupported otherwise. | Page mutation / storage / network / bridge / console; `evaluateJavaScript`; content. |
| F04 | P1 | JS result contract | Perbedaan format, expression vs `return`, `undefined`, null, object, array, number, bool, error; Android JSON vs iOS toString vs Servo custom vs prebuilt. | Android, iOS, JVM, `format_js_value`, `executeSyncRaw`, `extractJsonValue`, JS | JSON contract + expression adapter + error result additive; align old API. | Shared result matrix all targets. |
| F05 | P1 | Navigation interception | Coverage differs; JS/Wasm no-op; prebuilt only `performLoadUrl`; JVM `interceptNavigation` creation-time; `data:` skip; page nav; Android/iOS differences; thread. | `ServoWebView.js`, JVM, `ServoProcessBackend`, `bridge.rs`, `engine.rs` | Define scope; implement all hooks; reactive native flag; restart/update; test schemes + redirect + iframe. | Navigation test matrix. |
| F06 | P1 | Message bridge | `enableMessageBridge=false` can still be triggered JS + JVM; JS `"*"` no source/origin; no `loadUrl` shim JS; Servo console prefix hijack; multiline transport; `forMainFrameOnly`. | JS `messageListener`, Servo `MESSAGE_BRIDGE_PREFIX`, `SERVO_BRIDGE_USER_SCRIPT`, `show_console_message`, `drainQueuedBridgeAndConsole`, iOS `WKUserScript`, Android `@JavascriptInterface`. | Check flag everywhere; verify source + origin; secure transport; console bridge only if needed; inject conditional. | `enableMessageBridge`, source, origin, forged, console collision, multiline, iframe. |
| F07 | P2 | Injection time | `ScriptInjectionTime` not JVM + JS; Android document-start insufficient; Servo prebuilt injection after load; current document; order; `forMainFrameOnly`. | `WebViewUserScript`, Android `injectScriptsFor`, iOS `WKUserScript`, Servo `UserScript`, `ServoProcessBackend`, JS `load`. | Implement actual timing; shared contract + tests. | Initial + runtime + reload + document-start + document-end. |
| F08 | P2 | Settings parity | `additionalHttpHeaders`, `mimeType`, `encoding`, `baseUrl`, `domStorage`, `allowFile*`, `supportZoom`, `initialZoom`, `mediaPlayback`, `userAgent`, `background`, `javaScriptEnabled`; fields accepted but no-op / partial. | Common `WebViewSettings`, Android, iOS, JVM, JS, Wasm. | Capability matrix; implement or reject; pass through; test. | Per setting per target. |
| F09 | P2 | Zoom | `supportZoom=false` + `initialZoom` still zoom; initial + reapply checks incomplete; platform zoom differs. | Android `onPageFinished`, iOS `didFinish`, Servo `nativeCreateEngine`, `state.zoom`. | Effective zoom gate everywhere; CSS / page zoom mapping; clamp. | `supportZoom=false`, `initialZoom=2`, `setZoom`, reapply, DPR. |
| F10 | P2 | Scrolling | Android physical pixels vs CSS pixels; JNI + prebuilt sign / factor / transform differences; input details. | `WebViewNavigator`, Android `scrollBy`, iOS JS, JVM JS, JS, Servo input. | Android JS scroll; shared CSS px; unify backend test; don't claim same feel. | Pixel / DPR / zoom + wheel + keyboard. |
| F11 | P2 | File URI | No percent encoding; relative resolution; `file://` case; `FILE://`; `file://localhost`; Windows / UNC / unicode; iOS / Servo file differences. | `normalizeFilePathToUri`, Android `loadFile`, iOS `loadFile`, Servo `parse_file_url`, JS `loadFile`. | Platform URI canonicalization; test matrix; read access. | Spaces + unicode + reserved + Windows + POSIX. |
| F12 | P2 | HTML injection | `<head>` exact; `<base` substring; comment false positive; no real parser; insertion order; base URL. | Kotlin `injectBaseUrlIntoHtml`, Rust `inject_base_url_into_html`, JS. | HTML parser; correct insertion; tests. | Head attributes + comments + existing base + fragments. |
| F13 | P2 | Cancellation | `evaluateJavaScriptAsync` cancellation doesn't remove pending / callbacks; queued cancelled script can still run; no native cancel; `jsCallbacks`. | `WebViewNavigator`, JVM `jsCallbacks`, `suspendCancellableCoroutine`, `dispatch`, `attachController`. | `invokeOnCancellation`; remove pending; remove JS callback; request cancel; contract. | Cancel before attach / dispatch / result / dispose / timeout. |
| F14 | P2 | Error state | `clearError` only `lastError`; `loadingState` remains Error. | `WebViewState`. | Decide + implement reset; test. | `lastError`, `loadingState`, `isLoading`, `clearError`. |
| F15 | P2 | Servo state | `onLoadStatusChanged` maps non-0 to Finished incl Stopped; no `keepError`; `onError` can be overwritten; prebuilt reload Finished; **JNI `currentUrl` full `data:`**; `currentUrl`. | Servo JVM + prebuilt + `LoadStatus`. | Status mapping; preserve Error; filter `data:`; real URL; reset only on new nav. | Error + stopped + complete + invalid + cancel + `currentUrl`. |
| F16 | P2 | stopLoading | no-op JVM JNI + prebuilt. | `ServoWebView.jvm`, `ServoProcessBackend`, Servo 0.8 API. | Implement if available; additive result; doc. | Loading cancel; state; no callbacks after stop; dispose. |
| F17 | P1/P2 | JS iframe | no `error`; state `canGoBack` / `canGoForward`; console; nav; message; mime / encoding / base; SPA; `srcdoc`; `loadUrl`; disposal. | `ServoWebView.js`. | Implement iframe robustly. | `error`, `load`, `popstate`, `hashchange`, cross-origin, X-Frame, CSP, `sandbox`, `origin`, srcdoc. |
| F18 | P2 | Threading | Android / iOS navigator not guaranteed main thread; dispatch vs detach race; `@Volatile`; iOS lock; Compose disposal; callback threading. | `WebViewNavigator`, Android, iOS, JVM. | Main dispatcher / `@MainThread`; ordering; disposal; test. | Concurrent dispatch + detach + dispose. |
| F19 | P1/P2 | Native FFI | `nativeDestroyEngine`, `Box::from_raw`, `&*`, `nativeHandle`, no synchronization; pending JNI exception; Kotlin `onFrameReady`; callback errors; `GlobalRef`. | `native/src/lib.rs`, `bridge.rs`, Kotlin JVM. | Ownership lock / worker; `Arc`; cancellation; JNI checks + clear; `try/catch`; test. | Stress + thrown Kotlin + destroy/call. |
| F20 | P2 | Native loader | Stale cache; no checksum; `expectedSize=-1`; cache key; no `System.loadLibrary` when bundled resource exists but fails; atomic; permissions; version; prebuilt packaging. | `ServoNativeLoader`, `ServoPrebuiltLocator`. | Versioned cache + checksum + lock + explicit fallback + diagnostics. | Corrupted + stale + readonly + concurrent + upgrade + no resource. |
| F21 | P2 | Servo process | Startup kill; `executeSyncRaw` swallows; `reload`; session; process; `stopLoading`; shutdown; `origin`; screenshots. | `ServoProcessBackend`. | Process cleanup; JS errors; shutdown; backpressure. | Failed start / page error / dispose / concurrency. |
| F22 | P2/P3 | Frames rendering | JNI software RGBA + Skia; `RasterFrameHolder`; screenshot + Base64 PNG; `lastPngBytes`; polling; `FilterQuality.Low`; frame pacing; Canvas; perhaps copying; `UNPREMUL`; resize. | `ServoWebView.jvm`, `RasterFrameHolder`, `ServoProcessBackend`. | Verify actual pixel format / copy; backpressure; test; performance. | Pixel correctness + transparency + resize + DPR + frame drop. |
| F23 | P3 | Packaging | ~1.16 GB working tree; `prebuilt`; JNI DLL; no `.gitattributes`; LFS; artifacts; per-platform jar; JitPack; native checked outputs; local properties. | `.gitignore`, `prebuilt`, `jvmMain/resources`, `jitpack`, publish. | LFS / release artifacts; checksums; per target; consumer test. | Publish + install + run packaged consumer. |
| F24 | P3 | Gradle CI | Gradle 10 deprecations; Android release minify disabled; consumer rules; `Cargo` cache key; CI `Cargo.lock`; cached tests; iOS + Android + web; signing; `POM`. | Gradle + workflows + `consumer-rules`. | CI clean + warning + release + test. | Fresh checkout + no cache + all. |
| F25 | P3 | Docs + tests | README overpromises; no full capability; template `Greeting`; weak test; sample app; `GreetingUtil`; `Platform`. | shared + README + tests + app. | Capability matrix; correct docs; contract tests; remove / relocate scaffold. | Verify docs claims per target. |

---

## 5. Work packages terperinci

### WP-00 — Baseline + contract + test harness

**Owner:** maintainer + per-platform reviewers.
**Dependencies:** none.
**Output:** `docs/webview-contract.md`, shared test specification, capability matrix, baseline test report, branch + version policy.

1. Simpan test baseline **clean**, **forced re-run**, `--rerun-tasks`, no early-return silent, cache status separated:
   - `:servo_webview:jvmTest`
   - `:servo_webview:testAndroidHostTest`
   - `:servo_webview:compileKotlinJs`
   - `:servo_webview:compileKotlinWasmJs`
   - `:servo_webview:compileKotlinIosArm64` (macOS)
   - `:servo_webview:compileKotlinIosSimulatorArm64` (macOS)
   - `:androidApp:assembleDebug`
   - `:desktopApp` smoke
   - `:webApp` JS + Wasm smoke
   - iOS Xcode smoke
   - `cargo test`, `cargo check`, `clippy`, `fmt`
   - `publishToMavenLocal` + consumer.
2. Buat harness test shared `WebViewContractTest` dengan `expect` per backend.
3. Buat test scratch yang kali ini permanen untuk semua reproduksi review:
   - state replacement Android + iOS.
   - `document.title`, object, array, `return`, `undefined`, `null`, error.
   - `enableMessageBridge=false`.
   - `javaScriptEnabled=false`.
   - `onShouldOverrideUrl`.
   - `injectionTime`.
   - `supportZoom`, `initialZoom`.
   - `normalizeFilePathToUri`.
   - `onConsoleMessage`.
   - scroll + units.
   - file + HTML.
   - disposal.
4. Tentukan API compatibility:
   - bug fix langsung;
   - API baru `evaluateJavaScriptResultAsync` additive;
   - breaking contract dijadwalkan major;
   - unsupported fields `throw UnsupportedOperationException`, `WebViewFeature`, atau docs.
5. Buat branch / PR sequence, changelog, rollback flag bila perlu.

### WP-01 — WasmJS + JS web target

**Dependencies:** WP-00; contract JS result; navigation + console scope.
**Repair F01, F17, JS portion F05-F08, F12, F13.**

1. Faktorisasi implementasi iframe JS agar dapat dipakai JS + Wasm.
2. Wasm DOM interop:
   - create `HTMLIFrameElement`;
   - append / remove;
   - `src`, `srcdoc`, `style`, `load`, `error`, `message`, `popstate`, `hashchange`, `origin`, `source`;
   - size + `onGloballyPositioned` + DPR; `sandbox`; `zIndex`; transparent; fillMaxSize.
3. `loadUrl`, `loadHtml`, `loadFile`, `reload`, `stopLoading`, `goBack`, `goForward`, `scrollBy`, `scrollTo`, `setZoom`, `addUserScript`, `evaluateJavaScript`, `evaluateJavaScriptAsync`, message bridge, console shim, navigation hook, user scripts.
4. `mimeType`, `encoding`, `baseUrl`, `additionalHttpHeaders` unsupported + doc atau implementasi.
5. JS + Wasm `onConsoleMessage`, `onShouldOverrideUrl`, `onMessage`, `enableMessageBridge`, `javaScriptEnabled`.
6. **Sandbox policy**; JS `'*'` target origin replacement; source check; origin check; `window.parent`; `event.origin`.
7. `srcdoc` + `<base>` + `JS_BRIDGE_SCRIPT` order; bridge for `loadUrl` hanya bila same-origin + sandbox policy mengizinkan.
8. `evaluateJavaScript` async? Promise; JSON output.
9. Error event + loading + title + progress + `canGoBack` / `canGoForward`.
10. `document.body` append when body available; wait `DOMContentLoaded`; composition recreation; dispose.
11. Platform lock no-op di JS/Wasm harus review; pendingActions ordering.
12. Test `ComposeViewport` JS + Wasm real browser.

### WP-02 — Android repairs

**Dependencies:** WP-00.
**Repair F02, F04, F07, F08, F10, F11, F18.**

1. **State recreation**:
   - snapshot `state`, `navigator`, `settings`, `runtimeScripts`, `onMessage`, `onConsole`, `onShouldOverride`, `onCreated`, `onDispose`, `initialContent`, `rememberUpdatedState`.
   - `AndroidView` key recreation or `update`.
   - rebind `webViewClient`, `webChromeClient`, controller; `navigator.detachController(old); attachController(new)`.
   - reset view before destroy on recreate; `stopLoading`; `removeJavascriptInterface`; `render`; `history`.
   - `state` changes in `update`.
2. `loadUrl`, `loadHtml`, `loadFile`, `loadUrl(additionalHttpHeaders)`, `mimeType`, `encoding`, `baseUrl`, `state.content`.
3. `runtimeScripts` sync `state.settings.userScripts`, preserve runtime `addUserScript`, dispose.
4. `settings` updates complete; allowFileAccessFromFileURLs vs allowUniversalAccessFromFileUrls; `javaScriptEnabled`, `domStorage`, `supportZoom`, `userAgent`, `initialZoom`, `mediaPlayback`, background.
5. `onPageStarted`, `onPageFinished`, `onReceivedError`, `keepError`, `progress`, `title`, `canGoBack`, `canGoForward`, `currentUrl`, `lastError`.
6. **Document start**: `WebViewCompat.addDocumentStartJavaScript`, `BRIDGE_SHIM_SCRIPT`, `AT_DOCUMENT_START`, `AT_DOCUMENT_END`, order.
7. `evaluateJavaScript`, `onResult`, JSON normalization, errors; `evaluateJavaScriptAsync`.
8. **Scroll** `window.scrollBy`, `window.scrollTo`, CSS px; `scrollBy`, `scrollTo`.
9. **Zoom**: `supportZoom` everywhere; `initialZoom`; `setInitialScale`, CSS `zoom` or page zoom; `onPageFinished`.
10. `normalizeFilePathToUri`.
11. **Main thread**: `Handler(Looper.getMainLooper())`, `Swing` no; `post`, `runOnUiThread`, action ordering, `detach`, `attach`, disposal.
12. `onConsoleMessage`, console `orig`, `ConsoleLevel`.
13. **Security**: `@JavascriptInterface` scope; `enableMessageBridge`; `onShouldOverrideUrl`; `allowFileAccess`; `allowUniversalAccessFromFileUrls`; no `usesCleartextTraffic` change library.
14. **Disposal**: `destroy`, `stopLoading`, `removeJavascriptInterface`, `rendering`, `onPause`, `onResume`, lifecycle, `DisposableEffect`, `onRelease`, `onDispose`.
15. R8 `consumer-rules.pro`; test release.

### WP-03 — iOS repairs

**Dependencies:** WP-00.
**Repair F02, F04, F08, F09, F11, F18.**

1. State recreation / `remember(state)`, `UIKitView`, `navigationDelegate`, `IosScriptMessageHandler`, `IosConsoleMessageHandler`, `controller`, `rendering`.
2. Rebind `navigationDelegate`, `WKUserContentController`, `WKUserScript`, `IOS_BRIDGE_SCRIPT`, `IOS_CONSOLE_SHIM_SCRIPT`, `runtime`, `messageHandler`, `consoleHandler`.
3. Content load on state change; `loadUrl`, `loadHtml`, `loadFile`, `loadHTMLString`, `loadRequest`, `loadFileURL`, `NSURL`, `NSMutableURLRequest`, `additionalHttpHeaders`, `mimeType`, `encoding`, `baseUrl`, `injectBaseUrlIntoHtml`.
4. `javaScriptEnabled`; `WKWebViewConfiguration.preferences`, `WKWebpagePreferences`, `allowsContentJavaScript`; `WKWebsiteDataStore` `domStorage`; `allowFileAccess`; `allowUniversalAccessFromFileUrls`; sandbox.
5. `supportZoom`, `initialZoom`, `setZoom`, `pageZoom`, CSS `zoom`, pinch, viewport, `clampZoom`.
6. `mimeType`, `encoding`, `baseUrl`, file URL read access `URLByDeletingLastPathComponent`, `FILE://`, `file://`.
7. `evaluateJavaScript`, result JSON, error; `evaluateJavaScriptAsync`.
8. `scrollBy`, `scrollTo`, `window.scrollBy`, `window.scrollTo`, CSS px.
9. `WKNavigationDelegate`:
   - `decidePolicyForNavigationAction`, `navigationType`, `sourceFrame`, `targetFrame`, `request`, `URL`;
   - `didStartProvisional`, `didCommit`, `didFinish`, `didFail`, `didFailProvisional`;
   - `keepError`, `lastError`, `currentUrl`, `progress`, `title`, `canGoBack`, `canGoForward`.
10. `mediaTypesRequiringUserActionForPlayback`; `allowsInlineMediaPlayback`.
11. Console `orig`, `JSON.stringify`, `undefined`, `multiline`, `circular`, level.
12. Main thread `DispatchQueue.main`, `DisposableEffect`, release `removeScriptMessageHandlerForName`, `stopLoading`, `navigationDelegate=null`, rendering, `onDispose`.

### WP-04 — Servo JVM JNI repairs

**Dependencies:** WP-00, WP-02 optional contract, WP-03.**
**Repair F03-F15 native JNI parts, F19.**

#### Kotlin `ServoWebView.jvm`, `ServoNativeBridge`, `JvmServoController`

1. `nativeCreateEngine`: add params `javaScriptEnabled`, `domStorageEnabled`, `allowFileAccess`, `allowUniversalAccessFromFileUrls`, `supportZoom`, `mimeType`, `encoding`, `injectionTime`, headers if supported.
2. `nativeLoadUrl`: `additionalHttpHeaders`, native loading.
3. `nativeLoadHtml`: `encoding`, `mimeType`, `baseUrl`, injection.
4. `nativeLoadFile`, `nativeReload`, `nativeGoBack`, `nativeGoForward`, `nativeResize`, `nativeSetZoom`, `nativeAddUserScript`, `nativeEvaluateJavaScript`, `nativeSend*`.
5. `nativeAddUserScript`: **injectionTime** + current document + persistent.
6. `nativeCreateEngine.initialScripts`: list source + timing.
7. `nativeEvaluateJavaScript`, `jsRequestIds`, `jsCallbacks`, `requestId`, `result`, `error`, `format_js_value`, `onJavaScriptResult`.
8. `deliverJavaScriptResult`, `SwingUtilities`, `clearCallbacks`, cancellation + `invokeOnCancellation`.
9. `onUrlChanged`: filter `data:`, distinguish source URL, `currentUrl`.
10. `onLoadStatusChanged`: `Loading`, `Finished`, `Stopped`, `Error`, `keepError`, `progress`, `lastError`.
11. `onError`, `notify_error`, `onConsoleMessage`, `onMessage`.
12. `onShouldOverrideUrl`, `interceptNavigation`, `rememberUpdatedState`, `DisposableEffect`.
13. `initialZoom`, `supportZoom`, `setZoom`.
14. `loadHtml`, `mimeType`, `encoding`, `injectBaseUrlIntoHtml`, `encode_html_data_url`, `encodeHtmlDataUrl`.
15. `stopLoading`, `reload`, `goBack`, `goForward`, history.
16. `MissingServoBanner`, `PrebuiltServoWebView`, fallback `ServoPrebuiltController`.
17. `nativeHandle`, `nativeDestroyEngine`, `nativeHandle=0`, `@Volatile`.
18. Disposal.

#### Rust `native/src`

1. `EngineCommand`, `EngineConfig`, `run_engine_loop`, `ServoBuilder`, `Preferences`.
2. `java_script_enabled`, DOM storage, allow file, allow universal access, JS disabled, navigation permission, file permission in Servo 0.8; no invented API.
3. `UserContentManager`, `UserScript`, injection time; `SERVO_BRIDGE_USER_SCRIPT`.
4. **`request_navigation`**: `NavigationRequest`, `intercept_navigation`, `deny`, `allow`, always intercept when hook exists, URL scheme policy, `data:`, `file:`, `about:`, `http`, `https`, `Stopped`.
5. `show_console_message`, `ConsoleLogLevel`, `MESSAGE_BRIDGE_PREFIX`, `notify_message`, `notify_console_message`, **check `enable_message_bridge`, no prefix collision**, no `split('\n')`.
6. `notify_url_changed`, `notify_load_status_changed`, `notify_page_title_changed`, `notify_animating_changed`, `notify_crashed`.
7. `LoadStatus::Started`, `HeadParsed`, `Complete`, `Stopped`; map error + stop + complete correctly.
8. `format_js_value`, `JSValue`, `Undefined`, `Null`, `Boolean`, `Number`, `String`, `Array`, `Object`, `Date`, `Promise`, `Function`, `Other`, error serialization, **JSON**.
9. `evaluate_javascript`, async callback, exception; cancellation.
10. `LoadHtml`: **encoding**, **injectionTime**, `mime_type`, `base_url`, `inject_base_url_into_html`, `encode_html_data_url`, `data:`, `charset=utf-8`, percent encoding, base insertion.
11. `LoadUrl`, `LoadFile`, `parse_file_url`, `normalizeFilePathToUri`, `file://` case, absolute path, URL encoding.
12. `SetZoom`, `MIN_ZOOM`, `MAX_ZOOM`, `initial_zoom`, `supportZoom`.
13. `mouse`, `wheel`, key; preserve existing correct per-backend mapping.
14. **FFI safety** `nativeCreateEngine`, `nativeDestroyEngine`, `EngineHandle`, `sender`, `Sender`, `Receiver`, `wake_signal`, `GlobalRef`, `JavaVM`, `JObject`, `JByteArray`, `JString`.
   - lock ordering, shutdown ordering, join, no concurrent `send`, no `Box::from_raw` race, no use-after-free, no double destroy, no handle=0.
   - `nativeDestroyEngine`, `nativeLoad*`, `nativeEvaluate*`, `nativeSend*`, `nativeResize`, `nativeSetZoom`, `nativeAddUserScript`.
   - commands sent after Shutdown, receiver disconnected, callback during shutdown.
15. **JNI exception safety**:
   - helper `call_void`, `call_object`, `call_long`, check `exception_check`, `exception_clear`, `exception_describe`, `exception_occurred`, print / log safe; no secret.
   - `notify_frame`, `notify_url_changed`, `notify_title_changed`, `notify_load_status`, `notify_js_result`, `notify_message`, `notify_console_message`, `notify_error`, `acquireFrameArray`, `onFrameReady`, `onJavaScriptResult`, `onMessage`, `onConsoleMessage`, `onShouldOverrideUrl`.
   - `onShouldOverrideUrl`, `should_override_url`, currently `exception_check` + `exception_clear`, extend.
16. `notify_frame`, `RasterFrameHolder`, `acquireFrameArray`, `set_byte_array_region`, `onFrameReady`, `SkiaImage`, `toComposeImageBitmap`, `ColorType`, `ColorAlphaType`, `UNPREMUL`, `width`, `height`, `stride`, `rowBytes`, `byteSize`, `RGBA`.
17. Catch `Throwable` at Kotlin callback; drop frame; schedule app callbacks `SwingUtilities.invokeLater`.

### WP-05 — Servo JVM prebuilt / WebDriver repairs

**Dependencies:** WP-00, WP-04 contract.
**Repair F03-F15 prebuilt + F21.**

1. `ServoPrebuiltController`, `ServoPrebuiltLocator`, process command, `servoshell`, `--headless`, `--webdriver`, `--window-size`, `--device-pixel-ratio`, `--disable-javascript` equivalent.
2. `javaScriptEnabled`, `domStorage`, allow file, universal access, `mimeType`, `encoding`, `injectionTime`, user agent, zoom.
3. **Injection**: `installRuntimeHooksAndScripts`, `SERVO_BRIDGE` shim, console shim, `runtimeScripts`, `ScriptInjectionTime`, **before page load**, document start, document end, current document, reload.
4. **Message bridge**, console, `drainQueuedBridgeAndConsole`, `window.__servoMsgQueue`, `window.__servoConsoleQueue`, `M:`, `C:`, `escapeJson`, `JSON`, `\n`, embedded `M:` / `C:`, `C:` / `M:`, `__servoConsoleHooked`, `__servoMsgQueue`, source origin.
5. **`executeSyncRaw`, `evaluateJavaScript`, `execute/sync`**:
   - expression vs body adapter;
   - `escapeJson`; args; result; error `WebDriver`; `HTTP` error; timeout; `runCatching` not silently `null`; `onResult` + `WebViewJsResult`;
   - `extractJsonValue`, `extractJsonStringField`; replace hand parser with real JSON parser.
6. `postJson`, `get`, `delete`, `URI`, `HttpClient`, `Content-Type`, timeouts, `Duration`, session.
7. `createSession`, `sessionId`, `delete session`, `reload`, `refresh`, `window rect`, `screenshot`.
8. `performLoadUrl`, history, `recordHistory`, `syncMetadata`, `onShouldOverrideUrl`, `currentUrl`, `state.content`, `data:`.
9. `loadUrl`, `loadHtml`, `loadFile`, `encodeHtmlDataUrl`, `baseUrl`, `mimeType`, `encoding`, `additionalHttpHeaders`.
10. `reload`: verify `refresh`, then only `Finished` if successful; `loadingState`, `progress`, `lastError`, `keepError`.
11. `goBack`, `goForward`, `canGoBack`, `canGoForward`, `history`, `historyIndex`, history drift; SPA; `syncMetadata`.
12. `stopLoading`.
13. **Rendering pipeline**:
    - screenshot capture frequency **actual** `50` ms in `activeBurst`, `350` ms until `unchangedStreak >= 3`, `900` ms idle; `idleIntervalMs`, `capInterval`, `activeBurstUntilMs`, `unchangedStreak`, `lastIdleCaptureMs`, `lastMetaSyncMs`; metadata sync every `1500` ms; `needsFrameCapture`, `needsMetadataSync`; verify target frequency before changing;
    - `lastPngBytes`, `lastSubmittedBase64`, `latestBase64Frame`, `lastKnownUrl`, `lastKnownTitle`;
    - Base64 + PNG Skia; `runDecodeLoop`, `decodeSignal`, `queueSignal`, `decodeLock`, `queueLock`;
    - backpressure, `closed`, frame stale, resize.
14. `WorkerTask`, `Scroll`, `Action`, `pendingCommands`, `pendingMouseMoveCssPos`, `lastSentMouseMove`, `lastMouseMoveSentAt`, **mouse scroll sign + factor + origin + button + keyboard**, unify JNI + prebuilt.
15. `resize`, `toCssPoint`, `activeCssWidth`, `activeCssHeight`, `desiredCss*`, `scaleFactor`, `rendering DPR`, viewport.
16. `shutdown`, `closed`, `workerThread`, `decodeThread`, `process`, `shutdownHook`, `render`, `session`, `process.destroyForcibly`, `shutdownHook`, `removeShutdownHook`.
17. Startup `waitForWebDriverReady`, `repeat(40)`, `Thread.sleep(200)`, timeout, process `isAlive`, output drain, exception **destroyForcibly in catch**.
18. Local WebDriver server `ServerSocket`, random port, localhost, session access; process output not log secret.
19. `ServoPrebuiltController` `WebViewPlatformController`, callbacks `onMessage`, `onConsoleMessage`, `onShouldOverrideUrl`, `onFrame`.
20. Test `document.title`, return, object, array, `undefined`, `null`, `console`, `window.servoWebView`, injection at doc start, `render`, `click`, `scroll`, `resize`, `reload`, `navigation`, `dispose`.

### WP-06 — Common API + state + navigator + helpers

**Dependencies:** WP-00.
**Repair F04, F11-F15.**

1. `WebViewState`:
   - constructor, `initialContent`, `settings`, `content`, `currentUrl`, `pageTitle`, `loadingState`, `progress`, `zoom`, `canGoBack`, `canGoForward`, `lastError`, `clearError`, `isLoading`, `engineType`, `engineName`;
   - `remember*`, keys, `initialZoom`, `clampZoom`, `WEBVIEW_MIN_ZOOM`, `WEBVIEW_MAX_ZOOM`.
2. `WebViewNavigator`:
   - `WebViewPlatformController`, `loadUrl`, `loadHtml`, `loadFile`, `reload`, `stopLoading`, `goBack`, `goForward`, `setZoom`, `scroll`, `addUserScript`, `evaluateJavaScript`, `injectScript`, `evaluateJavaScriptAsync`;
   - `pendingActions`, `controller`, `lock`, `@Volatile`, `createWebViewLock`, `attachController`, `detachController`, `dispatch`.
3. `WebViewContent.Url`, `.Html`, `.File`, `additionalHttpHeaders`, `baseUrl`, `mimeType`, `encoding`.
4. `WebViewSettings`.
5. `WebViewUserScript`, `ScriptInjectionTime`, `WebViewConsoleMessage`, `ConsoleLevel`, `WebViewLoadingState`, `WebViewError`, `WebViewEngineType`, `currentWebEngineType`, `currentWebEngineName`.
6. `normalizeFilePathToUri`.
7. `injectBaseUrlIntoHtml`.
8. `escape`.

### WP-07 — Build + native packaging + repo hygiene

**Dependencies:** WP-04, WP-05.
**Repair F23, F24.**

1. **Binary artifacts**:
   - measure `prebuilt` + `jvmMain/resources/native`;
   - `.gitattributes`, Git LFS, release artifacts + SHA-256;
   - don't commit generated target; `.gitignore`, `build`, `.gradle`, `.kotlin`, `native/target`, `local.properties`, `.idea`.
   - `servo_webview/prebuilt` excluded / per platform; per OS + arch classifier; only matching `windows-x86_64`, `linux-x86_64`, `linux-aarch64`, `macos-x86_64`, `macos-aarch64`.
   - Windows `servo_webview_jni.dll`, Linux `libservo_webview_jni.so`, macOS `libservo_webview_jni.dylib`.
   - resources native `windows-x86_64`, `linux-x86_64`, `linux-aarch64`, `macos-x86_64`, `macos-aarch64`.
   - `Servo.app`, `servoshell`, `servoshell.exe`, FFmpeg, MoltenVK, `resource_protocol`, `named_resources`, `lib`.
   - checked in `windows-x86_64` output reproducibility + verify checksum.
2. **JitPack**: `jitpack.yml`, JDK 21, `publishToMavenLocal`, no native build currently; match actual guarantee; consumer test.
3. **Maven publishing**: `maven-publish`, `signing`, `POM_*`, `GitHubPackages`, `SIGNING_*`, `gpr`, `GITHUB_TOKEN`, `POM_GROUP`, `POM_VERSION`, `POM_URL`, `POM_DEVELOPER`, `POM_GITHUB_REPO`, `POM_NAME`, license, scm; publications per target; `consumerKeepRules`.
4. **R8**: `consumer-rules.pro`, `proguard-rules.pro`, `isMinifyEnabled=true` release test, `@JavascriptInterface`, `@Keep`, no rename bridge; native not relevant.
5. **Android packaging**: `androidResources`, `consumerKeepRules.publish`, `minSdk`, `compileSdk`, `targetSdk`, `namespace`.
6. **iOS packaging**: framework `Shared`, Xcode project, `MainViewController`, `iosApp`, `ContentView`.
7. **Gradle**:
   - Kotlin `2.4.21`, Compose `1.13.0`, AGP `9.3.1`, Gradle `9.9.3`;
   - `kotlinMultiplatform`, `androidMultiplatformLibrary`, `composeMultiplatform`, `composeCompiler`, `kotlinJvm`, `maven-publish`;
   - iOS targets, JS + Wasm, Android + JVM + shared;
   - `org.gradle.configuration-cache`, `caching`, JVM args;
   - **Gradle 10 deprecations** `--warning-mode=all`, fix;
   - `gradle-daemon-jvm`, Azul JDK 21; local JDK 23;
   - `foojay`.
8. **CI** `build-servo-native`, `publish-library`, `macos-14`, `macos-13`, `ubuntu`, `windows-2022`, `x86_64`, `aarch64`, `target`, `lib_file`, `platform_dir`, `cargo`, `LIBCLANG`, `PYTHON`, `CMAKE`, `MSVC`, Python, `Cargo` tools.
   - cache key include `Cargo.lock`, `native/src/**`, `Cargo.toml`, profile + toolchain + target;
   - `hashFiles`; no stale cache.
   - CI `cargo build --release --target`, `cargo test`, `clippy`, `fmt`.
   - CI Gradle `--rerun-tasks` or explicit clean test at least release verification; no silently cached test.
   - CI Android host + JVM + JS + Wasm + iOS + Android device + real web + packaged consumer.
   - CI tests no GPU test unless explicit; `surfman` warning handling.
   - **Secrets** only GitHub secrets, not `local.properties`, no token output.
9. **`buildServoNative`**: `native/build-native.ps1`, `native/build-native.sh`, `cargo build`, copy outputs; Windows MSVC + Python + clang + CMake + Android SDK + `LIBCLANG_PATH`, `VsDevCmd`, `vswhere`, `PYTHON3`, `PYTHON`; Linux deps; macOS; Servo 0.8; no Rust required for normal consumer.
10. `Cargo.toml`, `Cargo.lock`, `webrender_api`, `jni`, `servo`, `rustls`, `url`, `euclid`, `dpi`, `log`; keep Servo version pinned + compatible.
11. Clean `Cargo.lock`, reproducible releases.

### WP-08 — Documentation + shared scaffolding + samples

**Dependencies:** WP-01..WP-07.
**Repair F24, F25.**

1. Root `README` + `servo_webview/README`.
2. `ServoWebView`, `WebViewState`, `WebViewNavigator`, `WebViewSettings`, `WebViewContent`, `WebViewUserScript`.
3. **Capability matrix** per Android / iOS / JVM JNI / JVM prebuilt / JS / Wasm:
   - rendering;
   - URL / HTML / file;
   - `mimeType`, `encoding`, `baseUrl`, headers;
   - JS + `javaScriptEnabled`, `evaluateJavaScript`, `injectScript`, `evaluateJavaScriptAsync`, result JSON, error;
   - message + console + shim + source + origin + frame + `enableMessageBridge`;
   - `onShouldOverrideUrl`, `navigationType`, `redirect`, `iframe`, `data`, `file`, threading;
   - `ScriptInjectionTime`, start + end, current document, reload;
   - reload + stop + back + forward + canGoBack + canGoForward + history;
   - scroll + zoom + `supportZoom`, `initialZoom`, `setZoom`, unit;
   - `domStorage`, `allowFileAccess`, `allowUniversalAccessFromFileUrls`, `allowFileAccessFromFileURLs`, `file://`, read access;
   - `userAgent`, background, `mediaPlaybackRequiresUserGesture`, `mimeType`, `encoding`, `baseUrl`, `initialZoom`;
   - state recreation + recomposition + disposal + `onCreated`, `onDispose`, `onMessage`, `onConsole`, `onShouldOverride`;
   - errors, `clearError`, `currentUrl`, `pageTitle`, `progress`, `loadingState`.
4. `rememberWebViewState`, `rememberWebViewStateWithHtml`, `rememberWebViewStateWithFile`, `navigator`, changing `url`, `html`, `baseUrl`, `settings`, `state`.
5. `normalizeFilePathToUri`, local file, `file://`, relative, space, unicode, Windows + POSIX.
6. `stopLoading`, `reload`, `setZoom`, `scroll`, `evaluateJavaScript`, `addUserScript`, `onConsoleMessage`, `onShouldOverrideUrl`, `onMessage`.
7. **Prebuilt Servo `return` requirement** removed or documented; currently `evaluateJavaScript("document.title")` returns null on prebuilt.
8. **Wasm status** honestly marked unsupported until WP-01.
9. `surfman`, native runtime `ServoNativeLoader`, `ServoPrebuiltLocator`, `servo.native.path`, `SERVO_NATIVE_PATH`, `servo.bin.path`, `SERVO_BIN_PATH`, `~/.servo_webview`, `servo_webview/prebuilt`, `native`, `buildServoNative`.
10. `jitpack`, maven `implementation`, version, group `ngga.ring.servo_webview`, artifact `servo_webview`, license.
11. **Shared scaffolding**: move / remove `Greeting`, `GreetingUtil`, `sayHello`, `Platform`, generated `SharedCommonTest` `1 + 2`, generated `SharedLogic*`, template test `compose-multiplatform`, unless intentionally sample. Separate sample `App` from library testing.
12. Sample `App`, `MainActivity`, `desktopApp`, `webApp`, `iosApp`.

---

## 6. Test plan

### 6.1 Common contract tests

Buat test shared yang dijalankan di setiap backend. Gunakan wrapper per platform harness karena rendering memerlukan actual OS / browser. Jangan hanya test pure helper.

#### Content + recreation

- Initial `WebViewContent.Url`, `.Html`, `.File`.
- `rememberWebViewState`, `rememberWebViewStateWithHtml`, `rememberWebViewStateWithFile`.
- Change `url`, `html`, `baseUrl`, `mimeType`, `encoding`, `filePath`, `settings`, `navigator`, instance `state`.
- `navigator.loadUrl`, `navigator.loadHtml`, `navigator.loadFile`, `navigator.reload`.
- Content set before controller attach; pendingActions order; content after disposal.
- `navigator` replacement + `state` replacement + recomposition.

#### JavaScript result matrix

| Case | Expectation |
|---|---|
| `document.title` | JSON string + title |
| `1 + 1` | number `2` |
| `1 + 1;` | no silent null if expression mode |
| `return 1 + 1;` | number `2` if body mode |
| `document.title;` | title if expression mode |
| `({a:1})` | object JSON `{"a":1}` |
| `[1,2]` | array JSON `[1,2]` |
| `"hello"` | JSON string `"hello"` |
| `true`, `false`, `1.5`, `-1`, `0`, `1e3`, `NaN`, `Infinity`, `-Infinity`, `BigInt` | per contract |
| `null`, `undefined`, `void 0`, empty script | distinguish null / undefined / no result |
| assignment `window.x=1` | returned value + side effect |
| statement `window.x=1;`, `if`, `for`, `let`, `const`, `function`, `async` | contract + error |
| `return`, `return;` | body mode result + error in expression mode |
| `throw new Error("x")` | explicit error, not null only |
| syntax error | explicit error |
| `Promise.resolve(1)`, `Promise.reject`, async IIFE | await or unsupported explicit |
| `document.body`, `document`, `window`, `function`, circular object, `Symbol` | unsupported explicit |
| script after dispose | error / no result, no crash |
| timeout / hanging promise | cancellation + cleanup |
| `document.title` in Servo prebuilt / JNI / Android / iOS / JS | same shared output |

#### `onShouldOverrideUrl`

- Programmatic URL + HTML + file + reload + `navigator`.
- in-page link + button + form + `window.location` + `location.replace` + `history` + redirect + iframe.
- `http`, `https`, `data`, `file`, `FILE`, `about`, `javascript`, custom, invalid.
- blocked + allowed; false + true; callback null + non-null + change + clear + replace.
- callback exception; timeout; cancellation; disposal.
- thread check + snapshot state.

#### `enableMessageBridge`

- true + false initial + toggled.
- `window.servoWebView.postMessage("x")`, number, object, array, `null`, `undefined`, BigInt, circular, multiline, `M:`, `C:`, `__SERVO_WEBVIEW_MSG__`, emoji, large payload.
- source + origin + frame + forged `window.parent.postMessage`.
- `window.servoWebView` pre-existing + not injected + external page.
- disposal + handler removal + stale event.

#### Console

- `debug`, `log`, `info`, `warn`, `error`.
- String + number + object + array + `null` + `undefined` + `BigInt` + circular + multiline + multiple args + exception.
- Console output `__SERVO_WEBVIEW_MSG__`, `M:`, `C:`, `lvl|`.
- `onConsoleMessage=null` + non-null + toggled.
- disposal.

#### User scripts + timing

- `userScripts`, `addUserScript`, `injectScript`.
- `AT_DOCUMENT_START`, `AT_DOCUMENT_END`, order, insertion.
- script reads + mutates DOM before any page script; script reads `window.servoWebView`.
- script creates `<base>`, checks CSS / image before `<base>`.
- `loadUrl`, `loadHtml`, `loadFile`, `reload`, `goBack`, `goForward`, SPA.
- `javaScriptEnabled=false`, `enableMessageBridge=false`.
- dispose + re-add.

#### File + HTML

- `mimeType`, `encoding`, `baseUrl`, `baseUrl=null`, `baseUrl=""`, `baseUrl` http / https / file / data.
- `injectBaseUrlIntoHtml`.
- `<head>`, `<head lang>`, `<head class>`, `<head\n>`, `<head >`, `<HEAD>`.
- `<base>`, `<base href>`, `<base target>`, existing base in head / body / comment.
- HTML `&`, `"`, `<`, `>`.
- relative CSS / image / link / script / form; sibling + nested + outside parent.
- UTF-8, Latin-1 test only if encoding supported, BOM, CRLF, emoji.
- Path cases `C:\`, `C:\a b`, `C:\a#b`, `C:\a?b`, `C:\a%20`, `C:\δ`, `/tmp/a b`, `/tmp/a#b`, `a b`, `a/b`, `.`, `..`, `file://`, `FILE://`, `file://localhost`, `file:///`, `file://C`, `file:///C:/`, `file://C:/`, UNC, `%20`, raw space, `file://a%20b`, `file://a b`, directory + nonexisting.
- `file://` + `FILE://`, `file://localhost`, read access, `allowFileAccess=false`, universal=false + true.

#### State + errors + disposal

- `currentUrl`, `pageTitle`, `loadingState`, `progress`, `canGoBack`, `canGoForward`, `lastError`, `clearError`.
- `Loading`, `Finished`, `Error`, `Stopped`, invalid URL, blocked URL, failed provisional, failed after commit, cancelled, reload error, rendering error, console error.
- `lastError?.url`, `keepError`, `onError`, `errorCode`, `errorDescription`, `NSError`, Android `WebResourceError`.
- Failed iframe `error`, failed page, X-Frame, CSP, `frame-ancestors`, cross-origin.
- `onCreated`, `onDispose`, `detachController`, `attachController`, `stopLoading`, `render`, `process`, `session`, `nativeDestroyEngine`, `removeJavascriptInterface`, `removeScriptMessageHandlerForName`, JS listener removal.
- `WebViewState.clearError`, content remains.

#### Scroll + zoom + input

- `scrollBy`, `scrollTo`, `x`, `y`, CSS px, physical px, DPR, `document.documentElement.style.zoom`, `pageZoom`, `initialScale`, `clampZoom`.
- `setZoom` + `supportZoom=false`, `initialZoom`, clamp `0.25`, `5`, invalid `NaN`, `Infinity`, negative, reapply after reload.
- Page + nested scroll + horizontal + vertical + wheel + trackpad + keyboard + mouse + key + button + resize + DPR.

#### Cancellation

- `evaluateJavaScriptAsync`, `suspendCancellableCoroutine`.
- Cancel pending before `attachController`, cancel before result, cancel after dispatch, cancel after dispose, cancel `scroll`, `reload`, `load`, `addUserScript`.
- Script side effects documented.
- `jsCallbacks`, `pendingActions`, `requestId`.

### 6.2 Android device test

- Real `android.webkit.WebView`, `minSdk 24`, current target SDK.
- Main thread + background + concurrent + disposal.
- `WebViewCompat.addDocumentStartJavaScript`, `BRIDGE_SHIM`.
- file + local + sandbox + `allowFileAccess`, `allowUniversalAccessFromFileUrls`, `domStorage`, JS false.
- `mimeType`, `encoding`, `additionalHttpHeaders`, `onReceivedHttpError`, `onReceivedError`, `onPageFinished`.
- `evaluateJavascript`, `onResult`, JSON + error.
- scroll + zoom + console + title.
- lifecycle `onPause`, `onResume`, `destroy`, disposal during page JS.
- R8 release + consumer rules.

### 6.3 iOS test (macOS + Xcode)

- `WKWebView`, `WKUserContentController`, `WKUserScript`, `WKNavigationDelegate`, `WKScriptMessageHandler`.
- `mimeType`, `encoding`, `baseUrl`, `loadHTMLString`, `loadFileURL`, read access, `FILE://`, `file://`.
- `additionalHttpHeaders`, `NSURL`, invalid URL, `NSURL.URLWithString`.
- `WKWebpagePreferences`, `javaScriptEnabled`, `WKWebsiteDataStore`, `allowFileAccess`, universal.
- `evaluateJavaScript`, JSON, error, cancellation, main thread.
- `pageZoom`, `supportZoom`, `mediaTypesRequiringUserActionForPlayback`, `allowsInlineMediaPlayback`.
- `didStart`, `didCommit`, `didFinish`, `didFail`, `didFailProvisional`, `keepError`, `stopLoading`.
- handler removal + disposal.
- iOS app Xcode test + `Shared`.

### 6.4 JVM test

- Real Servo JNI **and** real Servo prebuilt **separately**, not fallback accidentally.
- `ServoNativeLoader.loadResult`, `ServoPrebuiltLocator.findExecutable`, explicit `servo.native.path`, `servo.bin.path`, no prebuilt + no JNI + missing runtime.
- Bundled Windows `servo_webview_jni.dll`, Linux `.so`, macOS `.dylib`, per arch.
- Cache + no cache + cached stale + readonly + no home + concurrent + version upgrade.
- `nativeCreateEngine`, `nativeDestroyEngine`, `nativeResize`, `nativeSetZoom`, `nativeLoad*`, `nativeEvaluate`, `nativeSend*`, `nativeAddUserScript`.
- `rendering_context`, `read_to_image`, `RGBA`, `UNPREMUL`, stride + width + height + transparent + color + resize + DPR.
- `SwingUtilities`, `Dispatcher`, `Compose`.
- `javaScriptEnabled`, `mimeType`, `encoding`, `baseUrl`, `additionalHttpHeaders`, `injectionTime`.
- `evaluateJavaScript`, result, error, request ids.
- `currentUrl`, `data:`, `file://`, `onUrlChanged`, `LoadStatus`.
- `ServoPrebuiltController`, screenshots + WebDriver + session + process + shutdown.
- Concurrency: two controllers, two evaluations, load + eval + scroll + resize + dispose + shutdown + render + `syncMetadata`.
- Concurrency stress `nativeHandle`, `nativeDestroyEngine`, `nativeEvaluate`, `nativeLoad`, `nativeResize`, `nativeSetZoom`.
- `native` `cargo test`.

### 6.5 JS + Wasm browser test

- Real Chromium + Firefox + WebKit browser test; JS + Wasm `ComposeViewport`.
- iframe `load`, `error`, `srcdoc`, `src`, `loadHTMLString`, `loadFile`, `file://`, `origin`, `sandbox`.
- message source + origin + `window.parent`, `postMessage`, `'*'`, console.
- `CSP`, `X-Frame-Options`, `frame-ancestors`, `Content-Security-Policy`, `script-src`.
- cross-origin + same-origin + `srcdoc` + `null`.
- `mimeType`, `encoding`, `baseUrl`, `additionalHttpHeaders`.
- `evaluateJavaScript`, `eval`, `return`, `undefined`, JSON + error + Promise.
- scroll + zoom + `style`.
- resize + `onGloballyPositioned`, `positionInWindow`, `devicePixelRatio`, `DPR`, `fillMaxSize`.
- SPA + reload + back + forward.
- disposal + listener + iframe removal.
- Wasm no stub.

### 6.6 Build + packaging test

- Fresh clone **without** `.gradle`, `.kotlin`, `build`, `native/target`, `local.properties`.
- `sdk.dir`, Android SDK, Java 21, network.
- `publishToMavenLocal`, `mavenLocal`, consumer Android + JVM + iOS + JS + Wasm.
- Source artifacts + native artifacts + checksums + signing + JitPack + GitHub Packages.
- R8.
- Docs code samples actually compile.

---

## 7. PR / implementation sequence

### Critical path + first 10 concrete PRs

Gunakan PR kecil; jangan mencampur kontrak shared + backend + native concurrency dalam satu perubahan. Setiap PR harus menyertakan test + docs + rollback.

| Urutan | PR | File / function utama | Kontrak + acceptance | Bisa paralel setelah |
|---:|---|---|---|---|
| 1 | `test(webview): shared contract + capability matrix` | `servo_webview/src/commonTest`, `servo_webview/README.md`, `docs/webview-contract.md` | Freeze evaluation, navigation, bridge, injection, file, scroll, zoom, state, error contract; tests shared per target; skipped explicit. | none |
| 2 | `fix(common): safe file URL + HTML insertion` | `normalizeFilePathToUri`, `injectBaseUrlIntoHtml`, Android + iOS + JVM + JS callers | Spaces / unicode / `file://` / `FILE://` / Windows + POSIX + relative + percent + `<head lang>` + `<base>` + comment; no double encoding. | PR1 |
| 3 | `fix(android): rebind state + content + controller` | `ServoWebView.android`, `controllerHolder`, `webViewClient`, `webChromeClient`, `runtimeScripts`, `DisposableEffect`, `AndroidView`, `navigator`, `rendering` | Changing `rememberWebViewState(url)`, HTML, file, `state`, `navigator`, content loads + rewires; old controller disposed; recomposition no loop; disposal. | PR1 |
| 4 | `fix(ios): rebind state + content + delegate` | `ServoWebView.ios`, `navigationDelegate`, `messageHandler`, `consoleHandler`, `controller`, `UIKitView`, `DisposableEffect`, `rendering` | Same recreation test iOS; rewire `WKUserContentController`, `navigationDelegate`, controller; content loads; handler removal + stop + disposal. | PR1 |
| 5 | `fix(android): CSS-pixel scroll + complete zoom/settings` | `AndroidWebViewController.scrollBy`, `scrollTo`, `setZoom`, `onPageFinished`, `settings` | CSS px; `supportZoom=false`, `initialZoom`; `onPageFinished`; test DPR + zoom. | PR1 |
| 6 | `fix(jvm-prebuilt): evaluateJavaScript expression + error` | `ServoProcessBackend.executeSyncRaw`, `evaluateJavaScript`, `extractJsonValue`, `escapeJson`, `WebViewNavigator` | `document.title`, `1 + 1`, object / array / null / undefined / error; expression vs body; no silently `runCatching { }.getOrNull`; `evaluateJavaScriptAsync`. | PR1 contract |
| 7 | `fix(jvm-jni): JSON result + error` | `format_js_value`, `nativeEvaluateJavaScript`, `notify_js_result`, `deliverJavaScriptResult`, `jsCallbacks` | Same result matrix; `undefined`, `null`, object / array / string / number / boolean; syntax + thrown + disposed + cancellation; no `{a: 1}`. | PR1 contract |
| 8 | `fix(jvm): shared settings + injection parity` | `ServoWebView.jvm`, `ServoNativeBridge`, `native engine`, `ServoPrebuiltController`, `nativeAddUserScript`, `nativeCreateEngine.initialScripts` | `javaScriptEnabled`, `mimeType`, `encoding`, `baseUrl`, `injectionTime`, `supportZoom`, `additionalHttpHeaders` if in scope; tests JNI + prebuilt. | PR6 + PR7 |
| 9 | `fix(js): iframe error + source + origin + console + bridge gate` | `ServoWebView.js`, `messageListener`, `loadListener`, `JS_BRIDGE_SCRIPT`, `runtimeScripts` | `error`, `load`, `source`, `origin`, `sandbox`, `enableMessageBridge`, `onConsoleMessage`; no accidental `"*"`; console multiline + undefined. | PR1 |
| 10 | `feat(wasm): iframe parity` **or** `docs(wasm): explicitly unsupported` | `ServoWebView.wasmJs`, `WebViewTypes.wasmJs`, README + KDoc | Real render + content + JS + bridge + console + nav + scroll + zoom + error + disposal, or honest unsupported marker; no `WEB_IFRAME` lie. | PR1 + PR9 pattern |

**Critical-path rule:** PR1 + PR2 + PR3 + PR4 + PR6 + PR7 + PR8 membersihkan correctness dasar. PR9 + PR10 membersihkan web. PR5 + scroll + zoom + settings bisa dipisah per backend. Native concurrency + packaging dipisah setelah test lifecycle.

### Phase 0 — Contracts + safety net

1. Write capability matrix + target contract.
2. Add regression tests reproducing every finding.
3. Add `WebViewJsResult`, `WebViewFeature`, `WebViewStopResult`, etc. only if needed; no breaking changes.
4. Baseline test + CI.

### Phase 1 — Shared correctness

1. `WebViewNavigator` cancellation + ordering.
2. `WebViewState.clearError`, `loadingState`, `currentUrl`.
3. `normalizeFilePathToUri`.
4. `injectBaseUrlIntoHtml`.
5. `scroll`, `zoom`.
6. `mimeType`, `encoding`, `baseUrl`.
7. `WebViewSettings`.

### Phase 2 — Android + iOS

1. Android recreation + rewire.
2. iOS recreation + rewire.
3. Content + settings sync.
4. Scroll + zoom.
5. Main thread.
6. Navigation + message + console + user scripts.
7. Disposal + test.

### Phase 3 — Servo JNI

1. `nativeCreateEngine`, `nativeLoad*`, `nativeAddUserScript`, `nativeEvaluate`, `nativeSetZoom`.
2. `format_js_value`, JS result + error.
3. `LoadStatus`, `currentUrl`, `onError`, `enableMessageBridge`, `onShouldOverrideUrl`.
4. Injection timing + base + mime + encoding + file.
5. Frame + disposal.
6. Native safety + JNI.
7. Platform artifacts + tests.

### Phase 4 — Servo prebuilt

1. `execute/sync`, `evaluateJavaScript`.
2. Bridge + console + injection.
3. `onShouldOverrideUrl`, `onMessage`, `onConsole`.
4. `currentUrl`, `loadingState`, `lastError`, `reload`.
5. `loadUrl`, `loadHtml`, `loadFile`, headers, file + HTML.
6. Scroll + input + zoom.
7. Process + session + shutdown + rendering.
8. Test.

### Phase 5 — JS + Wasm

1. JS robustness + contract.
2. `enableMessageBridge`, source + origin + sandbox.
3. Console.
4. Navigation + error.
5. Implement `wasmJs`, or mark explicitly unsupported + correct docs.
6. Browser test + packaging.

### Phase 6 — Release + hygiene

1. Docs + matrix + correct stale claims.
2. Shared scaffolding.
3. Binary + LFS + packaging.
4. CI + Gradle + Cargo.
5. Fresh clean test + consumer.
6. Changelog + migration.

**PR size:** pecah per finding per backend, jangan satu PR rewrite. Kontrak shared + test dulu; implement backend mengikuti. Bugs kecil independent bisa parallel, native concurrency + contract changes harus berurutan.

---

## 8. Risiko, mitigasi, rollback

| Risiko | Dampak | Mitigasi | Rollback |
|---|---|---|---|
| Breaking API `evaluateJavaScript` output | Consumer parse output breaks | Add `evaluateJavaScriptResultAsync`, deprecate slowly; major version; compatibility flag | Keep legacy wrapper `String?`, revert adapter per backend |
| Wrong WebDriver `return` transformation | Broken scripts / syntax error | Support expression + body explicitly; fuzz scripts; feature flag `servo.prebuilt.jsMode` | Raw passthrough legacy + doc |
| `webView` recreation + state wiring bugs | Content reload loop / state loss / disposal leak | `remember`, keyed effect, snapshot; test recomposition + reload; `currentUrl` + `content`; `onDispose`; `rendering` | Revert recreation; implement `update` |
| iOS `WKWebView` restrictions | `file://`, JS, mime, encoding, `sandbox`, `readAccess` failure | Test actual iOS; explicit unsupported; no fake success | Keep current `loadHTMLString`, `loadFileURL` |
| JVM native concurrency | Crash / UAF | Lock + worker + test + FFI review + sanitizers + no destroy during callback | Global main-thread serialization |
| `javaScriptEnabled=false` breaks content | Page no longer renders intended no-JS | Fallback + explicit error + doc; test | Flag `legacyJavaScriptBehavior`, revert wiring |
| Navigation hook cancels `data:`, `file:`, `about:blank`, internal HTML | Broken rendering | Scope `data:` + internal + `about:blank`, test; user callback cannot accidentally block `loadHtml` | `interceptNavigation=false`, `data:` bypass |
| Message bridge hardening | Legitimate iframes blocked | `source`, `origin`, frame policy config; test srcdoc `origin=null`; document | `trustedOrigins`, fallback `'*'` only insecure flag |
| Injection timing | Order change breaks scripts | Feature test + order + current document + reload; additive `timing` | Keep existing timing + document |
| Scroll unit change | Double scaling / inverted scroll | Test DPR + zoom; no `scrollBy` JS + view combination; read platform units | Revert per backend |
| `currentUrl` change | Address bar differs / breaking | `currentUrl` + `currentDocumentUrl`, filter `data:`, migration | Keep raw + add clean property |
| Native packaging move | Consumer missing binaries | Publish test; classifiers; don't remove checked in until artifact replacement ready | Keep legacy artifacts + classifier both |
| Binary LFS / repo slim | Checkout / release needs network + secrets | Release artifacts + checksum + migration + clone test; don't `git lfs migrate` history without backup | Keep source + new artifact repo |
| Settings `false` causes unsupported error | Existing apps fail | First document no-op; then additive wiring; `WebViewFeature` | Revert strict mode, document |
| Error propagation stronger | Code no longer treats null as error | `String?` legacy + new `evaluateJavaScriptResultAsync`; test | Legacy null wrapper |
| `stopLoading` change | Existing calls now cancel | Keep no-op legacy + new bool; test | Revert implementation + doc |

---

## 9. Definition of Done

### Fitur

- [ ] Contract + capability matrix per target.
- [ ] No silently accepted no-op field / method unless explicitly `Unsupported`.
- [ ] All findings F01-F25 triaged: `Done`, `Partial`, `Deferred`, `Unsupported`, `Not reproducible`; link issue + test.
- [ ] Public KDoc + README + sample accurate.
- [ ] Additive API / migration notes / version.

### Correctness

- [ ] State recreation + rewire Android + iOS + JVM + JS + Wasm.
- [ ] Content + `navigator` + settings + callbacks.
- [ ] JavaScript + scripts + injection + bridge + console + navigation + cancellation + errors.
- [ ] JS result output unified.
- [ ] File + HTML + URL.
- [ ] Scroll + zoom + rendering.
- [ ] Lifecycle + disposal + concurrency.
- [ ] Native + packaging.

### Tests

- [ ] All existing tests pass without cache after clean.
- [ ] New regression test per finding.
- [ ] Shared per-backend contract tests.
- [ ] No `early return` test counted passed when skipped.
- [ ] Android + iOS + JVM JNI + JVM prebuilt + JS + Wasm.
- [ ] Real Android + iOS + browser + native runtime.
- [ ] Concurrency.
- [ ] R8 + packaging.

### Build

- [ ] `BUILD SUCCESSFUL` fresh.
- [ ] No `surfman`, Gradle, Cargo warnings regressions; any accepted warning documented.
- [ ] JS + Wasm + Android + iOS + JVM + shared.
- [ ] iOS macOS.
- [ ] Cargo + Servo.

### Security + hygiene

- [ ] Source + origin + frame + `enableMessageBridge`, no `'*'` leak.
- [ ] `javaScriptEnabled`, `allowFileAccess`, `allowUniversalAccessFromFileUrls`, `allowFileAccessFromFileURLs`, `domStorage`.
- [ ] `onShouldOverrideUrl` not treated as complete security policy unless tested.
- [ ] `file://`, `data:`, `javascript:`, `http`, `https`.
- [ ] No secret in `local.properties`, logs, CI output.
- [ ] `local.properties` + build output ignored.
- [ ] Binary tracking + checksums + per-platform packages.
- [ ] CI + cache + release reproducible.

---

## 10. Mapping perbaikan review

### P1

- F01 `wasmJs`.
- F02 Android + iOS state.
- F03 JS + JVM `javaScriptEnabled`.
- F04 `evaluateJavaScript`.
- F05 navigation.
- F06 bridge + `enableMessageBridge`.
- F17 JS.

### P2

- F07 injection.
- F08 settings.
- F09 zoom.
- F10 scroll.
- F11 file.
- F12 HTML.
- F13 cancellation.
- F14 error.
- F15 Servo `currentUrl`, `loadingState`, `lastError`.
- F16 `stopLoading`.
- F18 threading.
- F19 native safety.
- F20 loader.
- F21 Servo process.
- F22 rendering.

### P3

- F23 binaries.
- F24 CI + Gradle + packaging.
- F25 docs + shared + tests.

---

## 11. Referensi source utama

### Common `servo_webview`

- `servo_webview/src/commonMain/kotlin/ngga/ring/servo_webview/webview/ServoWebView.kt`
- `servo_webview/src/commonMain/kotlin/ngga/ring/servo_webview/webview/WebViewState.kt`
- `servo_webview/src/commonMain/kotlin/ngga/ring/servo_webview/webview/WebViewNavigator.kt`
- `servo_webview/src/commonMain/kotlin/ngga/ring/servo_webview/webview/WebViewTypes.kt`

### Android

- `servo_webview/src/androidMain/kotlin/ngga/ring/servo_webview/webview/ServoWebView.android.kt`
- `servo_webview/src/androidMain/kotlin/ngga/ring/servo_webview/webview/WebViewTypes.android.kt`
- `servo_webview/src/androidMain/AndroidManifest.xml`
- `servo_webview/consumer-rules.pro`

### iOS

- `servo_webview/src/iosMain/kotlin/ngga/ring/servo_webview/webview/ServoWebView.ios.kt`
- `servo_webview/src/iosMain/kotlin/ngga/ring/servo_webview/webview/WebViewTypes.ios.kt`
- `iosApp/iosApp/ContentView.swift`
- `iosApp/iosApp/iOSApp.swift`
- `shared/src/iosMain/kotlin/ngga/ring/servo_webview/MainViewController.kt`

### JVM + native

- `servo_webview/src/jvmMain/kotlin/ngga/ring/servo_webview/webview/ServoWebView.jvm.kt`
- `servo_webview/src/jvmMain/kotlin/ngga/ring/servo_webview/webview/ServoNativeBridge.kt`
- `servo_webview/src/jvmMain/kotlin/ngga/ring/servo_webview/webview/ServoProcessBackend.kt`
- `servo_webview/src/jvmMain/kotlin/ngga/ring/servo_webview/webview/WebViewTypes.jvm.kt`
- `servo_webview/native/src/lib.rs`
- `servo_webview/native/src/bridge.rs`
- `servo_webview/native/src/engine.rs`
- `servo_webview/native/Cargo.toml`
- `servo_webview/native/Cargo.lock`
- `servo_webview/native/build-native.ps1`
- `servo_webview/native/build-native.sh`
- `servo_webview/src/jvmMain/resources/native/windows-x86_64/servo_webview_jni.dll`
- `servo_webview/prebuilt`

### JS + Wasm

- `servo_webview/src/jsMain/kotlin/ngga/ring/servo_webview/webview/ServoWebView.js.kt`
- `servo_webview/src/jsMain/kotlin/ngga/ring/servo_webview/webview/WebViewTypes.js.kt`
- `servo_webview/src/wasmJsMain/kotlin/ngga/ring/servo_webview/webview/ServoWebView.wasmJs.kt`
- `servo_webview/src/wasmJsMain/kotlin/ngga/ring/servo_webview/webview/WebViewTypes.wasmJs.kt`
- `webApp`, `shared`

### Build + docs + CI

- `build.gradle.kts`
- `settings.gradle.kts`
- `servo_webview/build.gradle.kts`
- `shared/build.gradle.kts`
- `androidApp`, `desktopApp`, `webApp`
- `gradle/libs.versions.toml`, `gradle.properties`, `gradle/gradle-daemon-jvm.properties`
- `.gitignore`, `.github/workflows/build-servo-native.yml`, `.github/workflows/publish-library.yml`, `jitpack.yml`
- `README.md`, `servo_webview/README.md`, `LICENSE`

---

## 12. Catatan verifikasi awal

Sudah diverifikasi nyata di environment Windows:

- Full project compile + JVM + Android host + shared test.
- Android debug.
- JS + Wasm compile.
- Servo JNI test pada Servo 0.8.0 prebuilt Windows.
- `document.title`, `1 + 1`, `[1,2]`, object, `undefined`, `return`, rendering `RGBA`, console, bridge, `window.servoWebView`, user script, `onShouldOverrideUrl`, scroll + input + zoom smoke dari test repo.
- Scratch test permanen tidak tersisa.

Separate scratch probe, yang dihapus, mengonfirmasi pada Servo prebuilt:

```text
document.title;             -> null
document.title              -> null
return document.title;      -> Hello Title
1 + 1                       -> null
return 1 + 1;               -> 2
[1,2]                       -> null
return [1,2];               -> [1,2]
return {a:1};               -> {"a":1}
undefined                   -> null
return undefined;           -> null
```

Masih perlu verifikasi lebih lanjut seperti pada inventory + test plan: iOS, Android real, JS/Wasm real, `concurrency`, `multiline` bridge, `scroll` sign, `Stopped`, `rendering`, packaging, stale cache, native pending exception, `format_js_value`, exact Servo 0.8 API availability. Jangan menghapus finding hanya karena build compile.

---

**Siap dijadikan checklist.** Urutan kerja recommended: WP-00 → shared contract → Android/iOS + JVM JNI + prebuilt + JS/Wasm per backend → native safety + packaging → docs + release verification.

---

## 13. Progress implementasi tranche 1

### Applied — shared

- `WebViewState`: `zoom` respects `supportZoom`, including `initialZoom`; `clearError()` resets `lastError` + `loadingState=Idle`.
- `normalizeFilePathToUri`: percent-encodes raw path segments, including spaces, `#`, `?`, `%`, `&`, `'`, Unicode; preserves `X:` drive prefix + `/`; leaves already-formed `file://` URIs unchanged. Relative-path canonicalization remains open.
- `injectBaseUrlIntoHtml`: matching `<head ...>` / `<head\n...>`, case-insensitive; existing `<base...>` matching no longer treats `<basefont>` as `<base>`. Real HTML parsing remains open.
- Common tests added for encoding, `<head>`, `<basefont>`, zoom, `clearError`.

### Applied — Android

- `key(state, navigator)` recreates view + re-runs content + rewires controller; controller holder keyed; view recreation on `state` replacement + `navigator`.
- `scrollBy`, `scrollTo` use `window.scrollBy`, `window.scrollTo` CSS pixels when JS enabled; native view scrolling fallback when JS disabled.
- `onPageFinished` zoom reapply checks `supportZoom`; `setInitialScale` + `setZoom` checks retained.
- Build `compileAndroidMain`, host tests, app debug passed; real Android test pending.

### Applied — iOS

- `key(state, navigator)`, keyed controller holder, `navigationDelegate`, message + console handlers, view recreate + content + rewire.
- `didFinishNavigation` zoom reapply checks `supportZoom`.
- Build `compileKotlinIosArm64` passed on Windows; real iOS + rendering test pending.

### Applied — JVM Servo JNI / Kotlin

- `initialZoom` respects `supportZoom`.
- `onShouldOverrideUrl != null` restarts JNI engine when interception availability changes.
- `onUrlChanged` no longer exposes complete inline HTML `data:` URLs; uses `WebViewContent.Html.baseUrl`; filters `data:`.
- `onLoadStatusChanged`: `Complete` + `Stopped` no longer overwrite `Error`; `Finished` only if `lastError == null`; new `Started` clears `lastError`.
- `format_js_value` **Rust source**: JSON output + JSON string escaping; recursive arrays + objects; `Undefined` separate; JSON `null`; non-finite number → `null`; `Undefined`, `Null`, `Boolean`, `Number`, `String`, `Array`, `Object`; DOM references return `null`, not custom debug output. `JSValue::Element`, `ShadowRoot`, `Frame`, `Window`. `Undefined` `notify_js_result(None,None)`.
- `inject_base_url_into_html` **Rust source**: finds `<head>`, `<head ...>`, `<head\n...>`; existing `<base...>` checks tag boundary.

### Applied — Servo prebuilt

- `evaluateJavaScript` **expression + body evaluation**:
  - expression `document.title`, `document.title;`, `1 + 1`, `[1,2]`, `({a:1})`, assignment + statement sequence;
  - inner `eval`, source passed as JSON-escaped string, not concatenated JS source;
  - raw body `return ...`;
  - `window.x=2; return window.x;`;
  - scratch verification output `document.title` title, `1 + 1` `2`, object / array, `let`, return body;
  - empty script `null`, cancellation + error propagation still incomplete.
- `executeSyncRawOrThrow`, `executeSyncRaw`, `executeEvaluation`.
- **Not** changed to full JSON contract. Objects + arrays are WebDriver values; output still not uniformly JSON string across Android + iOS + JNI + prebuilt.

### Applied — JS

- `window.addEventListener("message")` checks `enableMessageBridge`, `event.source === iframe.contentWindow`, `__servoWebViewMsg`, payload; removes unrelated window acceptance.
- `error` event + `load` state + `lastError` + `progress`.
- Browser `sandbox=""` for `javaScriptEnabled=false`, remove sandbox when enabled.
- Cleanup `error` listener.
- Fixed reload safe call.
- Console, navigation interception, `mimeType`, `encoding`, document-start + `loadUrl` bridge remain open.

### Applied — WasmJS / docs

- `wasmJs` no longer pretends to render a working `<iframe>`; explicitly unsupported placeholder; `currentWebEngineName=WasmJS (unsupported)`.
- Corrected root `README`, `servo_webview/README`, `ServoWebView` KDoc.
- **`currentWebEngineType` still returns `WEB_IFRAME`, so Wasm remains F01 open, not claimed done.**

### Not applied / remaining

- F01 actual WasmJS iframe.
- F03 JVM `javaScriptEnabled` engine disabling. Servo 0.8 inspected `Preferences`: no clear page-JS-disabled preference found. JS sandbox implemented. Android + iOS already supported.
- F04 full JSON + error + undefined + expression contract not applied to all backends; Android JSON output not normalized to contract; iOS conversion not added; Servo `Undefined`, DOM serialization; prebuilt return shape.
- F07 injection-time JVM + JS + Android document-start.
- F08 remaining settings.
- F11 already-formed `file://` percent-encoding + relative-path canonicalization; case handling; platform-native canonicalization.
- F12 real HTML parser.
- F13 cancellation removal + native cancellation.
- F18 Android + iOS main-thread marshaling + concurrent test.
- F19 native FFI lock + JNI exception hygiene.
- F20 cache + loader.
- F21 full process + session + error + screenshot hardening.
- Packaging + CI + Gradle + docs + test expansion.

### Build evidence tranche 1

- `BUILD SUCCESSFUL`: `.\gradlew.bat :servo_webview:jvmTest :servo_webview:testAndroidHostTest :servo_webview:compileKotlinIosArm64 :servo_webview:compileKotlinJs :servo_webview:compileKotlinWasmJs :shared:jvmTest :shared:testAndroidHostTest :androidApp:assembleDebug --console=plain --rerun-tasks`
- All scratch test files removed.
- `cargo fmt --check` executes but repository has formatting diffs + existing diffs; not applied globally.
- `cargo check --release` **blocked** because `link.exe` / MSVC Build Tools not found.
- Rust syntax checks + isolated metadata checks possible, but **native `servo_webview_jni` not rebuilt**; checked-in Windows DLL was not replaced. Runtime JVM tests used existing native library.

## 14. Progress implementasi tranche 2

### F01 WasmJS + JS

- **F01 WasmJS actual iframe implemented**, replacing unsupported placeholder. Rendering + `loadUrl`, `loadHtml`, `loadFile`, reload + stop + back/forward + scroll + zoom + user scripts + conditional `evaluateJavaScript`, message + console + navigation checks + state + disposal, as far as verified by Kotlin Wasm compile + browser smoke + full-web test.
- Real Wasm test blocker `runBlocking` removed from common test; `evaluateJavaScriptAsync` test moved to JVM. `compileTestKotlinWasmJs` passes.
- **Remaining:** document-start for arbitrary `loadUrl`, in-page navigation interception, cross-origin injection + reading, `additionalHttpHeaders`, arbitrary `mimeType`, `encoding`, full HTTP error + accurate canGoBack/canGoForward, precise `AT_DOCUMENT_START` + `AT_DOCUMENT_END` ordering, pinch + rendering extras.
- JS robust console shim per-argument handling + `undefined`, `null`, object + array, cyclic + BigInt + throwing conversion; console shim conditional `onConsoleMessage`; `origin` + `source` checks incl `"null"`; `sandbox`, `enableMessageBridge`, `error`, `srcdoc`.
- **JS + Wasm `AT_DOCUMENT_START`.** JS `loadHtml` injects `AT_DOCUMENT_START` user scripts + conditional console + bridge at document start; avoids duplicate `load` injection. `AT_DOCUMENT_START` for `loadUrl`, `loadFile`, arbitrary in-page navigation remains impossible without native hooks.
- Console shim robust insertion preserves leading `<!DOCTYPE ...>`.
- `rendering` not implemented.
- Docs corrected Wasm no longer explicitly unsupported; now marked **partial / limited**.

### Android

- **F07 Android `AT_DOCUMENT_START`.** `androidx.webkit:webkit:1.15.0`; `WebViewCompat.addDocumentStartJavaScript`, `WebViewFeature.DOCUMENT_START_SCRIPT`, `allowedOriginRules=setOf("*")`, bridge + user script + order; fallback `onPageStarted`; no duplicate; `addUserScript`. `AT_DOCUMENT_END` unchanged.
- **F18 Android.** `dispatchToAndroidMain`, `Handler(Looper.getMainLooper())`, `Looper.myLooper`, main-thread `loadUrl`, `loadHtml`, `loadFile`, reload + stop + back + forward + zoom + scroll + `addUserScript`, `evaluateJavaScript`, `onResult`. iOS remains.
- Android compile + test. Real Android pending.

### iOS

- **`supportZoom`.** CSS zoom replaced with native `WKWebView.pageZoom`; no double scaling. `setZoom`, `initialZoom`, `didFinish`, `supportZoom`, `clampZoom`; `scrollView.pinchGestureRecognizer` `enabled=supportZoom`; `scrollView.zoomScale` + `minimumZoomScale` + `maximumZoomScale` + `bouncesZoom` not used. `supportZoom=false` blocks `setZoom`, initial, reapply, pinch. Runtime pinch + viewport test pending.
- `scrollView` + `rendering`.
- `mediaPlaybackRequiresUserGesture` -> `WKWebViewConfiguration.mediaTypesRequiringUserActionForPlayback`, `WKAudiovisualMediaTypeAll`, `WKAudiovisualMediaTypeNone`, `WKAudiovisualMediaTypeAudio`, `WKAudiovisualMediaTypeVideo`, `WKAudiovisualMediaTypes`; `mediaTypesRequiringUserActionForPlayback` applied; `allowsInlineMediaPlayback=true`.
- **`allowFileAccess`.** Blocks controller `loadFile`, `loadFileURL`, `loadUrl(file://)` when false; no verified WKWebView read restriction; page-initiated + loaded content + file base + reload/history + redirects remain. `loadFileURL(allowingReadAccessToURL)`.
- `domStorageEnabled` explicitly unsupported; `WKWebsiteDataStore`, `nonPersistentDataStore`, `defaultDataStore`, `WKWebsiteDataStore.default` alternatives not assumed. `domStorageEnabled=false` not enforceable; only verified `domStorage`.
- `allowUniversalAccessFromFileUrls` explicitly unsupported; no verified WKWebView configuration origin policy.
- **Attempted `mimeType` + `encoding`.** `WKWebView.loadData`, `WKWebView.loadHTMLString`, `mimeType`, `characterEncodingName`, `MIMEType`, `NSData`, `NSData.dataWithBytes`, `NSData.dataWithBytesNoCopy`, `NSData.create`, `kotlinx.cinterop.toNSData`, `NSData.createWithBytes`, `NSData.dataWithBytes`, `ByteArray.toNSData`, `memcpy`, `CPointer`, `UInt8Var`, `pinned`, `addressOf`, `usePinned`; could not create owning NSData using verified Kotlin/Native constructor in this environment. **Reverted attempted loadData patch; preserved UTF-8 `loadHTMLString`. `mimeType`, `encoding`, `injectBaseUrlIntoHtml`, `baseUrl` MIME handling remain; baseURL native already supports base URL.**
- **Robust console shim** per-argument render + undefined + null + object + array + cyclic + BigInt + symbol + function + throwing conversion + original console; multiline; source check.
- Console `renderArgs`, `safeToString`, `stringifyArg`.
- Kotlin/Native compile passed. iOS runtime test pending.

### Servo JNI + prebuilt

- `enableMessageBridge`. Servo prebuilt drain checks `state.settings.enableMessageBridge`; Servo JNI `BridgeDelegate.enable_message_bridge`, construction `EngineConfig.enable_message_bridge`, `show_console_message` `MESSAGE_BRIDGE_PREFIX` only routes when true; forged page `__SERVO_WEBVIEW_MSG__` no longer hijacked when disabled; console otherwise forwarded.
- **Multiline transport.** Servo prebuilt `M:` / `C:` transport percent-encodes (`encodeURIComponent`); Kotlin `URLDecoder`; no `split('\n')` truncation; embedded `\n`, `M:`, `C:`, `|`, `\r`, Unicode safe. Message + console `renderArgs`.
- Console `renderArgs`, `safeToString`, `stringifyArg`, per-argument + multiline + undefined + null + object + array + cyclic + BigInt + symbol + function + throwing.
- `format_js_value`, `json_string`, JSON object + array + string + number + boolean + `Undefined`, `Null`, `Number`, `Boolean`, `String`, `Array`, `Object`, `ShadowRoot`, `Frame`, `Window`, `Element`.
- `onShouldOverrideUrl`, `enableMessageBridge`.
- `evaluateJavaScript`, `executeEvaluation`, `return`, expression.
- `injectBaseUrlIntoHtml`, `inject_base_url_into_html`.

### `evaluateJavaScriptAsync`

- `WebViewNavigator`, `suspendCancellableCoroutine`, `invokeOnCancellation`, `pendingActions.remove`, `action`, `dispatch`.
- Cancelled **pending-before-attach** action no longer runs. Side effects already dispatched + result delivery + native JS cancellation remain; `jsCallbacks`, `requestId`, `rendering`, `suspend`, `resume`, `isActive`.
- JVM `evaluateJavaScriptAsync` tests + `runBlocking`.
- Common test adjusted `runBlocking`, `kotlinx.coroutines.runBlocking`, `evaluateJavaScriptAsync`, Wasm.

### Build + packaging

- CI `hashFiles`, `Cargo.lock`, `Cargo.toml`, `native/src/**`, `matrix.target`, `runner.os`, cache `key` updated `build-servo-native` + `publish-library`.
- **Not** applied `.gitattributes` / LFS; no binary migration.
- Not complete F23 + F24.

### Verification tranche 2

- Kotlin `BUILD SUCCESSFUL` across JVM + Android + iOS + JS + Wasm + shared + Android app; periodic tests + `compileTestKotlinWasmJs`.
- Kotlin Wasm runtime smoke test; no scratch repo file.
- `cargo fmt` checked parsing but not `cargo check`. **Native rebuild + test remains blocked:** no MSVC `link.exe`, no Windows SDK `kernel32.lib`, `ntdll.lib`, `userenv.lib`, `ws2_32.lib`, `dbghelp.lib`, `synchronization.lib`; bundled `rust-lld` alone insufficient. `rust-lld`, `rustup`, `VsDevCmd`, `winget`, `MSVC`, `VC.Tools`, Windows SDK, `servo_webview:buildServoNative`.
- `cargo check` with `RUSTFLAGS` `-C linker=rust-lld`, `-C linker-flavor=lld-link` failed only/first at missing Windows `.lib`, but no complete type check.
- Checked-in `servo_webview_jni.dll` **not replaced**. Runtime JVM uses old native binary. New Servo JNI changes require `buildServoNative` / CI rebuild.

### Still open (honest)

F03 JVM `javaScriptEnabled` cannot be mapped to verified Servo 0.8 API. F07 Servo JNI + prebuilt document-start. F07 arbitrary `AT_DOCUMENT_START`, `AT_DOCUMENT_END`. F08 remaining `mimeType`, `encoding`, `domStorageEnabled`, `allowFileAccess`, `allowUniversalAccessFromFileUrls`, `additionalHttpHeaders`, `mediaPlaybackRequiresUserGesture`, `userAgent`, `backgroundColor`, `baseUrl`, `javaScriptEnabled`. F04 full JSON + error + `undefined` + cancellation across all. F05 in-page + rendering + native interception. F11 `file://`, `FILE://`, relative, UNC + percent + canonicalization. F12 real parser. F18 iOS + concurrency. F19 full research available from subagent; no native patch applied. F20 cache + packaging. F21 process + screenshots + rendering. F23 + F24 + F25. **No claim that seluruhnya has been completed.**
