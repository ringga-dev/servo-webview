# ServoWebView `v0.1.1` — Release Plan

**Status:** Recommended `v0.1.1-rc.1`, final `v0.1.1`.
**Baseline:** `v0.1.0`, `POM_VERSION` fallback `0.1.1`.
**Target version:** `0.1.1`.
**Tag:** `v0.1.1`.
**Package:** `io.github.ringga-dev:servo_webview`.
**Detailed findings:** `develop/plan/servo-webview-full-repair-plan.md`.

---

## 1. Release decision

Release as an **incremental patch**, not a claim that `F01–F25` are complete.

- No breaking Kotlin API rename.
- Ship only verified corrections + explicitly documented partial improvements.
- **Recommended `v0.1.1-rc.1`, then `v0.1.1`.**
- Use `v0.1.1` directly only after every required gate for the chosen scope passes.
- Consider `v0.2.0` only if maintainers want SemVer minor for new WasmJS + platform functionality; not required here because user chose `v0.1.1`.
- Current implementation has `Partial`, not `Done`, across most findings. Public API unchanged, but rendering + output + native behavior changed; include migration notes.

### Set version

```powershell
$env:POM_VERSION = '0.1.1'
$env:POM_GROUP = 'io.github.ringga-dev'
```

```kotlin
implementation("io.github.ringga-dev:servo_webview:0.1.1")
```

CI passes `-PPOM_VERSION`, `-PPOM_GROUP`; `POM_GROUP`, `POM_VERSION`. Publication `version`, `group`, tag `v0.1.1`, tag value `0.1.1`.

---

## 2. Release scope

### Applied, but must verify on release commit

**Common**

- `normalizeFilePathToUri`.
- `injectBaseUrlIntoHtml`.
- `supportZoom`, `initialZoom`, `clampZoom`.
- `clearError`, `lastError`, `loadingState`, `isLoading`.
- `evaluateJavaScriptAsync`, `invokeOnCancellation`, `pendingActions`, `dispatch`.
- No scratch.

**Android**

- `key(state, navigator)`, controller + `runtimeScripts` rewire, content reload.
- `AT_DOCUMENT_START`, `AT_DOCUMENT_END`, `WebViewCompat.addDocumentStartJavaScript`, `DOCUMENT_START_SCRIPT`, `addUserScript`.
- `dispatchToAndroidMain`, `Looper`, `Handler`.
- `scrollBy`, `scrollTo`, `window.scrollBy`, `window.scrollTo`, CSS pixels.
- `setZoom`, `onPageFinished`, `supportZoom`, `initialZoom`, no CSS + `setInitialScale` double scaling, JS-disabled `setInitialScale`.
- AndroidX `androidx.webkit`, `WebViewCompat`, `WebViewFeature`, `1.15.0`.

**iOS**

- `key(state, navigator)`, controller + `WKUserContentController`, `navigationDelegate`, `WKScriptMessageHandler`.
- `WKWebView.pageZoom`, `setZoom`, `initialZoom`, `supportZoom`, `clampZoom`, `pinchGestureRecognizer`.
- `renderArgs`, `safeToString`, `stringifyArg`, `orig`, `undefined`, `null`, `BigInt`, `Symbol`, `function`, `JSON.stringify`, multiline + per argument.
- `mediaTypesRequiringUserActionForPlayback`, `WKAudiovisualMediaTypeAll`, `WKAudiovisualMediaTypeNone`, `allowsInlineMediaPlayback`.
- `allowFileAccess`, `file://`, `FILE://`, `loadFile`, `loadFileURL`, `URLByDeletingLastPathComponent`.
- `dispatchToIosMain`, `NSThread`, `dispatch_async`, `dispatch_get_main_queue`.

**Servo JNI + prebuilt + native source**

