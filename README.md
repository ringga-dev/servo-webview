# ServoWebView

**Kotlin Multiplatform + Compose Multiplatform inline webview** (`io.github.ringga-dev:servo_webview`) with per-platform rendering + Compose overlays.

Cross-platform `ServoWebView`, `WebViewState`, `WebViewNavigator`, `rememberWebViewState`, `rememberWebViewStateWithHtml`, `rememberWebViewStateWithFile`, `rememberWebViewNavigator`. Content can be remote URL, inline HTML, or local file. Android + iOS + JVM + JS + WasmJS targets are supported **with per-platform limits**; not every browser engine exposes identical document-start + navigation + injection + encoding + storage capabilities.

## Platform engines

| Target | Engine | Status / notes |
|---|---|---|
| **Android** | `android.webkit.WebView` | OS webview; `rendering`, URL + HTML + file, `window.servoWebView`, console + navigation + user scripts + conditional `AT_DOCUMENT_START`, CSS scroll + zoom. `mimeType`, `encoding`, `baseUrl`, `additionalHttpHeaders`, `domStorage`, `allowFileAccess`, `javaScriptEnabled`, `rendering` are honored where Android supports them. |
| **iOS** | `WebKit.WKWebView` | `WKWebView`, URL + HTML + file, `WKScriptMessageHandler`, `WKUserScript`, navigation + conditional `AT_DOCUMENT_START`, `pageZoom`, console + `rendering`. UTF-8 `loadHTMLString`; several `mimeType`, `encoding`, `domStorage`, `allowUniversalAccessFromFileUrls`, `rendering` options remain unsupported. |
| **JVM Desktop** | Embedded **Servo Browser Engine `v0.8.0`** | JNI + prebuilt runtime; conditional. Servo rendering, `evaluateJavaScript`, console, navigation + conditional `AT_DOCUMENT_START`, `Undefined`. Prebuilt fallback `servoshell`. |
| **JS** | HTML `<iframe>` | Browser iframe + rendering + conditional JS + bridge + console + navigation + `rendering`; cross-origin + document-start + arbitrary content limits. |
| **WasmJS** | HTML `<iframe>` | Basic iframe + rendering + conditional JS + bridge + console + navigation + `rendering`; cross-origin + document-start + arbitrary MIME + full HTTP + history limits. |

**Detailed accurate matrix:** [`servo_webview/CAPABILITY_MATRIX.md`](./servo_webview/CAPABILITY_MATRIX.md).
**Known issues + roadmap:** [`develop/plan/servo-webview-full-repair-plan.md`](./develop/plan/servo-webview-full-repair-plan.md).
**Full API:** [`servo_webview/README.md`](./servo_webview/README.md).
**Release `v0.1.1` plan:** [`develop/plan/servo-webview-release-v0.1.1-plan.md`](./develop/plan/servo-webview-release-v0.1.1-plan.md).

> Do not treat common API acceptance as proof that every option is implemented on every target. See capability matrix + `F01–F25` partial status.

## Features

- Compose inline rendering + Compose overlays.
- `rememberWebViewState`, `rememberWebViewStateWithHtml`, `rememberWebViewStateWithFile`, `rememberWebViewNavigator`.
- `loadUrl`, `loadHtml`, `loadFile`, `reload`, `stopLoading`, `goBack`, `goForward`.
- `setZoom`, `scrollBy`, `scrollTo`, `supportZoom`, `initialZoom`, `clampZoom`, `WEBVIEW_MIN_ZOOM`, `WEBVIEW_MAX_ZOOM`.
- `navigator.injectScript`, `navigator.addUserScript`, `navigator.evaluateJavaScript`, `navigator.evaluateJavaScriptAsync`, `navigator.injectScript`, `WebViewUserScript`, `AT_DOCUMENT_START`, `AT_DOCUMENT_END`.
- `window.servoWebView.postMessage`, `onMessage`.
- `onConsoleMessage`, `ConsoleLevel`, `WebViewConsoleMessage`.
- `onShouldOverrideUrl`, `onCreated`, `onDispose`.
- `WebViewSettings`: `javaScriptEnabled`, `domStorageEnabled`, `allowFileAccess`, `allowUniversalAccessFromFileUrls`, `userAgent`, `supportZoom`, `initialZoom`, `mediaPlaybackRequiresUserGesture`, `backgroundColorArgb`, `enableMessageBridge`, `userScripts`.
- `WebViewContent`, `WebViewContent.Url`, `WebViewContent.Html`, `WebViewContent.File`, `additionalHttpHeaders`, `baseUrl`, `mimeType`, `encoding`.
- `WebViewState`, `currentUrl`, `pageTitle`, `loadingState`, `progress`, `lastError`, `clearError`, `canGoBack`, `canGoForward`, `isLoading`, `zoom`, `engineType`, `engineName`.
- Platform rendering verified separately per target.

