# `servo_webview`

Kotlin Multiplatform & Compose Multiplatform WebView library (`io.github.ringga-dev:servo_webview`) with inline per-platform browser engines supporting Compose UI overlays:

| Target | Engine | Highlights |
| --- | --- | --- |
| **Android** | `android.webkit.WebView` | Inline `AndroidView`, URL / HTML / `file://`, JS bridge (`window.servoWebView`), user scripts, console & URL interception, ProGuard/R8 consumer keep rules |
| **iOS** | `WebKit.WKWebView` | Inline `UIKitView`, URL / HTML / `file://`, `WKScriptMessageHandler`, `WKUserScript`, navigation policy |
| **JVM (Desktop)** | **Servo Browser Engine** (`v0.8.0`) | In-process Rust JNI engine (`windows` / `linux` / `macos`) with single-copy `Canvas` rendering + automatic prebuilt runtime fallback |
| **JS / Wasm** | HTML `<iframe>` fallback | Lightweight web target compatibility |

## Features

- Load remote URLs (`rememberWebViewState`, `navigator.loadUrl`), inline HTML (`rememberWebViewStateWithHtml`, `navigator.loadHtml`), or local HTML files (`rememberWebViewStateWithFile`, `navigator.loadFile`)
- Full script execution:
  - `WebViewUserScript` injection at page load (`WebViewSettings.userScripts`)
  - `navigator.injectScript(...)` & `suspend navigator.evaluateJavaScriptAsync(...)`
  - JS-to-Kotlin messaging via `window.servoWebView.postMessage(...)` -> `onMessage`
- Console forwarding (`onConsoleMessage`) and navigation interception (`onShouldOverrideUrl`)
- Programmatic controls: `reload`, `goBack`, `goForward`, `setZoom`, `scrollBy`, `scrollTo`

## Installation

### JitPack

Add JitPack to `settings.gradle.kts` (`maven("https://jitpack.io")`) and depend on this repository tag (no Rust/NDK/Cargo build needed on user machines thanks to `jitpack.yml` and prebuilt binaries in the repo):

```kotlin
implementation("com.github.ringga-dev:servo-webview:0.1.0")
```

### Local Maven (`mavenLocal()`)

1. Publish locally from this repository:
   ```bash
   ./gradlew :servo_webview:publishToMavenLocal
   ```
2. Enable `mavenLocal()` in your consuming project's `settings.gradle.kts`, then add to `commonMain`:
   ```kotlin
   implementation("io.github.ringga-dev:servo_webview:0.1.0")
   ```

### GitHub Packages & Maven Central CI/CD Release

Workflow [.github/workflows/publish-library.yml](../.github/workflows/publish-library.yml) merilis library sekaligus ke **GitHub Packages**, **Maven Central (`central.sonatype.com`)**, dan **GitHub Release** (saat push tag `v*` atau manual `workflow_dispatch`).

Siapkan GitHub Repository Secrets berikut agar rilis ke Maven Central & GPG signing berjalan otomatis:
- `CENTRAL_PORTAL_USERNAME` & `CENTRAL_PORTAL_PASSWORD`: User Token dari `https://central.sonatype.com/account` -> *Generate User Token*
- `SIGNING_KEY`: ASCII-armored PGP private key (`gpg --armor --export-secret-keys <KEY_ID>`)
- `SIGNING_PASSWORD`: Passphrase PGP key (atau kosongkan jika tanpa passphrase)
- `SIGNING_KEY_ID` *(opsional)*: 8-karakter akhir key ID

*(Opsional)* Namespace default sudah disetel ke `io.github.ringga-dev`. Jika ingin menggantinya di CI, atur Repository Variable `POM_GROUP` di GitHub Settings -> *Variables*, lalu push tag misalnya `git tag v0.1.0 && git push origin v0.1.0`.

Publish manual ke GitHub Packages secara lokal:
```bash
./gradlew :servo_webview:publishAllPublicationsToGitHubPackagesRepository
```

Generate bundle lokal untuk upload manual ke `https://central.sonatype.com/publishing`:
```bash
./gradlew :servo_webview:packageCentralBundle
```

## Usage

```kotlin
val state = rememberWebViewStateWithHtml("<h1>Hello ServoWebView</h1>")
val navigator = rememberWebViewNavigator()

Box(modifier = Modifier.fillMaxSize()) {
    ServoWebView(
        state = state,
        navigator = navigator,
        modifier = Modifier.fillMaxSize(),
        onMessage = { msg -> println("JS -> Kotlin: $msg") },
        onConsoleMessage = { console -> println("${console.level}: ${console.message}") },
        onShouldOverrideUrl = { url -> url.startsWith("https://blocked.example") },
    )
    // Compose overlays work directly on top of ServoWebView
}
```

## Multi-OS Native Runtimes & CI Release

- Prebuilt Windows JNI library (`windows-x86_64/servo_webview_jni.dll`) is bundled in `servo_webview/src/jvmMain/resources/native/`.
- Automated cross-platform CI workflows build Linux, macOS, and Windows JNI binaries and publish the library:
  - [build-servo-native.yml](../.github/workflows/build-servo-native.yml)
  - [publish-library.yml](../.github/workflows/publish-library.yml)

## Contributors

- **[ringga-dev](https://github.com/ringga-dev)** — Creator & Maintainer

[![Contributors](https://contrib.rocks/image?repo=ringga-dev/servo-webview)](https://github.com/ringga-dev/servo-webview/graphs/contributors)

## ☕ Donate

If this project helps yours, consider supporting development with a coffee:

**Trakteer**

👉 https://trakteer.id/ringga_dev/gift

## License

Licensed under the [Mozilla Public License Version 2.0](../LICENSE).
