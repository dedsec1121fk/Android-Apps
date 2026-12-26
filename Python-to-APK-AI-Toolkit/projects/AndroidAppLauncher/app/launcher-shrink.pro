# Remove unused dependency code without renaming any Android, Python or JNI entry point.
-dontobfuscate
-dontoptimize
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class com.dedsec.** { *; }
-keep class com.chaquo.** { *; }
-keep class org.torproject.** { *; }
-keep class net.freehaven.** { *; }
-keep class org.guardianproject.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
