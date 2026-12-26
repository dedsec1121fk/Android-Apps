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
# MediaPipe loads its JNI wrappers and generated protobuf messages by name.
-keep class com.google.mediapipe.tasks.genai.llminference.jni.proto.** { *; }
-keepclassmembers class com.google.mediapipe.** { native <methods>; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }
-keep class org.conscrypt.** { *; }
-keep class org.bouncycastle.**$Mappings { *; }
-keep class org.bouncycastle.** extends java.security.Provider { *; }
-keep class org.bouncycastle.jcajce.provider.** { public <init>(...); }
# Generated nullability/field metadata absent from the bundled protobuf-lite runtime.
-dontwarn com.google.protobuf.Internal$ProtoMethodMayReturnNull
-dontwarn com.google.protobuf.Internal$ProtoNonnullApi
-dontwarn com.google.protobuf.ProtoField
-dontwarn com.google.protobuf.ProtoPresenceBits
-dontwarn com.google.protobuf.ProtoPresenceCheckedField
# Commons Compress probes this optional JNI codec. The Explorer supports its existing
# ZIP/XZ formats and does not bundle or advertise the optional Zstandard decoder.
-dontwarn com.github.luben.zstd.ZstdInputStream
