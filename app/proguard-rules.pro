# Keep Skydive agent action models and service entry points
-keep class com.skydive.android.agent.** { *; }
-keep class com.skydive.android.auth.** { *; }
-keep class com.skydive.android.llm.** { *; }
-keep class com.skydive.android.data.** { *; }
-keep class com.skydive.android.accessibility.SkydiveAccessibilityService { *; }
-keep class com.skydive.android.service.SkydiveForegroundService { *; }

# Keep OkHttp / Security Crypto / Tink internals clean under R8
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.google.crypto.tink.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
