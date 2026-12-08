package ngga.ring.servo_webview.samples

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ngga.ring.servo_webview.webview.currentWebEngineName
import ngga.ring.servo_webview.webview.currentWebEngineType

enum class SampleCategory(val label: String) {
    All("Semua"),
    CoreContent("Konten & State"),
    NavigationViewport("Navigasi & Viewport"),
    JsInterop("JS & Bridge"),
    EnginePlatform("Engine & Platform"),
}

/**
 * Katalog semua contoh penggunaan library ServoWebView di sample app ini.
 *
 * Setiap entri adalah satu halaman yang mendemonstrasikan satu fitur/API
 * library secara terpisah ("satu per satu"), dari yang paling dasar
 * (memuat URL) sampai utility murni (`clampZoom`, `normalizeFilePathToUri`,
 * `injectBaseUrlIntoHtml`).
 */
enum class SampleDestination(
    val title: String,
    val description: String,
    val apis: List<String>,
    val category: SampleCategory,
) {
    BasicBrowser(
        title = "1. Basic Browser (URL)",
        description = "Browser minimal: state URL, toolbar navigasi, progress loading, dan overlay Compose di atas WebView.",
        apis = listOf("ServoWebView", "rememberWebViewState", "rememberWebViewNavigator", "loadUrl", "goBack/goForward", "reload"),
        category = SampleCategory.CoreContent,
    ),
    LoadHtml(
        title = "2. Memuat Inline HTML",
        description = "Render HTML dari string dengan baseUrl, mimeType, dan encoding, baik dari state awal maupun lewat navigator.loadHtml.",
        apis = listOf("rememberWebViewStateWithHtml", "navigator.loadHtml", "baseUrl", "mimeType", "encoding"),
        category = SampleCategory.CoreContent,
    ),
    LoadFile(
        title = "3. Memuat File Lokal",
        description = "Muat file lokal lewat rememberWebViewStateWithFile dan navigator.loadFile, termasuk preview normalisasi path ke file:// URI.",
        apis = listOf("rememberWebViewStateWithFile", "navigator.loadFile", "normalizeFilePathToUri"),
        category = SampleCategory.CoreContent,
    ),
    StateObservation(
        title = "4. Observasi WebViewState",
        description = "Semua properti state yang bisa diobservasi Compose: content, currentUrl, pageTitle, loadingState, progress, zoom, histori, error, dan engine.",
        apis = listOf("WebViewState", "currentUrl", "pageTitle", "loadingState", "isLoading", "progress", "zoom", "canGoBack", "canGoForward", "lastError", "clearError", "engineType", "engineName"),
        category = SampleCategory.CoreContent,
    ),
    NavigationControls(
        title = "5. Kontrol Navigasi",
        description = "loadUrl dengan header tambahan, reload, stopLoading, goBack, dan goForward sebagai perintah imperatif satu per satu.",
        apis = listOf("loadUrl + headers", "reload", "stopLoading", "goBack", "goForward"),
        category = SampleCategory.NavigationViewport,
    ),
    ZoomAndScroll(
        title = "6. Zoom & Scroll",
        description = "Ubah zoom halaman (ter-clamp ke 0.25f..5.0f) dan gulung halaman secara imperatif lewat navigator.",
        apis = listOf("setZoom", "clampZoom", "WEBVIEW_MIN_ZOOM", "WEBVIEW_MAX_ZOOM", "scrollBy", "scrollTo"),
        category = SampleCategory.NavigationViewport,
    ),
    JavaScriptEvaluation(
        title = "7. Evaluasi JavaScript",
        description = "Tiga cara menjalankan JS: evaluateJavaScript (callback), injectScript (alias), dan evaluateJavaScriptAsync (suspend).",
        apis = listOf("evaluateJavaScript", "injectScript", "evaluateJavaScriptAsync"),
        category = SampleCategory.JsInterop,
    ),
    MessageBridge(
        title = "8. Message Bridge (JS -> Kotlin)",
        description = "Halaman memanggil window.servoWebView.postMessage(...) dan Kotlin menerimanya lewat onMessage. Bisa dimatikan lewat WebViewSettings.enableMessageBridge.",
        apis = listOf("onMessage", "window.servoWebView.postMessage", "enableMessageBridge"),
        category = SampleCategory.JsInterop,
    ),
    ConsoleForwarding(
        title = "9. Console Forwarding",
        description = "Output console.* dari halaman diteruskan ke Kotlin lewat onConsoleMessage, lengkap dengan level DEBUG s/d ERROR.",
        apis = listOf("onConsoleMessage", "WebViewConsoleMessage", "ConsoleLevel"),
        category = SampleCategory.JsInterop,
    ),
    UserScripts(
        title = "10. User Script",
        description = "Script persisten yang disuntikkan otomatis (AT_DOCUMENT_START / AT_DOCUMENT_END) lewat WebViewSettings.userScripts dan navigator.addUserScript.",
        apis = listOf("WebViewUserScript", "ScriptInjectionTime", "addUserScript", "userScripts"),
        category = SampleCategory.JsInterop,
    ),
    UrlInterceptionAndErrors(
        title = "11. Interception URL & Error",
        description = "Blokir navigasi tertentu lewat onShouldOverrideUrl, dan tangani WebViewError (code/description/url) dari state.lastError.",
        apis = listOf("onShouldOverrideUrl", "WebViewError", "lastError", "clearError", "WebViewLoadingState.Error"),
        category = SampleCategory.NavigationViewport,
    ),
    WebViewSettingsShowcase(
        title = "12. WebViewSettings",
        description = "Semua opsi WebViewSettings: JavaScript, DOM storage, akses file, user-agent, zoom awal, media gesture, warna background, dan message bridge.",
        apis = listOf("WebViewSettings", "javaScriptEnabled", "domStorageEnabled", "allowFileAccess", "allowUniversalAccessFromFileUrls", "userAgent", "supportZoom", "initialZoom", "mediaPlaybackRequiresUserGesture", "backgroundColorArgb", "enableMessageBridge", "userScripts"),
        category = SampleCategory.EnginePlatform,
    ),
    LifecycleCallbacks(
        title = "13. Lifecycle Callback",
        description = "Callback onCreated saat engine siap dan onDispose saat WebView keluar dari komposisi (bukti muncul di halaman Home setelah kembali).",
        apis = listOf("onCreated", "onDispose"),
        category = SampleCategory.EnginePlatform,
    ),
    EngineAndUtilities(
        title = "14. Engine Info & Utilities",
        description = "Informasi engine aktif plus utility murni library: clampZoom, normalizeFilePathToUri, injectBaseUrlIntoHtml, dan hierarki WebViewContent.",
        apis = listOf("currentWebEngineType", "currentWebEngineName", "WebEngineType", "WebViewContent", "clampZoom", "normalizeFilePathToUri", "injectBaseUrlIntoHtml"),
        category = SampleCategory.EnginePlatform,
    ),
    DownloadListener(
        title = "15. Download Listener",
        description = "Permintaan unduhan dari halaman dicegat lewat onDownloadStart (Android & iOS). Klik tautan PDF di halaman, lalu lihat detail unduhan yang diterima host.",
        apis = listOf("onDownloadStart", "WebViewDownloadStart"),
        category = SampleCategory.EnginePlatform,
    ),
    FileChooser(
        title = "16. File Chooser",
        description = "Input file di halaman membuka pemilih file sistem di Android (ActivityResult). Di browser, pemilih bawaan browser yang bekerja; backend JVM belum mendukung.",
        apis = listOf("<input type=file>", "onShowFileChooser (Android)"),
        category = SampleCategory.EnginePlatform,
    ),
    ;

    val indexNumber: Int get() = ordinal + 1
    val indexBadge: String get() = indexNumber.toString().padStart(2, '0')
    val shortTitle: String get() = title.substringAfter(". ", title)
}

