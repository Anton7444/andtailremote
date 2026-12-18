-dontwarn **
-allowaccessmodification
-repackageclasses
-keep class com.anton.tinydesk.*Activity { <init>(); }
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }
