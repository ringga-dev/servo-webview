# Keep JS-to-Kotlin bridge methods annotated with @JavascriptInterface on Android WebView
-keepattributes *Annotation*
-keepclassmembers class ngga.ring.servo_webview.webview.** {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class ngga.ring.servo_webview.webview.AndroidMessageBridge { *; }
