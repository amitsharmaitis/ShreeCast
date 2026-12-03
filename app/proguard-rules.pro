# ShreeCast ProGuard / R8 Rules

# jUPnP / UPnP / DLNA
-keep class org.jupnp.** { *; }
-dontwarn org.jupnp.**
-keepclassmembers class * {
    @org.jupnp.binding.annotations.* <fields>;
    @org.jupnp.binding.annotations.* <methods>;
}
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations

# SLF4J & Logback Android
-keep class org.slf4j.** { *; }
-keep class ch.qos.logback.** { *; }
-dontwarn org.slf4j.**
-dontwarn ch.qos.logback.**
-dontwarn javax.naming.**
-dontwarn javax.mail.**
-dontwarn javax.servlet.**
-dontwarn org.codehaus.janino.**
-dontwarn org.codehaus.commons.compiler.**

# Coil 3 image/video decoding
-keep class coil3.** { *; }
-dontwarn coil3.**

# XML Pull SAX driver & unused jUPnP desktop Jetty/Servlet transports
-keep class org.xmlpull.v1.** { *; }
-dontwarn org.eclipse.jetty.**
-dontwarn javax.servlet.**
-dontwarn jakarta.servlet.**

# Android DataStore & Coroutines
-dontwarn kotlinx.coroutines.debug.**

# ZXing & CameraX
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**
-dontwarn androidx.camera.**
