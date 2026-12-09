-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.auraweb.tv.MainActivity$AuraJsBridge { *; }
-dontwarn com.auraweb.tv.**
