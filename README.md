# ServoWebView (Kotlin Multiplatform & Compose Multiplatform)

Cross-platform inline `ServoWebView` library (`io.github.ringga-dev:servo_webview`) with per-platform browser engines supporting Compose overlays:

- **Android**: OS `android.webkit.WebView`
- **iOS**: OS `WebKit.WKWebView`
- **JVM Desktop (Windows, Linux, macOS)**: Embedded **Servo Browser Engine** (`v0.8.0`) — ready out of the box with **zero Rust/native build required**:
  - Windows `x86_64` ships with precompiled in-process JNI runtime (`servo_webview_jni.dll`) bundled directly in `servo_webview/src/jvmMain/resources/native/`.
  - Linux (`x86_64`, `aarch64`), macOS (`aarch64`, `x86_64`), and Windows ship with prebuilt Servo runtimes in `servo_webview/prebuilt/`.
- **Web (`js` / `wasmJs`)**: HTML `<iframe>` integration.

See [servo_webview/README.md](./servo_webview/README.md) for library API and Maven/JitPack installation instructions.

### Running Directly After Clone (No Manual Native Build Needed)

- **Desktop (JVM)**: `./gradlew :desktopApp:run` (or `./gradlew :desktopApp:hotRun --auto`)
- **Android**: `./gradlew :androidApp:assembleDebug`
- **Web**: `./gradlew :webApp:wasmJsBrowserDevelopmentRun` or `./gradlew :webApp:jsBrowserDevelopmentRun`
- **iOS**: open [./iosApp](./iosApp) in Xcode and run

### Running Tests

- Desktop: `./gradlew :servo_webview:jvmTest :shared:jvmTest`
- Android: `./gradlew :servo_webview:testAndroidHostTest :shared:testAndroidHostTest`
- iOS (macOS host): `./gradlew :shared:iosSimulatorArm64Test`