## Quick start

```kotlin
@Composable
fun BrowserScreen() {
    val state = rememberWebViewState("https://servo.org")
    val navigator = rememberWebViewNavigator()

    Box(Modifier.fillMaxSize()) {
        ServoWebView(
            state = state,
            navigator = navigator,
            modifier = Modifier.fillMaxSize(),
            onMessage = { message -> println("JS -> Kotlin: $message") },
            onConsoleMessage = { console -> println("${console.level}: ${console.message}") },
            onShouldOverrideUrl = { url -> url.startsWith("https://blocked.example") },
        )

        // Compose UI overlays can be rendered on top.
    }
}
```

**Result contract:** `evaluateJavaScript` currently returns platform-specific `String?`, **not** unified JSON. Check per-platform output + errors. `evaluateJavaScriptAsync` cancellation doesn't cancel scripts already dispatched.

```kotlin
navigator.loadUrl("https://example.com")
navigator.loadHtml("<h1>Hello</h1>", baseUrl = "https://example.com/")
navigator.loadFile("/tmp/index.html") // platform file path or file:// URI
navigator.injectScript("console.log('hello')")
navigator.addUserScript("window.__app = true;", ScriptInjectionTime.AT_DOCUMENT_START)
navigator.evaluateJavaScript("document.title") { result -> println(result) }
```

Page message:

```html
<script>
  window.servoWebView.postMessage("hello from page");
  window.servoWebView.postMessage({ type: "event", value: 1 });
</script>
```

## Installation

### Version `v0.1.1`

```kotlin
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("io.github.ringga-dev:servo_webview:0.1.1")
        }
    }
}
```

Replace `0.1.1` with `0.1.0` for `v0.1.0`, or use a **release-candidate version** only if published.

### JitPack

```kotlin
maven("https://jitpack.io")
implementation("com.github.ringga-dev:servo-webview:v0.1.1")
```

JitPack can build Kotlin artifacts, but **source checkout doesn't include gitignored `servo_webview/prebuilt/` or native JNI outputs**. Provision matching runtime artifacts or use a packaged release. `jitpack.yml` does not rebuild all Servo native runtimes.

### GitHub Packages + Maven Central

`io.github.ringga-dev`, `servo_webview`, `0.1.1`. Release workflow `.github/workflows/publish-library.yml`. See `servo_webview/README.md`.

## Native runtime

### JVM Servo

Matching native runtime is required:

- `servo_webview_jni.dll`, `libservo_webview_jni.so`, `libservo_webview_jni.dylib`.
- `servo_webview/src/jvmMain/resources/native/<platform>/`.
- `servo_webview/prebuilt/<platform>/`.
- `servo.native.path`, `SERVO_NATIVE_PATH`, `servo.bin.path`, `SERVO_BIN_PATH`.
- `Servo.app`, `servoshell`, `servoshell.exe`.
- `windows-x86_64`, `linux-x86_64`, `linux-aarch64`, `macos-x86_64`, `macos-aarch64`.
- `MissingServoBanner` when no runtime can be loaded.

Optional native rebuild:

```powershell
.\gradlew.bat :servo_webview:buildServoNative
```

```bash
./gradlew :servo_webview:buildServoNative
```

Native rebuild needs **JDK**, **Rust**, Servo build dependencies, **MSVC + Windows SDK on Windows**, Xcode Command Line Tools on macOS, or appropriate Linux libraries. Cargo `servo`, `jni`, `rustls`, `url`, `dpi`, `euclid`, `webrender_api`, `log`.

### Provisioning check

- `git check-ignore -v servo_webview/prebuilt/... servo_webview/src/jvmMain/resources/native/...`
- `git ls-files servo_webview/prebuilt servo_webview/src/jvmMain/resources/native`
- Verify matching **OS + architecture + Servo `v0.8.0`** + checksum + license + source notices.

## Running locally

Requirements: **JDK 21** (Gradle toolchain; local JDK 23 observed but toolchain resolves JDK 21), Android SDK + accepted licenses, Kotlin + Compose, optional iOS Xcode on macOS, optional Servo runtime.