- `format_js_value`, `json_string`, `Undefined`, `Null`, `Number`, `Boolean`, `String`, `Array`, `Object`, JSON escaping.
- `inject_base_url_into_html`, `contains_tag`, `find_opening_tag_end`, `<head>`, `<head ...>`, `<head\n...>`, `<base>`, `<basefont>`.
- `currentUrl`, `data:`, `baseUrl`, `onLoadStatusChanged`, `Stopped`, `Complete`, `Started`, `HeadParsed`, `lastError`, `Finished`, `Error`.
- `MESSAGE_BRIDGE_PREFIX`, `__SERVO_WEBVIEW_MSG__`, `enable_message_bridge`, `notify_message`, `notify_console_message`, `show_console_message`.
- `onShouldOverrideUrl`, `interceptNavigation`, `nativeCreateEngine`, `nativeSetZoom`, `nativeResize`, `nativeEvaluateJavaScript`, `nativeSend*`, `nativeAddUserScript`, `nativeReload`, `nativeGoBack`, `nativeGoForward`.
- `evaluateJavaScript`, `evaluateJavaScriptAsync`, `executeEvaluation`, `executeSyncRaw`, `execute/sync`, `eval`, `return`, expression + body.
- `M:`, `C:`, `encodeURIComponent`, `URLDecoder`, `renderArgs`, `safeToString`, `stringifyArg`.
- `reload`, `refresh`, only `Finished` on successful refresh; `Error`, `lastError`.

**JS + WasmJS**

- `event.source`, `origin`, `"null"`, `enableMessageBridge`, `__servoWebViewMsg`, `window.servoWebView`.
- `error`, `load`, `srcdoc`, `sandbox`, `javaScriptEnabled`, scroll + zoom + scripts + lifecycle.
- `AT_DOCUMENT_START`, `AT_DOCUMENT_END`, generated `loadHtml`.
- WasmJS `HTMLIFrameElement`, rendering + `positionInWindow`, `onGloballyPositioned`, `DPR`, `fillMaxSize`, `loadUrl`, `loadHtml`, `loadFile`, `evaluateJavaScript`, rendering only as actual rendering checks.

**Packaging + docs + CI**

- CI `hashFiles`, `Cargo.lock`, `Cargo.toml`, `native/src/**`, `matrix.target`, `runner.os`.
- Correct package + prebuilt + checked-in + JitPack + Maven + packaging claims.
- Packaged consumer verification pending.

### Explicitly deferred

- Full `evaluateJavaScript` JSON + `WebViewJsResult` + `undefined` + error contract.
- `javaScriptEnabled=false` Servo page JS.
- `mimeType`, `encoding`, `baseUrl`, `additionalHttpHeaders`, `domStorage`, `allowFile*`, `allowUniversalAccessFromFileUrls`, `mediaPlayback`, `userAgent`, `background`.
- Full `AT_DOCUMENT_START` Servo + arbitrary `loadUrl`, `loadFile`, in-page + redirect + SPA + reload + history + `origin`.
- Cross-origin injection + reading + rendering, arbitrary MIME + full HTTP + accurate history + document-start.
- Native FFI lock + JNI exception + concurrency + cancellation + cache + package classifier + checksum + R8 + release verification.

---

## 3. Required gates

### A. Diff + hygiene

- [ ] `git status --short`, `git diff`, `git diff --check`.
- [ ] No `Scratch`, `ScratchProbeTest`, `EMPTY_MARKER`, generated `kotlin-js-store`, `build`, `.gradle`, `.kotlin`, `native/target`.
- [ ] No `local.properties`, secrets, `SIGNING_*`, `CENTRAL_PORTAL_*`, `GITHUB_TOKEN`, `.env`.
- [ ] No accidental `.dll`, `.so`, `.dylib`, `prebuilt`, `Servo.app`, checked-in native replacement.
- [ ] No unintended revert or unrelated changes.
- [ ] `CHANGELOG.md`, migration + known limitations.
- [ ] Remove any accidental placeholder in checklists.

### B. Kotlin + shared test

```powershell
.\gradlew.bat clean

.\gradlew.bat `
  :servo_webview:jvmTest `
  :servo_webview:testAndroidHostTest `
  :servo_webview:compileKotlinIosArm64 `
  :servo_webview:compileKotlinJs `
  :servo_webview:compileKotlinWasmJs `
  :servo_webview:compileTestKotlinWasmJs `
  :shared:jvmTest `
  :shared:testAndroidHostTest `
  :androidApp:assembleDebug `
  --rerun-tasks --console=plain
```

```powershell
.\gradlew.bat `
  :webApp:jsBrowserDevelopmentWebpack `
  :webApp:wasmJsBrowserDevelopmentWebpack `
  --rerun-tasks --console=plain
