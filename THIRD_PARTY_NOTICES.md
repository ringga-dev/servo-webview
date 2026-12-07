# Third-Party Notices

ServoWebView itself is **Mozilla Public License Version 2.0 (MPL-2.0)**; see `LICENSE`. Contributions retain existing copyright + attribution. This file does not replace any upstream `LICENSE`, `COPYING`, `NOTICE`, `COPYRIGHT`, `AUTHORS`, `THIRD_PARTY`, `license.html`, source offer, or patent + trademark notice.

**Do not delete upstream notices** from source + packaged + prebuilt + native + JS + Android + iOS artifacts. Publish corresponding source + relicensing + notices where required.

## Project dependencies

Examples from `gradle/libs.versions.toml`, `servo_webview/build.gradle.kts`, `servo_webview/native/Cargo.toml`, `webApp`, `shared`, `androidApp`, `desktopApp`, `iosApp`, Kotlin Native + Gradle + Compose + AndroidX + `kotlin-wrappers` + `kotlinx-coroutines`. Consult each dependency version + upstream `LICENSE`, `NOTICE`, `COPYING`, `COPYRIGHT`, package metadata + repository. No assumption that all dependencies are MPL.

**AndroidX WebKit** `androidx.webkit:webkit`, currently `1.15.0`, is added. Verify actual packaged version + license + NOTICE.

## Servo + native runtimes

Servo `v0.8.0` / `servo_webview_jni` embedding. Servo upstream is MPL-2.0; Servo's bundled `license.html` also lists additional components + licenses + copyrights.

If `servo_webview/prebuilt` artifacts are distributed, preserve + ship runtime notices, including Servo `resource_protocol/license.html`, upstream `license.html`, `COPYING`, `LICENSE`, `NOTICE`, `COPYRIGHT`, `AUTHORS`, `THIRD_PARTY`, fonts + resource notices + source provenance + checksums. Platform runtimes can contain **FFmpeg**, **MoltenVK**, **FreeType**, **Unicode**, **OpenSSL/libcrypto**, **libGLESv2**, **Vulkan**, **D3D**, **Metal**, **GTK**, **GStreamer**, **HarfBuzz**, **WebKit**, other native components. Do not infer license from filename; verify actual version + build configuration + shipped file.

**FFmpeg** licensing varies with build flags (LGPL/GPL and optional components); preserve `FFmpeg` `COPYING`, `COPYING.LGPL`, `COPYING.GPL`, `LICENSE`, `README`, **corresponding source + written offer** + rebuild instructions + downstream obligations as applicable.

**macOS `Servo.app`**, **Windows `servoshell.exe`**, **Linux `servo` / `servoshell`**, **Linux `lib`**, **`named_resources`**, **`resource_protocol`**, `resources`. Do not add artifacts without license review.

### Locate notices in current checkout

```powershell
Get-ChildItem -Recurse -File servo_webview\prebuilt -Include 'LICENSE*','COPYING*','NOTICE*','COPYRIGHT*','license.html' -ErrorAction SilentlyContinue
```

Servo `license.html` known locations include:

```text
servo_webview/prebuilt/windows-x86_64/servo/resources/resource_protocol/license.html
servo_webview/prebuilt/linux-x86_64/servo/resources/resource_protocol/license.html
servo_webview/prebuilt/linux-aarch64/servo/resources/resource_protocol/license.html
servo_webview/prebuilt/macos-x86_64/Servo.app/Contents/Resources/resource_protocol/license.html
servo_webview/prebuilt/macos-aarch64/Servo.app/Contents/Resources/resource_protocol/license.html
```

**Because native + `prebuilt` artifacts are `.gitignore`d here, their absence from `git ls-files` is not permission to remove notices from published packages.**

## Contributor + generated content

Retain contributor copyright + license + attribution. Generated `kotlin-js-store`, `build`, `.gradle`, `.kotlin`, `native/target`, test output are not shipped.

No additional restrictions are imposed on ServoWebView recipients beyond MPL-2.0 + separate third-party licenses.
