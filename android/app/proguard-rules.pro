# kotlinx-serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keep,includedescriptorclasses class top.wenmo.arena.**$$serializer { *; }
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
# Retrofit / OkHttp
-keepattributes Signature, Exceptions
-dontwarn okhttp3.internal.platform.**
-dontwarn org.codehaus.mojo.animal_sniffer.*
# WebRTC
-keep class org.webrtc.** { *; }
# Coil（图片加载：头像与主页背景）
-keep class coil3.** { *; }
-dontwarn coil3.**
-dontwarn okhttp3.**
-dontwarn okio.**

# 液态玻璃（Kyant0 Backdrop：AGSL 着色器与图形层）
-keep class com.kyant.backdrop.** { *; }
-keep class com.kyant.shapes.** { *; }
-dontwarn com.kyant.backdrop.**
-dontwarn com.kyant.shapes.**
