# Add project specific ProGuard rules here.
# For more details, see http://developer.android.com/guide/developing/tools/proguard.html

# Preserve annotations, generics, and inner classes needed for reflection and serialization
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions

# App Models & Firestore Data Classes
-keep class com.example.data.model.** { *; }

# Kotlinx Serialization
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-dontwarn kotlinx.serialization.**

# WebView JavaScript Interfaces
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# LiveKit, WebRTC, AudioSwitch & JNA (JNI/FFI native bindings)
-keep class io.livekit.** { *; }
-keep class livekit.** { *; }
-keep class org.webrtc.** { *; }
-keep class com.twilio.audioswitch.** { *; }
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { *; }

-dontwarn io.livekit.**
-dontwarn livekit.**
-dontwarn org.webrtc.**
-dontwarn com.twilio.audioswitch.**
-dontwarn org.jni_zero.**
-dontwarn com.sun.jna.**
-dontwarn gov.nist.**
-dontwarn javax.sip.**
-dontwarn android.javax.sip.**
-dontwarn com.auth0.android.jwt.**

# Optional desktop/JDK/logging/TLS references in transitive dependencies (JNA, JAIN-SIP, OkHttp, gRPC, Firebase)
-dontwarn java.awt.**
-dontwarn javax.naming.**
-dontwarn javax.annotation.**
-dontwarn javax.management.**
-dontwarn sun.misc.Unsafe
-dontwarn org.apache.log4j.**
-dontwarn org.slf4j.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn io.grpc.**
-dontwarn com.google.protobuf.**

# Google Mobile Ads SDK (AdMob — Families Self-Certified)
-keep class com.google.android.gms.ads.** { *; }
-dontwarn com.google.android.gms.ads.**
-dontwarn com.google.android.gms.internal.ads.**

# Preserve line numbers and source file names for Google Play Console ANR and crash analysis
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