/** Normalisasi input alamat di sample: tambahkan https:// bila belum ada scheme. */
fun normalizeSampleUrl(input: String): String {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return "https://servo.org"
    return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
        trimmed
    } else {
        "https://$trimmed"
    }
}

@Composable
private fun categoryAccentColor(category: SampleCategory): Color {
    val colors = SampleTheme.colors
    return when (category) {
        SampleCategory.All -> colors.accent
        SampleCategory.CoreContent -> colors.accent
        SampleCategory.NavigationViewport -> colors.teal
        SampleCategory.JsInterop -> colors.indigo
        SampleCategory.EnginePlatform -> colors.amber
    }
}

@Composable
private fun categorySoftColor(category: SampleCategory): Color {
    val colors = SampleTheme.colors
    return when (category) {
        SampleCategory.All -> colors.accentSoft
        SampleCategory.CoreContent -> colors.accentSoft
        SampleCategory.NavigationViewport -> colors.tealSoft
        SampleCategory.JsInterop -> colors.indigoSoft
        SampleCategory.EnginePlatform -> colors.amberSoft
    }
}

/**
 * Scaffold satu halaman contoh: top bar ramping satu baris agar WebView mendapat ruang maksimal,
 * dilengkapi laci info API yang bisa dibuka/tutup serta tombol ganti tema.
 */
