# ServoWebView

Cross-platform inline **WebView** library for **Kotlin Multiplatform** and **Compose Multiplatform** (`io.github.ringga-dev:servo_webview`) with per-platform browser engines and native support for **Compose UI overlays**.

[![License: MPL 2.0](https://img.shields.io/badge/License-MPL_2.0-brightgreen.svg)](./LICENSE)
[![Kotlin Multiplatform](https://img.shields.io/badge/Kotlin-Multiplatform-7F52FF.svg)](https://kotlinlang.org/docs/multiplatform.html)
[![Compose Multiplatform](https://img.shields.io/badge/Compose-Multiplatform-4285F4.svg)](https://www.jetbrains.com/compose-multiplatform/)

---

## Platform Support & Engines

| Target | `WebEngineType` | `engineName` | Underlying Engine & Highlights |
| --- | --- | --- | --- |
| **Android** | `ANDROID_WEBVIEW` | `"Android WebView"` | `android.webkit.WebView` via `AndroidView`, URL / HTML / `file://`, JS bridge (`window.servoWebView`), user scripts (`WebViewCompat` `DOCUMENT_START_SCRIPT` + fallback), console & URL interception, ProGuard/R8 consumer rules |
| **iOS** | `IOS_WKWEBVIEW` | `"Apple WKWebView"` | `WebKit.WKWebView` via `UIKitView`, URL / HTML / `file://`, `WKScriptMessageHandler`, `WKUserScript`, console forwarding, `pageZoom`, navigation policy |
| **JVM (Desktop)** | `SERVO` | `"Servo Browser Engine"` | Embedded **Servo Browser Engine (`v0.8.0`)** via in-process Rust JNI (`servo_webview_jni`) with `Canvas` rendering & prebuilt `servoshell` fallback (`windows-x86_64`, `linux-x86_64`, `macos-aarch64`, `macos-x86_64`) |
| **Web (JS)** | `WEB_IFRAME` | `"Browser WebView"` | HTML `<iframe>` integration with `src` / `srcdoc`, `window.servoWebView.postMessage`, zoom, and scroll (subject to browser same-origin policy) |
| **Web (Wasm)** | `WEB_IFRAME` | `"Browser WebView"` | Basic HTML `<iframe>` integration with `src` / `srcdoc`, JS bridge, zoom, and scroll (subject to browser same-origin policy) |

> See [servo_webview/CAPABILITY_MATRIX.md](./servo_webview/CAPABILITY_MATRIX.md) for the exact per-platform capability breakdown.

---

## Features

- **Unified Compose API**: Drop `ServoWebView(...)` into any `Box`, `Column`, or layout and layer Compose UI overlays directly on top.
- **Multiple Content Sources**: Load remote URLs (`rememberWebViewState`, `navigator.loadUrl`), inline HTML (`rememberWebViewStateWithHtml`, `navigator.loadHtml`), or local files (`rememberWebViewStateWithFile`, `navigator.loadFile`).
- **Bidirectional JavaScript Interop**:
  - Inject persistent scripts via `WebViewSettings.userScripts` or `navigator.addUserScript(...)` (`AT_DOCUMENT_START` / `AT_DOCUMENT_END`).
  - Execute one-shot JS with `navigator.evaluateJavaScript(...)`, `navigator.injectScript(...)`, or `suspend navigator.evaluateJavaScriptAsync(...)`.
  - Send messages from web pages to Kotlin via `window.servoWebView.postMessage(...)` -> `onMessage`.
- **Navigation, Viewport & Lifecycle Controls**: `reload`, `stopLoading`, `goBack`, `goForward`, `setZoom` (`0.25f..5.0f`), `scrollBy`, `scrollTo`.
- **Observability & Interception**: Reactive `WebViewState` (`currentUrl`, `pageTitle`, `loadingState`, `isLoading`, `progress`, `zoom`, `canGoBack`, `canGoForward`, `lastError`), plus `onConsoleMessage` and `onShouldOverrideUrl`.

---

## Installation

### 1. Maven Central / GitHub Packages

Add the dependency to your `commonMain` source set in `build.gradle.kts`:

```kotlin
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("io.github.ringga-dev:servo_webview:0.1.1")
        }
    }
}
```

### 2. JitPack

Add JitPack to `settings.gradle.kts`:

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}
```

Then add the dependency in `commonMain`:

```kotlin
implementation("com.github.ringga-dev:servo-webview:v0.1.1")
```

> **Note (JitPack & Desktop JVM):** JitPack builds Kotlin artifacts from source, while gitignored native runtimes (`servo_webview/prebuilt/` and `servo_webview/src/jvmMain/resources/native/`) are not in a raw source checkout. For Desktop JVM, either use the Maven Central / GitHub Packages / GitHub Release artifacts (which bundle native JNI binaries), let `ServoNativeLoader` download the matching release binary automatically, or provision a local build via `:servo_webview:buildServoNative`.

### 3. Local Maven (`mavenLocal()`)

1. Publish the library locally from this repository:
   ```bash
   ./gradlew :servo_webview:publishToMavenLocal
   ```
2. Add `mavenLocal()` to `settings.gradle.kts` in your consuming project, then add:
   ```kotlin
   implementation("io.github.ringga-dev:servo_webview:0.1.1")
   ```

> **Note (Android):** `servo_webview` already declares `<uses-permission android:name="android.permission.INTERNET" />` in its library manifest, which merges automatically into your app manifest.

---

## Code Samples

### 1. Basic Browser with Navigation Bar & Compose Overlay

```kotlin
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ngga.ring.servo_webview.webview.ServoWebView
import ngga.ring.servo_webview.webview.rememberWebViewNavigator
import ngga.ring.servo_webview.webview.rememberWebViewState

@Composable
fun BrowserScreen() {
    val state = rememberWebViewState(url = "https://servo.org")
    val navigator = rememberWebViewNavigator()
    var addressInput by remember { mutableStateOf("https://servo.org") }

    LaunchedEffect(state.currentUrl) {
        state.currentUrl?.let { addressInput = it }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TextButton(onClick = { navigator.goBack() }, enabled = state.canGoBack) {
                Text("<")
            }
            TextButton(onClick = { navigator.goForward() }, enabled = state.canGoForward) {
                Text(">")
            }
            TextButton(onClick = { navigator.reload() }) {
                Text("Reload")
            }
            OutlinedTextField(
                value = addressInput,
                onValueChange = { addressInput = it },
                singleLine = true,
                label = { Text(state.pageTitle ?: state.engineName) },
                modifier = Modifier.weight(1f),
            )
            Button(onClick = { navigator.loadUrl(addressInput) }) {
                Text("Go")
            }
        }

        if (state.isLoading) {
            LinearProgressIndicator(
                progress = { state.progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            ServoWebView(
                state = state,
                navigator = navigator,
                modifier = Modifier.fillMaxSize(),
            )

            // Compose overlay directly above the WebView
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f),
                shape = RoundedCornerShape(16.dp),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp),
            ) {
                Text(
                    text = state.engineName,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}
```

### 2. Loading Inline HTML & Local Files

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ngga.ring.servo_webview.webview.ServoWebView
import ngga.ring.servo_webview.webview.rememberWebViewNavigator
import ngga.ring.servo_webview.webview.rememberWebViewStateWithFile
import ngga.ring.servo_webview.webview.rememberWebViewStateWithHtml

@Composable
fun InlineHtmlSample() {
    val state = rememberWebViewStateWithHtml(
        html = """
            <!DOCTYPE html>
            <html>
              <body style="font-family: sans-serif; padding: 24px;">
                <h1>Hello from ServoWebView</h1>
                <button onclick="window.servoWebView.postMessage('clicked!')">
                  Send Message to Kotlin
                </button>
              </body>
            </html>
        """.trimIndent(),
        baseUrl = "https://example.local/",
    )

    ServoWebView(
        state = state,
        modifier = Modifier.fillMaxSize(),
        onMessage = { message ->
            println("Received from JS: $message")
        },
    )
}

@Composable
fun LocalFileSample(path: String) {
    val state = rememberWebViewStateWithFile(filePath = path)
    val navigator = rememberWebViewNavigator()

    ServoWebView(
        state = state,
        navigator = navigator,
        modifier = Modifier.fillMaxSize(),
    )
}
```

### 3. JavaScript Evaluation, User Scripts & Console Forwarding

```kotlin
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ngga.ring.servo_webview.webview.*

@Composable
fun JavaScriptInteropSample() {
    val scope = rememberCoroutineScope()
    val navigator = rememberWebViewNavigator()
    var lastJsResult by remember { mutableStateOf<String?>(null) }

    val settings = remember {
        WebViewSettings(
            javaScriptEnabled = true,
            enableMessageBridge = true,
            userScripts = listOf(
                WebViewUserScript(
                    source = "console.log('Injected at document start');",
                    injectionTime = ScriptInjectionTime.AT_DOCUMENT_START,
                ),
            ),
        )
    }

    val state = rememberWebViewState(
        url = "https://example.com",
        settings = settings,
    )

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = {
                scope.launch {
                    lastJsResult = navigator.evaluateJavaScriptAsync("document.title")
                }
            }) {
                Text("Read Title")
            }

            Button(onClick = {
                navigator.injectScript("document.body.style.backgroundColor = '#f5f5f5';")
            }) {
                Text("Inject CSS")
            }

            lastJsResult?.let { Text("Result: $it") }
        }

        ServoWebView(
            state = state,
            navigator = navigator,
            modifier = Modifier.weight(1f).fillMaxSize(),
            onMessage = { payload ->
                println("JS -> Kotlin: $payload")
            },
            onConsoleMessage = { console ->
                println("[${console.level}] ${console.message}")
            },
        )
    }
}
```

### 4. URL Interception, Zoom, Scrolling & Error Handling

```kotlin
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ngga.ring.servo_webview.webview.*

@Composable
fun AdvancedControlsSample() {
    val settings = remember {
        WebViewSettings(
            userAgent = "ServoWebViewDemo/1.0",
            supportZoom = true,
            initialZoom = 1.0f,
            domStorageEnabled = true,
            allowFileAccess = true,
            mediaPlaybackRequiresUserGesture = false,
            backgroundColorArgb = 0xFFFFFFFF,
        )
    }
    val state = rememberWebViewState(
        url = "https://servo.org",
        additionalHttpHeaders = mapOf("X-Custom-Header" to "ServoWebView"),
        settings = settings,
    )
    val navigator = rememberWebViewNavigator()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = { navigator.setZoom((state.zoom + 0.25f).clampZoom()) }) {
                Text("Zoom +")
            }
            Button(onClick = { navigator.setZoom((state.zoom - 0.25f).clampZoom()) }) {
                Text("Zoom -")
            }
            Button(onClick = { navigator.scrollBy(0, 300) }) {
                Text("Scroll Down")
            }
            Button(onClick = { navigator.scrollTo(0, 0) }) {
                Text("Top")
            }
        }

        state.lastError?.let { error ->
            Surface(color = MaterialTheme.colorScheme.errorContainer) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Error (${error.code}): ${error.description}")
                    TextButton(onClick = { state.clearError() }) {
                        Text("Dismiss")
                    }
                }
            }
        }

        ServoWebView(
            state = state,
            navigator = navigator,
            modifier = Modifier.weight(1f).fillMaxSize(),
            onShouldOverrideUrl = { targetUrl ->
                // Return true to cancel navigation for blocked domains
                targetUrl.startsWith("https://blocked.example")
            },
            onCreated = { println("Engine initialized: ${state.engineName}") },
            onDispose = { println("WebView disposed") },
        )
    }
}
```

---

## API Reference

### `ServoWebView` Composable

| Parameter | Type | Description |
| --- | --- | --- |
| `state` | `WebViewState` | Observable state holder created via `rememberWebViewState*` |
| `modifier` | `Modifier` | Compose modifier applied to the WebView container |
| `navigator` | `WebViewNavigator` | Imperative controller created via `rememberWebViewNavigator()` |
| `onMessage` | `((String) -> Unit)?` | Callback when JS calls `window.servoWebView.postMessage(...)` |
| `onConsoleMessage` | `((WebViewConsoleMessage) -> Unit)?` | Forwards `DEBUG`, `LOG`, `INFO`, `WARN`, `ERROR` console logs |
| `onShouldOverrideUrl` | `((String) -> Boolean)?` | Intercepts navigation; return `true` to cancel loading the URL |
| `onCreated` | `(() -> Unit)?` | Called once the underlying engine controller is initialized |
| `onDispose` | `(() -> Unit)?` | Called when `ServoWebView` leaves composition |

### `WebViewState` Properties

- `content: WebViewContent` — Active content (`Url`, `Html`, or `File`)
- `currentUrl: String?` — Active document URL
- `pageTitle: String?` — Current `<title>` of the page
- `loadingState: WebViewLoadingState` — `Idle`, `Loading`, `Finished`, or `Error`
- `isLoading: Boolean` — `true` while `loadingState == WebViewLoadingState.Loading`
- `progress: Float` — Normalized load progress (`0f..1f`)
- `zoom: Float` — Current zoom scale (`0.25f..5.0f`)
- `canGoBack: Boolean` / `canGoForward: Boolean` — History availability
- `lastError: WebViewError?` — Last engine error (`code`, `description`, `url`); clear with `clearError()`
- `engineType: WebEngineType` / `engineName: String` — Active engine identifier and display name

### `WebViewNavigator` Methods

- `loadUrl(url, additionalHttpHeaders)` / `loadHtml(html, baseUrl, mimeType, encoding)` / `loadFile(filePath)`
- `reload()` / `stopLoading()` / `goBack()` / `goForward()`
- `setZoom(zoom)` (clamped to `0.25f..5.0f`)
- `scrollBy(x, y)` / `scrollTo(x, y)`
- `addUserScript(script)` / `addUserScript(source, injectionTime)`
- `evaluateJavaScript(script, onResult)` / `injectScript(script, onResult)` / `suspend evaluateJavaScriptAsync(script)`

> **Note on `evaluateJavaScript`:** Return values are currently platform-specific `String?` representations rather than a unified JSON format across every backend. See [servo_webview/CAPABILITY_MATRIX.md](./servo_webview/CAPABILITY_MATRIX.md) for details.

### `WebViewSettings` Options

| Property | Default | Description |
| --- | --- | --- |
| `javaScriptEnabled` | `true` | Enables/disables JavaScript execution |
| `domStorageEnabled` | `true` | Enables DOM storage / `localStorage` |
| `allowFileAccess` | `true` | Allows accessing local `file://` resources |
| `allowUniversalAccessFromFileUrls` | `false` | Allows cross-origin requests from `file://` URLs |
| `userAgent` | `null` | Optional custom User-Agent string |
| `supportZoom` | `true` | Enables/disables zoom controls |
| `initialZoom` | `1.0f` | Initial zoom factor (`0.25f..5.0f`) |
| `mediaPlaybackRequiresUserGesture` | `true` | Requires user interaction before media playback |
| `backgroundColorArgb` | `0xFFFFFFFF` | Background ARGB color |
| `enableMessageBridge` | `true` | Injects `window.servoWebView.postMessage(...)` bridge |
| `userScripts` | `emptyList()` | Persistent `WebViewUserScript` list injected on page load |

---

## Desktop (JVM) Servo Native Runtimes

- **Packaged / Release builds**: Precompiled JNI binaries (`servo_webview_jni.dll`, `libservo_webview_jni.so`, `libservo_webview_jni.dylib`) are packaged in `servo_webview/src/jvmMain/resources/native/<platform>/` by CI releases, with automatic download fallback from GitHub Releases if absent (`servo.auto.download=false` disables auto-download).
- **Prebuilt fallback**: If a prebuilt `servoshell` runtime is placed in `servo_webview/prebuilt/<platform>/`, `ServoPrebuiltLocator` uses it automatically.
- **Optional Runtime Overrides**:
  - `servo.native.path` / `SERVO_NATIVE_PATH` — Custom path to `servo_webview_jni` shared library.
  - `servo.bin.path` / `SERVO_BIN_PATH` — Custom path to prebuilt `servoshell` / `servo` executable.
  - `servo.auto.download=false` — Disable automatic runtime download fallback.
- **Rebuilding the Rust JNI Library Locally** *(optional, requires JDK 21, Rust, and platform C/C++ toolchain)*:
  ```bash
  ./gradlew :servo_webview:buildServoNative
  ```

---

## CI/CD & Releasing from `master`

All CI checks and releases run directly from the **`master`** branch — no separate release branches are required:

- **Continuous Integration ([.github/workflows/ci.yml](./.github/workflows/ci.yml))**: Runs on every push and pull request to `master` to verify Android host tests, JVM tests, JS/Wasm compilation, Android debug APK build, Rust JNI build, and iOS compilation.
- **Native Matrix ([.github/workflows/build-servo-native.yml](./.github/workflows/build-servo-native.yml))**: Builds cross-platform `servo_webview_jni` binaries (`windows-x86_64`, `linux-x86_64`, `macos-aarch64`, `macos-x86_64`) when `servo_webview/native/**` changes on `master`.
- **Release & Publish ([.github/workflows/publish-library.yml](./.github/workflows/publish-library.yml))**:
  - **Option A (Tag from `master`)**:
    ```bash
    git checkout master
    git tag v0.1.2
    git push origin v0.1.2
    ```
  - **Option B (One-click from GitHub Actions on `master`)**: Run **Publish servo_webview Library** via `workflow_dispatch` on `master`, specify `version` (e.g. `0.1.2`), and keep `create_github_release` enabled.

---

## Running Sample Apps & Tests

### Run Sample Applications

- **Desktop (JVM)**:
  ```bash
  ./gradlew :desktopApp:run
  # or with Compose Hot Reload:
  ./gradlew :desktopApp:hotRun --auto
  ```
- **Android**:
  ```bash
  ./gradlew :androidApp:assembleDebug
  ```
- **Web (Wasm / JS)**:
  ```bash
  ./gradlew :webApp:wasmJsBrowserDevelopmentRun
  # or JS target:
  ./gradlew :webApp:jsBrowserDevelopmentRun
  ```
- **iOS**: Open [./iosApp](./iosApp) in Xcode and run on a simulator or device.

### Run Tests

- **Desktop (JVM)**: `./gradlew :servo_webview:jvmTest :shared:jvmTest`
- **Android**: `./gradlew :servo_webview:testAndroidHostTest :shared:testAndroidHostTest`
- **iOS (macOS host)**: `./gradlew :shared:iosSimulatorArm64Test`

---

## Project Structure & Docs

- [servo_webview/](./servo_webview) — Core Kotlin Multiplatform WebView library & Rust JNI Servo bridge (`servo_webview/native`)
- [shared/](./shared) — Shared Compose Multiplatform sample UI (`App.kt`)
- [androidApp/](./androidApp) — Android sample application
- [desktopApp/](./desktopApp) — JVM Desktop sample application
- [iosApp/](./iosApp) — iOS Xcode project
- [webApp/](./webApp) — Web (JS / Wasm) sample application
- [servo_webview/CAPABILITY_MATRIX.md](./servo_webview/CAPABILITY_MATRIX.md) — Detailed feature & backend support matrix
- [CHANGELOG.md](./CHANGELOG.md) — Release notes & migration history
- [CONTRIBUTING.md](./CONTRIBUTING.md) — Contribution guidelines & PR checklist
- [SECURITY.md](./SECURITY.md) — Security policy & reporting

---

## Contributors

Thanks to everyone helping build and improve **ServoWebView**!

- **[ringga-dev](https://github.com/ringga-dev)** — Creator & Maintainer

[![Contributors](https://contrib.rocks/image?repo=ringga-dev/servo-webview)](https://github.com/ringga-dev/servo-webview/graphs/contributors)

Contributions are welcome! Read [CONTRIBUTING.md](./CONTRIBUTING.md) and [CODE_OF_CONDUCT.md](./CODE_OF_CONDUCT.md), then:
1. Fork the repository
2. Create a feature branch (`git checkout -b feat/my-feature`)
3. Commit your changes and push to your fork
4. Open a Pull Request targeting `master`

---

## ☕ Donate

If this project helps yours, consider supporting development with a coffee:

**Trakteer**

👉 https://trakteer.id/ringga_dev/gift

---

## License

Licensed under the [Mozilla Public License Version 2.0](./LICENSE). See [NOTICE](./NOTICE) and [THIRD_PARTY_NOTICES.md](./THIRD_PARTY_NOTICES.md) for upstream and third-party notices.
