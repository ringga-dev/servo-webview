# Contributing to ServoWebView

Thank you for contributing. ServoWebView is Kotlin Multiplatform + Compose Multiplatform. Read [`CODE_OF_CONDUCT.md`](CODE_OF_CONDUCT.md), [`SECURITY.md`](SECURITY.md), [`LICENSE`](LICENSE), [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md), and [`servo_webview/CAPABILITY_MATRIX.md`](servo_webview/CAPABILITY_MATRIX.md).

## Quick start

1. Fork + clone `https://github.com/ringga-dev/servo-webview.git`.
2. Create branch `fix/...`, `feat/...`, `docs/...`, or `test/...`.
3. Use **JDK 21**; Android SDK + accepted licenses; optional iOS Xcode on macOS; optional Rust + Servo for `servo_webview/native`.
4. Do not commit secrets (`local.properties`, `github-release-secrets.txt`, `SIGNING_KEY`, `SIGNING_PASSWORD`, `CENTRAL_PORTAL_*`, `GITHUB_TOKEN`, `.env`).
5. Run verification + update tests + docs.

## Build + test

```powershell
.\gradlew.bat :servo_webview:jvmTest :servo_webview:testAndroidHostTest `
  :shared:jvmTest :shared:testAndroidHostTest `
  :servo_webview:compileKotlinJs :servo_webview:compileKotlinWasmJs `
  :servo_webview:compileKotlinIosArm64 :androidApp:assembleDebug `
  --console=plain
```

```powershell
.\gradlew.bat :webApp:jsBrowserDevelopmentWebpack `
  :webApp:wasmJsBrowserDevelopmentWebpack --console=plain
```

```bash
./gradlew :servo_webview:jvmTest :shared:jvmTest
./gradlew :servo_webview:testAndroidHostTest :shared:testAndroidHostTest
./gradlew :shared:iosSimulatorArm64Test
```

**Native:** `cargo fmt --check`, `cargo check --release`, `cargo test --release`, `cargo clippy --all-targets --all-features -- -D warnings`. Rebuild `buildServoNative`. Windows needs MSVC + Windows SDK. Native artifacts are separate; don’t add large binaries accidentally.

**Style:** Kotlin official, existing per-target conventions, no formatting-only noise. Keep changes focused + reversible. No scratch test + accidental placeholder.

## Cross-platform contract

- Shared API does not mean equal support. Update `servo_webview/CAPABILITY_MATRIX.md`.
- Add common test + per-target test. Mark `Done`, `Partial`, `Deferred`, `Unsupported`, `Not reproducible`; don’t call `Partial` `Done`.
- State supported `mimeType`, `encoding`, `baseUrl`, `additionalHttpHeaders`, `javaScriptEnabled`, `domStorage`, `allowFileAccess`, `allowUniversalAccessFromFileUrls`.
- Android + iOS main thread. Disposal + `navigator`.
- Verify rendering + disposal + concurrency.
- Verify `evaluateJavaScript`, `evaluateJavaScriptAsync`, `injectScript`, `addUserScript`, `AT_DOCUMENT_START`, `AT_DOCUMENT_END`.
- **Security:** `origin`, `source`, `sandbox`, `onShouldOverrideUrl`, no untrusted HTML + `rendering`.

## PR checklist

- [ ] Scope + reproduction + motivation.
- [ ] No breaking changes, or migration + SemVer + deprecation.
- [ ] Public KDoc + README + `CHANGELOG`.
- [ ] Capability matrix updated.
- [ ] Regression test + platform test + skipped test reason.
- [ ] No generated + scratch + secret.
- [ ] `git diff --check`.
- [ ] Tests actually run + results honestly reported; no cached test claimed as fresh.
- [ ] Known limitations + rollback.
- [ ] Cross-platform impact + `rendering`.
- [ ] Native source rebuild + checked-in artifact policy.
- [ ] License + third-party + attribution + NOTICE preserved.

## Commit + PR

Conventional commits recommended: `fix(android): ...`, `feat(wasm): ...`, `fix(servo): ...`, `docs: ...`, `test: ...`, `ci: ...`. Small PR per backend + contract. Explain tests + limitations.

## Release contributions

Release `v0.1.1`. Version `0.1.1`, tag `v0.1.1`, `POM_VERSION`, `POM_GROUP`. Keep changelog + migration + known limitations. See `develop/plan/servo-webview-release-v0.1.1-plan.md`.

### Changelog + docs

Add `Added`, `Changed`, `Fixed`, `Known limitations`, `Native`, `Migration`. Correct stale claims. No claim all `F01–F25`.

## License

By contributing, you agree contributions are licensed under **Mozilla Public License Version 2.0**. Retain copyright + license + third-party notices + MPL Source Code Form notice. See `LICENSE`, `THIRD_PARTY_NOTICES.md`.

## ☕ Donasi

Jika library ini membantu proyek Anda, dukung pengembangan dengan mentraktir kopi:

**[Trakteer Saya](https://trakteer.id/ringga_dev/gift)**

👉 https://trakteer.id/ringga_dev/gift