```powershell
.\gradlew.bat :desktopApp:run
.\gradlew.bat :androidApp:assembleDebug
.\gradlew.bat :webApp:wasmJsBrowserDevelopmentRun
.\gradlew.bat :webApp:jsBrowserDevelopmentRun
```

```bash
./gradlew :desktopApp:run
./gradlew :androidApp:assembleDebug
./gradlew :webApp:wasmJsBrowserDevelopmentRun
./gradlew :webApp:jsBrowserDevelopmentRun
```

**iOS:** open `iosApp` in Xcode on macOS + run. `MainViewController`, `ContentView`, `iOSApp`, `Shared`, `iosSimulatorArm64`, `iosArm64`.

## Testing

```powershell
.\gradlew.bat `
  :servo_webview:jvmTest `
  :servo_webview:testAndroidHostTest `
  :shared:jvmTest `
  :shared:testAndroidHostTest `
  :servo_webview:compileKotlinJs `
  :servo_webview:compileKotlinWasmJs `
  :servo_webview:compileKotlinIosArm64 `
  :androidApp:assembleDebug `
  --console=plain
```

```bash
./gradlew :servo_webview:jvmTest :shared:jvmTest
./gradlew :servo_webview:testAndroidHostTest :shared:testAndroidHostTest
./gradlew :shared:iosSimulatorArm64Test
```

```bash
cd servo_webview/native
cargo check --release
cargo test --release
cargo clippy --all-targets --all-features -- -D warnings
cargo fmt --check
```

**Real test matrix:** Android emulator + device + R8; iOS simulator + device + Xcode; Servo rebuilt JNI + prebuilt; Chromium + Firefox + WebKit + JS + Wasm; concurrency + disposal + packaging consumer. Compilation `BUILD SUCCESSFUL` alone is insufficient.

## Security

- `onShouldOverrideUrl`, `origin`, `source`, `sandbox`.
- `javaScriptEnabled`, `enableMessageBridge`, `allowFileAccess`, `allowUniversalAccessFromFileUrls`, `mimeType`.
- Never inject untrusted HTML + scripts without CSP + navigation + `origin` policy.
- Keep `SIGNING_KEY`, `SIGNING_PASSWORD`, `CENTRAL_PORTAL_*`, `GITHUB_TOKEN`, `local.properties`, `github-release-secrets.txt`, `.env`, generated scratch + secrets out of commits + logs.
- See [`SECURITY.md`](./SECURITY.md).

## Contributing

Contributions welcome. Read [`CONTRIBUTING.md`](./CONTRIBUTING.md), [`CODE_OF_CONDUCT.md`](./CODE_OF_CONDUCT.md), [`CHANGELOG.md`](./CHANGELOG.md), [`LICENSE`](./LICENSE), [`THIRD_PARTY_NOTICES.md`](./THIRD_PARTY_NOTICES.md).

Please keep changes per-platform + shared-contract tested; update docs + capability matrix; no generated `kotlin-js-store`, `build`, `.gradle`, `.kotlin`, `native/target`, scratch.

## License

ServoWebView is licensed under **Mozilla Public License Version 2.0 (MPL-2.0)**. See [`LICENSE`](./LICENSE). Package POM license `Mozilla Public License Version 2.0`, `https://www.mozilla.org/en-US/MPL-2.0/`.

**Source Code Form notice:**

```text
This Source Code Form is subject to the terms of the Mozilla Public
License, v. 2.0. If a copy of the MPL was not distributed with this
file, You can obtain one at https://mozilla.org/MPL/2.0/.
```

### Third-party

Servo + packaged `prebuilt` runtimes + native dependencies + AndroidX + Kotlin + Compose + Cargo + JS dependencies retain their own licenses + copyright + NOTICE obligations. Don’t relicense bundled binaries. If native runtimes are shipped, retain Servo `license.html`, upstream `COPYING`, `LICENSE`, `NOTICE`, FFmpeg + MoltenVK + FreeType + Unicode + fonts + resources notices + **corresponding source + written offer obligations** where applicable. See [`THIRD_PARTY_NOTICES.md`](./THIRD_PARTY_NOTICES.md).

## ☕ Donasi

Jika library ini membantu proyek Anda, dukung pengembangan dengan mentraktir kopi:

**[Trakteer Saya](https://trakteer.id/ringga_dev/gift)**

👉 https://trakteer.id/ringga_dev/gift