@Composable
fun SampleScaffold(
    destination: SampleDestination,
    onBack: () -> Unit,
    isDarkTheme: Boolean = false,
    onToggleTheme: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = SampleTheme.colors
    var infoExpanded by remember(destination) { mutableStateOf(false) }
    val catColor = categoryAccentColor(destination.category)
    val catSoft = categorySoftColor(destination.category)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        Surface(
            color = colors.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SampleIconButton(
                        glyph = SampleIconGlyph.Back,
                        onClick = onBack,
                        containerColor = colors.surfaceSubtle,
                        borderColor = colors.border,
                    )

                    Surface(
                        color = catSoft,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = destination.indexBadge,
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = catColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = destination.shortTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = destination.category.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                            maxLines = 1,
                        )
                    }

                    Surface(
                        onClick = { infoExpanded = !infoExpanded },
                        shape = CircleShape,
                        color = if (infoExpanded) colors.accentSoft else colors.surfaceSubtle,
                        border = BorderStroke(1.dp, if (infoExpanded) colors.accent.copy(alpha = 0.4f) else colors.border),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            SampleIcon(
                                glyph = SampleIconGlyph.Info,
                                size = 14.dp,
                                tint = if (infoExpanded) colors.accent else colors.textSecondary,
                            )
                            Text(
                                text = "${destination.apis.size} API",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = if (infoExpanded) colors.accent else colors.textSecondary,
                            )
                        }
                    }

                    if (onToggleTheme != null) {
                        SampleIconButton(
                            glyph = if (isDarkTheme) SampleIconGlyph.Sun else SampleIconGlyph.Moon,
                            onClick = onToggleTheme,
                            containerColor = colors.surfaceSubtle,
                            borderColor = colors.border,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = infoExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.surfaceSubtle.copy(alpha = 0.55f))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = destination.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            destination.apis.forEach { api ->
                                SampleApiChip(name = api)
                            }
                        }
                    }
                }

                HorizontalDivider(color = colors.border)
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            content()
        }
    }
}

/**
 * Halaman daftar semua contoh (Home) bergaya "Precision Engine Lab":
 * header telemetri engine, pencarian real-time, filter kategori, dan grid kartu adaptif.
 */