```

- [ ] `BUILD SUCCESSFUL`, no `UP-TO-DATE` / `FROM-CACHE` misreported.
- [ ] Skipped vs passed explicit; no `early return` false success.
- [ ] Servo prebuilt test reports skipped when `findExecutable() == null`, not passed.
- [ ] No scratch test output.
- [ ] Review `surfman`, Gradle 10, webpack + line-ending warnings.
- [ ] Re-run `kotlin-js-store` generated output removal.

### C. Native rebuild + test

**Current environment has no MSVC + Windows SDK; must run on supported CI.**

```powershell
.\gradlew.bat :servo_webview:buildServoNative
.\gradlew.bat :servo_webview:jvmTest
```

```bash
cd servo_webview/native
cargo fmt --check
cargo check --release
cargo test --release
cargo clippy --all-targets --all-features -- -D warnings
```

- [ ] `format_js_value`, `json_string`, recursive `Array`, `Object`, `String`, `Number`, `Boolean`, `Undefined`, `Null`, `Element`, `ShadowRoot`, `Frame`, `Window`.
- [ ] `inject_base_url`, `<head>`, `<head lang>`, `<head\n>`, `<HEAD>`, `<base>`, `<base href>`, `<base target>`, `<basefont>`, comments.
- [ ] No accidental placeholder remains.
- [ ] `enable_message_bridge`, `MESSAGE_BRIDGE_PREFIX`, `__SERVO_WEBVIEW_MSG__`, no forged console messages when disabled.
- [ ] `Stopped`, `Complete`, `Started`, `HeadParsed`, `LoadStatus`, `lastError`, `currentUrl`, `data:`.
- [ ] Build `windows-x86_64`, `linux-x86_64`, `linux-aarch64`, `macos-x86_64`, `macos-aarch64`.
- [ ] `servo_webview_jni.dll`, `libservo_webview_jni.so`, `libservo_webview_jni.dylib`, matching Servo `prebuilt` resources.
- [ ] No accidental placeholder remains.
- [ ] Native rebuilt JVM test + rendering + console + scrolling + file + reload.

### D. Android real test

- [ ] Android emulator + physical device; `minSdk`, `targetSdk`.
- [ ] Content + `rememberWebViewState`, `rememberWebViewStateWithHtml`, `rememberWebViewStateWithFile`, `navigator`, view rewire.
- [ ] `AT_DOCUMENT_START`, `AT_DOCUMENT_END`, `DOCUMENT_START_SCRIPT`, `WebViewCompat`, `addDocumentStartJavaScript`, ordering + no duplicate + fallback + reload + disposal.
- [ ] `evaluateJavaScript`, `onResult`, `onMessage`, `onConsoleMessage`, `onShouldOverrideUrl`.
- [ ] `scrollBy`, `scrollTo`, `setZoom`, `supportZoom`, `initialZoom`, `setInitialScale`, CSS `zoom`, DPR + viewport + rendering.
- [ ] `mimeType`, `encoding`, `baseUrl`, `additionalHttpHeaders`, `javaScriptEnabled`, `domStorage`, `allowFileAccess`, `allowUniversalAccessFromFileUrls`, `mediaPlayback`.
- [ ] `origin`, `sandbox`, console `source`.
- [ ] Main + background + cancellation + disposal.
- [ ] **R8/minify release**, `@JavascriptInterface`, `AndroidMessageBridge`, consumer rules.

### E. iOS real test

- [ ] macOS + Xcode `iosApp`, `Shared`, `MainViewController`, `ContentView`.
- [ ] iPhone + iPad simulator + device.
- [ ] `WKWebView`, `WKUserContentController`, `WKUserScript`, `WKScriptMessageHandler`, `WKNavigationDelegate`, rendering.
- [ ] `WKUserScriptInjectionTimeAtDocumentStart`, `WKUserScriptInjectionTimeAtDocumentEnd`, order + duplicate + reload.
- [ ] `pageZoom`, `supportZoom`, `initialZoom`, `setZoom`, pinch + viewport + DPR + rendering.
- [ ] Console + message + `origin`, `source`, `renderArgs`, `safeToString`, `stringifyArg`, `orig`.
- [ ] `mimeType`, `encoding`, `baseUrl`, `additionalHttpHeaders`, `loadHTMLString`, `loadData`, `loadFileURL`, `file://`, read access + sandbox.
- [ ] `javaScriptEnabled`, `domStorage`, `allowFileAccess`, `allowUniversalAccessFromFileUrls`, rendering.
- [ ] Content recreation + disposal + `removeScriptMessageHandlerForName`, `stopLoading`, `navigationDelegate=null`, rendering.
**Concrete iOS acceptance:** content replacement; script order; rendering; console `undefined`, `null`, `BigInt`, `Symbol`, `function`, `cyclic`, multiline + per argument; `mimeType`, `encoding`, `baseUrl`, `additionalHttpHeaders`; file access; zoom; media; rendering; disposal; concurrency.

