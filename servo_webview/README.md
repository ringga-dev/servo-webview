# `servo_webview`

Kotlin Multiplatform & Compose Multiplatform WebView library (`io.github.ringga-dev:servo_webview`) with inline per-platform browser engines supporting Compose UI overlays:

| Target | Engine | Highlights |
| --- | --- | --- |
| **Android** | `android.webkit.WebView` | Inline `AndroidView`, URL / HTML / `file://`, JS bridge (`window.servoWebView`), user scripts (`WebViewCompat` + fallback), console & URL interception, ProGuard/R8 consumer keep rules |
| **iOS** | `WebKit.WKWebView` | Inline `UIKitView`, URL / HTML / `file://`, `WKScriptMessageHandler`, `WKUserScript`, `pageZoom`, navigation policy |
| **JVM (Desktop)** | **Servo Browser Engine** (`v0.8.0`) | In-process Rust JNI engine (`windows` / `linux` / `macos`) with single-copy `Canvas` rendering + automatic prebuilt runtime fallback |
| **JS / WasmJS** | HTML `<iframe>` | Lightweight iframe rendering, JS bridge, console & navigation checks where browser same-origin policy permits |

See [CAPABILITY_MATRIX.md](./CAPABILITY_MATRIX.md) for the detailed per-platform feature status.

## Features

- Load remote URLs (`rememberWebViewState`, `navigator.loadUrl`), inline HTML (`rememberWebViewStateWithHtml`, `navigator.loadHtml`), or local HTML files (`rememberWebViewStateWithFile`, `navigator.loadFile`)
- Full script execution:
  - `WebViewUserScript` injection at page load (`WebViewSettings.userScripts`)
  - `navigator.injectScript(...)` & `suspend navigator.evaluateJavaScriptAsync(...)`
  - JS-to-Kotlin messaging via `window.servoWebView.postMessage(...)` -> `onMessage`
- Console forwarding (`onConsoleMessage`) and navigation interception (`onShouldOverrideUrl`)
- Programmatic controls: `reload`, `stopLoading`, `goBack`, `goForward`, `setZoom`, `scrollBy`, `scrollTo`

## Installation

### JitPack

Add JitPack to `settings.gradle.kts` (`maven("https://jitpack.io")`) and depend on this repository tag. Note that a raw source checkout does not include gitignored `servo_webview/prebuilt/` or native JNI libraries (`ServoNativeLoader` can auto-download matching release binaries from GitHub Releases at runtime, or you can use Maven Central / GitHub Packages):

```kotlin
implementation("com.github.ringga-dev:servo-webview:v0.1.1")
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

### GitHub Packages & Maven Central CI/CD Release (from `master`)

Workflow [.github/workflows/publish-library.yml](../.github/workflows/publish-library.yml) releases the library directly from `master` to **GitHub Packages**, **Maven Central (`central.sonatype.com`)**, and **GitHub Release** — either when pushing a `v*` tag from `master` or via manual `workflow_dispatch` on `master`.

Configure the following GitHub Repository Secrets for Maven Central & GPG signing:
- `CENTRAL_PORTAL_USERNAME` & `CENTRAL_PORTAL_PASSWORD`: User Token from `https://central.sonatype.com/account` -> *Generate User Token*
- `SIGNING_KEY`: ASCII-armored PGP private key (`gpg --armor --export-secret-keys <KEY_ID>`)
- `SIGNING_PASSWORD`: PGP key passphrase (or empty if none)
- `SIGNING_KEY_ID` *(optional)*: Last 8 characters of the key ID

*(Optional)* Default namespace is `io.github.ringga-dev`. To override in CI, set Repository Variable `POM_GROUP` in GitHub Settings -> *Variables*, then push a tag from `master` (e.g. `git tag v0.1.2 && git push origin v0.1.2`) or run `workflow_dispatch` on `master`.

Manual local publish to GitHub Packages:
```bash
./gradlew :servo_webview:publishAllPublicationsToGitHubPackagesRepository
```

Generate a local bundle for manual upload to `https://central.sonatype.com/publishing`:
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

- Prebuilt Windows/Linux/macOS JNI binaries are built automatically by CI and packaged into `servo_webview/src/jvmMain/resources/native/<platform>/` during release builds.
- Automated workflows:
  - [ci.yml](../.github/workflows/ci.yml)
  - [build-servo-native.yml](../.github/workflows/build-servo-native.yml)
  - [publish-library.yml](../.github/workflows/publish-library.yml)

## Capability, Contribution & Security

- [Capability Matrix](./CAPABILITY_MATRIX.md)
- [Contributing](../CONTRIBUTING.md)
- [Code of Conduct](../CODE_OF_CONDUCT.md)
- [Security Policy](../SECURITY.md)
- [Changelog](../CHANGELOG.md)

## Contributors

- **[ringga-dev](https://github.com/ringga-dev)** — Creator & Maintainer

[![Contributors](https://contrib.rocks/image?repo=ringga-dev/servo-webview)](https://github.com/ringga-dev/servo-webview/graphs/contributors)

## ☕ Donate

If this project helps yours, consider supporting development with a coffee:

**Trakteer**

👉 https://trakteer.id/ringga_dev/gift

## License

Licensed under the [Mozilla Public License Version 2.0](../LICENSE). See [NOTICE](../NOTICE) and [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md) for upstream and third-party notices.