@Composable
fun SampleHome(
    onOpen: (SampleDestination) -> Unit,
    lifecycleNote: String?,
    onClearLifecycleNote: () -> Unit,
    isDarkTheme: Boolean = false,
    onToggleTheme: (() -> Unit)? = null,
) {
    val colors = SampleTheme.colors
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(SampleCategory.All) }

    val filteredDestinations = remember(searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        SampleDestination.entries.filter { item ->
            val matchesCat = selectedCategory == SampleCategory.All || item.category == selectedCategory
            val matchesQuery = q.isEmpty() ||
                item.title.lowercase().contains(q) ||
                item.description.lowercase().contains(q) ||
                item.apis.any { it.lowercase().contains(q) }
            matchesCat && matchesQuery
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        // Header Observatory
        Surface(
            color = colors.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(colors.accent),
                        )
                        Text(
                            text = "SERVO WEBVIEW",
                            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.4.sp),
                            fontWeight = FontWeight.Bold,
                            color = colors.accent,
                        )
                        Surface(
                            color = colors.surfaceSubtle,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, colors.border),
                        ) {
                            Text(
                                text = "SAMPLE LAB",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }

                    if (onToggleTheme != null) {
                        SampleIconButton(
                            glyph = if (isDarkTheme) SampleIconGlyph.Sun else SampleIconGlyph.Moon,
                            onClick = onToggleTheme,
                            containerColor = colors.surfaceSubtle,
                            borderColor = colors.border,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Katalog Fitur Interaktif",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                )
                Text(
                    text = "Eksplorasi lengkap API ServoWebView — satu modul fokus per halaman.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 3.dp),
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    SampleStatusPill(
                        text = "${currentWebEngineName()} · ${currentWebEngineType().name}",
                        dotColor = colors.teal,
                        containerColor = colors.tealSoft,
                        contentColor = colors.teal,
                    )
                    Surface(
                        color = colors.surfaceSubtle,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, colors.border),
                    ) {
                        Text(
                            text = "${filteredDestinations.size}/${SampleDestination.entries.size} modul",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Search bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceSubtle)
                        .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SampleIcon(
                        glyph = SampleIconGlyph.Search,
                        size = 16.dp,
                        tint = colors.textMuted,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Cari modul atau API (mis. zoom, postMessage, download)...",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = colors.textPrimary,
                                fontSize = 13.sp,
                            ),
                            cursorBrush = SolidColor(colors.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Text(
                            text = "Reset",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { searchQuery = "" }
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Filter kategori
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SampleCategory.entries.forEach { cat ->
                        val selected = selectedCategory == cat
                        val catAccent = categoryAccentColor(cat)
                        Surface(
                            onClick = { selectedCategory = cat },
                            shape = CircleShape,
                            color = if (selected) catAccent else colors.surfaceSubtle,
                            border = BorderStroke(
                                1.dp,
                                if (selected) catAccent else colors.border,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (!selected && cat != SampleCategory.All) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(catAccent),
                                    )
                                }
                                Text(
                                    text = cat.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) colors.onAccent else colors.textSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = colors.border)

        if (lifecycleNote != null) {
            SampleBanner(
                message = lifecycleNote,
                isError = false,
                actionLabel = "Tutup",
                onAction = onClearLifecycleNote,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }

        if (filteredDestinations.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Tidak ada modul yang cocok",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Coba kata kunci lain atau tampilkan semua kategori.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    SampleActionButton(
                        label = "Tampilkan Semua",
                        onClick = {
                            searchQuery = ""
                            selectedCategory = SampleCategory.All
                        },
                        style = SampleButtonStyle.Primary,
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 300.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(filteredDestinations, key = { it.name }) { destination ->
                    SampleCatalogCard(
                        destination = destination,
                        onClick = { onOpen(destination) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SampleCatalogCard(
    destination: SampleDestination,
    onClick: () -> Unit,
) {
    val colors = SampleTheme.colors
    val catColor = categoryAccentColor(destination.category)
    val catSoft = categorySoftColor(destination.category)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = catSoft,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = destination.indexBadge,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = catColor,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }

                Surface(
                    color = colors.surfaceSubtle,
                    shape = CircleShape,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(catColor),
                        )
                        Text(
                            text = destination.category.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary,
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                SampleIcon(
                    glyph = SampleIconGlyph.ChevronRight,
                    size = 16.dp,
                    tint = colors.textMuted,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = destination.shortTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(modifier = Modifier.height(5.dp))

            Text(
                text = destination.description,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                destination.apis.take(3).forEach { api ->
                    SampleApiChip(name = api)
                }
                if (destination.apis.size > 3) {
                    Text(
                        text = "+${destination.apis.size - 3}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = catColor,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

/** Satu baris label-nilai untuk panel observasi state. */
@Composable
fun InfoRow(label: String, value: String) {
    val colors = SampleTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
            modifier = Modifier.weight(0.42f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = colors.textPrimary,
            modifier = Modifier.weight(0.58f),
        )
    }
}

/** Panel log (terbaru di atas) yang dipakai contoh JS/console/message. */
@Composable
fun LogPanel(
    title: String,
    lines: List<String>,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    emptyText: String = "Belum ada log. Interaksi dengan halaman atau tombol di atas.",
) {
    SampleTerminalLogPanel(
        title = title,
        lines = lines,
        onClear = onClear,
        modifier = modifier,
        emptyText = emptyText,
    )
}