### F. JS + Wasm + browser security

- [ ] Chromium + Firefox + WebKit; Kotlin JS + Wasm `ComposeViewport`.
- [ ] `zIndex`, `position`, `DPR`, `fillMaxSize`, rendering.
- [ ] `loadUrl`, `loadHtml`, `loadFile`, `srcdoc`, `reload`, `stopLoading`, `goBack`, `goForward`, `canGoBack`, `canGoForward`.
- [ ] `scroll`, `setZoom`, rendering.
- [ ] `window.servoWebView`, `__servoWebViewMsg`, `postMessage`, `event.source`, `origin`, `"null"`, `targetOrigin`, `"*"`, `window.parent`.
- [ ] `enableMessageBridge`, `javaScriptEnabled`, `sandbox`, rendering.
- [ ] `AT_DOCUMENT_START`, `AT_DOCUMENT_END`, ordering + duplicate + rendering.
- [ ] Console + `renderArgs`, `safeToString`, `stringifyArg`, per argument + multiline + `JSON.stringify`.
- [ ] `onShouldOverrideUrl`, `onConsoleMessage`, `onMessage`, `onCreated`, `onDispose`, rendering.
- [ ] `mimeType`, `encoding`, `baseUrl`, `additionalHttpHeaders`, rendering.
- [ ] `Content-Security-Policy`, `script-src`, `frame-ancestors`, `X-Frame-Options`, `sandbox`.
- [ ] `SyntaxError`, `TypeError`, `RangeError`, `ReferenceError`, `throw`, `reject`, rendering.
**Remove rendering placeholders from executed checklists.** If a check only says rendering, replace it with concrete test name + expected result.

### G. Concurrency + cancellation + disposal

- [ ] `evaluateJavaScriptAsync`, cancel pending-before-attach, cancel after dispatch, cancel result + dispose.
- [ ] `invokeOnCancellation`, `pendingActions`, `dispatch`, `attach`, `detach`, `jsCallbacks`, `requestId`, `ConcurrentHashMap`.
- [ ] Android + iOS main thread + concurrency + disposal ordering.
- [ ] Native `nativeHandle`, `nativeDestroyEngine`, concurrent `native*`, `nativeLoad*`, `nativeEvaluateJavaScript`, `nativeSend*`, `nativeResize`, `nativeSetZoom`, `nativeAddUserScript`, `nativeReload`, `nativeGoBack`, `nativeGoForward`.
- [ ] Verify no rendering.

### H. Packaging + consumer

```bash
./gradlew :servo_webview:publishToMavenLocal -PPOM_VERSION=0.1.1
./gradlew :servo_webview:packageCentralBundle -PPOM_VERSION=0.1.1
```

- [ ] `mavenLocal`, GitHub Packages, Maven Central, JitPack + tag.
- [ ] Consumer Android + iOS + JVM + JS + WasmJS + shared.
- [ ] KDoc + README examples compile.
- [ ] `POM_GROUP`, `POM_VERSION`, `POM_URL`, `POM_DEVELOPER_ID`, `POM_DEVELOPER_NAME`, `POM_GITHUB_REPO`.
- [ ] `SIGNING_KEY`, `SIGNING_PASSWORD`, `SIGNING_KEY_ID`, `CENTRAL_PORTAL_USERNAME`, `CENTRAL_PORTAL_PASSWORD`, `GITHUB_TOKEN`, `GITHUB_ACTOR`.
- [ ] Native artifacts + checksums + SBOM + matching runtime provisioning.
- [ ] Do not claim `git check-ignore`d `prebuilt` / JNI are checked in.

---

## 4. Release notes for `v0.1.1`

