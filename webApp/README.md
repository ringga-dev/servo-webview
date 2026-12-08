# ServoWebView — Web Sample

Sampel khusus target web (JS/Wasm) untuk library `servo_webview`.
Berbeda dari katalog 16 halaman di module `shared`, aplikasi ini adalah satu
halaman demo yang dirancang untuk yang benar-benar bekerja di `<iframe>`:

- Konten demo lokal (`srcdoc`): counter JS, tombol `postMessage`, `console.*`,
  dan `<input type="file">` (pemilih bawaan browser).
- Address bar + navigasi (back/forward/reload/stop), termasuk demo
  pemblokiran `blocked.example` lewat `onShouldOverrideUrl`.
- Panel state real-time (`currentUrl`, judul, loading, zoom, histori, engine).
- Tombol evaluasi JS: callback, `injectScript`, dan typed helpers
  (`evaluateJavaScriptAsInt`/`AsBoolean`).
- Zoom & scroll imperatif.
- User script `AT_DOCUMENT_START`/`AT_DOCUMENT_END` (banner biru pada demo lokal).
- Panel log untuk `onMessage`, console forwarding, dan lifecycle.

Yang **tidak** bisa dilakukan backend web (jujur ditampilkan di UI): unduhan
tidak bisa dicegat, header kustom tidak bisa ditempelkan ke navigasi iframe,
klik tautan in-page tidak bisa dicegat, dan evaluasi/inject hanya bekerja
untuk dokumen same-origin/srcdoc.

## Menjalankan

```bash
# Wasm (disarankan)
./gradlew :webApp:wasmJsBrowserDevelopmentRun

# JS
./gradlew :webApp:jsBrowserDevelopmentRun
```

Dev server Kotlin/Wasm/JS akan mencetak URL lokal (biasanya
`http://localhost:8080`). Sumber UI ada di
`src/webMain/kotlin/ngga/ring/servo_webview/WebSampleApp.kt`.

## Verifikasi build

```bash
./gradlew :webApp:compileKotlinWasmJs :webApp:compileKotlinJs
```
