# Security Policy

## Supported versions

Security fixes are applied to the latest `v0.1.x` / `0.1.x`, especially `v0.1.2`, and `master`. Older `v0.1.0` / `v0.1.1` receive best-effort fixes only. No other version is guaranteed.

## Reporting a vulnerability

**Do not open public issue / PR / discussion for security vulnerabilities.** Use GitHub private vulnerability reporting:

```text
https://github.com/ringga-dev/servo-webview/security/advisories/new
```

Or contact `@ringga-dev` privately. Include:

- Affected version + platform + OS + architecture + rendering backend.
- `ServoWebView`, Android `WebView`, iOS `WKWebView`, Servo JNI + prebuilt + JS + Wasm details.
- Clear reproduction + impact + affected configuration.
- Proof of concept, minimal + safe test.
- `origin`, `sandbox`, `javaScriptEnabled`, `enableMessageBridge`, `onShouldOverrideUrl`, `allowFileAccess`, `allowUniversalAccessFromFileUrls`, `mimeType`, `baseUrl`.
- Suggested fix + mitigation.
- Whether secrets / private content were exposed. **Do not paste real secrets.**

We will acknowledge when possible, investigate, coordinate disclosure + patched release. No response-time guarantee.

## Scope

Particular attention: untrusted HTML + JS + `window.servoWebView`, console + user scripts, `origin`, `source`, `sandbox`, `CSP`, `X-Frame-Options`, `frame-ancestors`, `Content-Security-Policy`, `script-src`.

- `evaluateJavaScript`, `evaluateJavaScriptAsync`, `injectScript`, `addUserScript`.
- `onMessage`, `onConsoleMessage`, `onShouldOverrideUrl`.
- `file://`, `FILE://`, `data:`, `javascript:`, `http`, `https`.
- `normalizeFilePathToUri`, `baseUrl`, `mimeType`, `encoding`.
- `loadFile`, `loadFileURL`, `allowingReadAccessToURL`, `allowFileAccess`, `allowUniversalAccessFromFileUrls`.
- Native runtime + rendering issues.
- Build + release artifact + supply-chain issues.
- Secrets in `local.properties`, `github-release-secrets.txt`, `.env`, CI logs + artifacts + repo.

## Safe testing

Test with non-production content + accounts + tokens + origins. Do not test against others’ infrastructure + private data. Don’t exfiltrate secrets. Do not publish unpatched vulnerabilities.