```markdown
# ServoWebView v0.1.1

## Fixed

- Fill in verified shipped corrections only.
- Shared URL/HTML + zoom + error + cancellation.
- Android + iOS rewire + rendering + zoom + scrolling + disposal + threading.
- Servo rendering/output + `Undefined`, `data:`, `Stopped`, `loadingState`, `lastError`, `enableMessageBridge`, `evaluateJavaScript`, console + reload.
- JS + Wasm rendering, source + origin + sandbox + console + `error`.
- Packaging + docs accuracy.

## Known limitations

See `develop/plan/servo-webview-full-repair-plan.md`. `F01–F25` remains Partial unless explicitly verified. No claims of full cross-origin + document-start + arbitrary MIME + `javaScriptEnabled`, `mimeType`, `encoding`, `domStorage`, rendering, or full Servo coverage.

## Native

Rebuild `servo_webview_jni` + matching runtime for `v0.1.1`. Review output + rendering + native runtime notes.

## Migration

No breaking Kotlin API change. `evaluateJavaScript` output remains `String?`, **not** a new unified result contract. Review per-platform output + rendering + `Stopped` + `currentUrl` + `clearError` changes.
```

**Changelog `Added` / `Changed` / `Fixed` / `Known limitations` / `Native` / `Migration`.**

---

## 5. Step-by-step release

### RC

```bash
git checkout -b release/v0.1.1-rc.1
git diff --check
git add <intended-files>
git commit -m "Release v0.1.1-rc.1"
git tag -a v0.1.1-rc.1 -m "ServoWebView v0.1.1-rc.1"
```

### No-publish dry run

```bash
gh workflow run publish-library.yml \
  -f version=0.1.1-rc.1 \
  -f publish_github_packages=false \
  -f publish_maven_central=false \
  -f central_publishing_type=USER_MANAGED
```

### Final `v0.1.1`

```bash
git checkout -b release/v0.1.1
git add <release-files>
git commit -m "Release v0.1.1"
git tag -a v0.1.1 -m "ServoWebView v0.1.1"
git push origin HEAD
git push origin v0.1.1
```

**Safe pipeline note:** current `.github/workflows/publish-library.yml` triggers `v*`. On `push`, `publish_github_packages` + `publish_maven_central` are true; `workflow_dispatch` false options don’t apply. Verify secrets + no duplicate `0.1.1`.

### Required secrets (names only)

```text
GITHUB_TOKEN
SIGNING_KEY
SIGNING_PASSWORD
SIGNING_KEY_ID              optional
CENTRAL_PORTAL_USERNAME
CENTRAL_PORTAL_PASSWORD
POM_GROUP                   optional
POM_VERSION
ANDROID_HOME / ANDROID_SDK_ROOT
JAVA_HOME                   JDK 21 recommended
```

### Final verification

```bash
git status --short
git tag -n v0.1.1
gh run watch
```

Verify GitHub Release + GitHub Packages + Maven Central + native artifacts + `central-bundle-0.1.1.zip`, `central-bundle-v0.1.1.zip` actual workflow names + consumer smoke test.

---

## 6. Rollback

- Version `0.1.1` + tag `v0.1.1` cannot be reused if published.
- Fix + `v0.1.2` or `v0.1.1-rc.2`, never re-publish `v0.1.1`.
- Cancel CI before registry publication only if no external consumer used it.
- Revert source + docs + changelog + packaging separately; don’t revert generated outputs or user changes blindly.
- Restore backup `C:\Users\ringga\AppData\Local\Temp\opencode\servo-backup-*` only after review.
- Consumer native cache cleanup: stop processes, remove `~/.servo_webview/native`, verify checksum + version, only after verifying release.

---

## 7. Subagent split

1. **Release audit** — `git status`, `git diff`, `git diff --check`, no scratch + generated + secrets + version.
2. **Android** — test + R8 + real-device.
3. **iOS** — test + macOS + Xcode.
4. **Servo** — JNI + prebuilt + native rebuild + CI + packaging.
5. **JS/Wasm** — test + browser + sandbox + source + origin + rendering.
6. **Docs** — `CHANGELOG`, migration + known limitations + capability matrix.
7. **Verification** — serialized Gradle + Cargo; no concurrent builds; explicit skipped + cached test status.

**Honesty:** `BUILD SUCCESSFUL` for Kotlin alone is not native + real platform + packaged consumer verification. Since `F01–F25` are Partial, `v0.1.1` must not claim **all issues resolved**.
