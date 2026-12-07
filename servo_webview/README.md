# `servo_webview`

Kotlin Multiplatform & Compose Multiplatform WebView library (`io.github.ringga-dev:servo_webview`) with inline per-platform browser engines supporting Compose UI overlays:

| Target | Engine | Highlights |
| --- | --- | --- |
| **Android** | `android.webkit.WebView` | Inline `AndroidView`, URL / HTML / `file://`, JS bridge (`window.servoWebView`), user scripts, console & URL interception, ProGuard/R8 consumer keep rules |
| **iOS** | `WebKit.WKWebView` | Inline `UIKitView`, URL / HTML / `file://`, `WKScriptMessageHandler`, `WKUserScript`, navigation policy |
| **JVM (Desktop)** | **Servo Browser Engine** (`v0.8.0`) | In-process Rust JNI engine (`windows` / `linux` / `macos`) with single-copy `Canvas` rendering + automatic prebuilt runtime fallback |
| **JS / WasmJS** | HTML `<iframe>` fallback | Lightweight iframe rendering + scripts + bridge + console + navigation checks where browser same-origin/cross-origin policy permits; document-start + in-page navigation interception + headers + arbitrary MIME + full HTTP error details are partial |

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

Add JitPack to `settings.gradle.kts` (`maven("https://jitpack.io")`) and depend on this repository tag. No Rust/NDK/Cargo build is needed on user machines **only if the published package includes matching native artifacts**; a bare source checkout/tag does not include `servo_webview/prebuilt/` or `servo_webview/src/jvmMain/resources/native/`. Current `jitpack.yml` runs `publishToMavenLocal`; it does not build or download Servo runtimes. Use a packaged release, provision runtime artifacts, or run `buildServoNative` on a supported toolchain:

```kotlin
implementation("com.github.<owner>:<repo>:v0.1.1")
```

### Local Maven (`mavenLocal()`)

1. Publish locally from this repository:
   ```bash
   ./gradlew :servo_webview:publishToMavenLocal
   ```
2. Enable `mavenLocal()` in your consuming project's `settings.gradle.kts`, then add to `commonMain`:
   ```kotlin
   implementation("io.github.ringga-dev:servo_webview:0.1.1")
   ```

### GitHub Packages & Maven Central CI/CD Release

Workflow [.github/workflows/publish-library.yml](../.github/workflows/publish-library.yml) merilis library sekaligus ke **GitHub Packages**, **Maven Central (`central.sonatype.com`)**, dan **GitHub Release** (saat push tag `v*` atau manual `workflow_dispatch`).

Siapkan GitHub Repository Secrets berikut agar rilis ke Maven Central & GPG signing berjalan otomatis:
- `CENTRAL_PORTAL_USERNAME` & `CENTRAL_PORTAL_PASSWORD`: User Token dari `https://central.sonatype.com/account` -> *Generate User Token*
- `SIGNING_KEY`: ASCII-armored PGP private key (`gpg --armor --export-secret-keys <KEY_ID>`)
- `SIGNING_PASSWORD`: Passphrase PGP key (atau kosongkan jika tanpa passphrase)
- `SIGNING_KEY_ID` *(opsional)*: 8-karakter akhir key ID

*(Opsional)* Namespace default sudah disetel ke `io.github.ringga-dev`. Jika ingin menggantinya di CI, atur Repository Variable `POM_GROUP` di GitHub Settings -> *Variables*, lalu push tag `git tag v0.1.1 && git push origin v0.1.1`.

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

- Prebuilt Windows JNI library (`servo_webview_jni.dll`) can be placed at `servo_webview/src/jvmMain/resources/native/windows-x86_64/`. It is not checked into source control; provision it or run `buildServoNative`.
- Automated cross-platform CI workflows build Linux, macOS, and Windows JNI binaries and publish the library:
  - [build-servo-native.yml](../.github/workflows/build-servo-native.yml)
  - [publish-library.yml](../.github/workflows/publish-library.yml)

## Capability + contribution + security

- [Capability Matrix](CAPABILITY_MATRIX.md)
- [Contributing](../CONTRIBUTING.md)
- [Code of Conduct](../CODE_OF_CONDUCT.md)
- [Security Policy](../SECURITY.md)
- [Changelog](../CHANGELOG.md)
- [Release `v0.1.1` plan](../develop/plan/servo-webview-release-v0.1.1-plan.md)

## License

Licensed under **Mozilla Public License Version 2.0 (MPL-2.0)**: [LICENSE](../LICENSE).

Package metadata license `Mozilla Public License Version 2.0`, URL `https://www.mozilla.org/en-US/MPL-2.0/`.

```text
This Source Code Form is subject to the terms of the Mozilla Public
License, v. 2.0. If a copy of the MPL was not distributed with this
file, You can obtain one at https://mozilla.org/MPL/2.0/.
```

Retain upstream + third-party notices. See [NOTICE](../NOTICE), [THIRD_PARTY_NOTICES](../THIRD_PARTY_NOTICES.md), Servo `license.html`, + runtime-specific licenses.

## ☕ Donasi

Jika library ini membantu proyek Anda, dukung pengembangan dengan mentraktir kopi:

**[Trakteer Saya](https://trakteer.id/ringga_dev/gift)**

👉 https://trakteer.id/ringga_dev/gift
