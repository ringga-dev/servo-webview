# ServoWebView — Sample Apps (module `shared`)

Semua implementasi library di `servo_webview` didemonstrasikan di sample app ini,
**satu fitur per halaman**. Halaman Home menampilkan katalog (`SampleDestination`),
lalu tiap contoh bisa dibuka dan dikembalikan dengan tombol `< Kembali`.
Navigasinya manual (state di `App.kt`), tanpa navigation library.

| # | Halaman | API yang didemonstrasikan |
| --- | --- | --- |
| 1 | Basic Browser (URL) | `ServoWebView`, `rememberWebViewState`, `rememberWebViewNavigator`, `loadUrl`, `goBack`/`goForward`, `reload`, overlay Compose |
| 2 | Memuat Inline HTML | `rememberWebViewStateWithHtml(html, baseUrl, mimeType, encoding)`, `navigator.loadHtml` |
| 3 | Memuat File Lokal | `rememberWebViewStateWithFile`, `navigator.loadFile`, `normalizeFilePathToUri` |
| 4 | Observasi WebViewState | `content`, `currentUrl`, `pageTitle`, `loadingState`, `isLoading`, `progress`, `zoom`, `canGoBack`, `canGoForward`, `lastError`, `engineType`, `engineName`, `clearError()` |
| 5 | Kontrol Navigasi | `loadUrl(url, additionalHttpHeaders)`, `reload`, `stopLoading`, `goBack`, `goForward` |
| 6 | Zoom & Scroll | `setZoom`, `clampZoom`, `WEBVIEW_MIN_ZOOM`, `WEBVIEW_MAX_ZOOM`, `scrollBy`, `scrollTo` |
| 7 | Evaluasi JavaScript | `evaluateJavaScript` (callback), `injectScript`, `evaluateJavaScriptAsync` (suspend) |
| 8 | Message Bridge (JS -> Kotlin) | `onMessage`, `window.servoWebView.postMessage(...)`, `WebViewSettings.enableMessageBridge` |
| 9 | Console Forwarding | `onConsoleMessage`, `WebViewConsoleMessage`, `ConsoleLevel` (DEBUG..ERROR) |
| 10 | User Script | `WebViewSettings.userScripts`, `WebViewUserScript`, `ScriptInjectionTime.AT_DOCUMENT_START`/`AT_DOCUMENT_END`, `navigator.addUserScript` (kedua overload) |
| 11 | Interception URL & Error | `onShouldOverrideUrl`, `WebViewError` (code/description/url), `lastError`, `clearError()`, `WebViewLoadingState.Error` |
| 12 | WebViewSettings | Semua field `WebViewSettings`: `javaScriptEnabled`, `domStorageEnabled`, `allowFileAccess`, `allowUniversalAccessFromFileUrls`, `userAgent`, `supportZoom`, `initialZoom`, `mediaPlaybackRequiresUserGesture`, `backgroundColorArgb`, `enableMessageBridge`, `userScripts` |
| 13 | Lifecycle Callback | `onCreated`, `onDispose` (notifikasi `onDispose` muncul di Home setelah kembali) |
| 14 | Engine Info & Utilities | `currentWebEngineType()`, `currentWebEngineName()`, `WebEngineType`, `WebViewContent` (Url/Html/File), `clampZoom`, `normalizeFilePathToUri`, `injectBaseUrlIntoHtml` |
| 15 | Download Listener | `onDownloadStart`, `WebViewDownloadStart` (Android & iOS; klik tautan PDF pada halaman contoh) |
| 16 | File Chooser | `<input type="file">` membuka pemilih dokumen sistem di Android; JS memilih nama file terpilih lewat event `change` |

Catatan:

- Plumbing `WebViewNavigator.attachController/detachController` dan `WebViewPlatformController`
  dikelola internal oleh `ServoWebView` per platform (lihat contoh 13), jadi pemakai cukup memakai navigator.
- Kemampuan tiap fitur berbeda antar platform (Android/iOS/Servo JNI/JS/Wasm) —
  lihat `servo_webview/CAPABILITY_MATRIX.md`. Kegagalan tertentu (file tidak ada, URL tidak valid,
  `stopLoading`) bisa bersifat platform-dependent, yang justru terlihat dari state di contoh 4 dan 11.
- File sumber: `shared/src/commonMain/kotlin/ngga/ring/servo_webview/samples/`
  (`SampleCatalog.kt` = katalog + scaffold, sisanya satu file per kelompok fitur).
