# ------------------------------------------------------------------------------
# German Uni Advisor — R8 / ProGuard Keep Rules
# ------------------------------------------------------------------------------

# Preserve line numbers and annotations for clean diagnostics (no telemetry SDKs)
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keepattributes SourceFile, LineNumberTable

# kotlinx.serialization (generated serializers & companion objects)
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}

-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    @kotlinx.serialization.Serializable *;
}

-keep,includedescriptorclasses class com.example.data.**$$serializer { *; }
-keepclassmembers class com.example.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Preserve kotlinx.coroutines & Kotlin metadata needed by serialization
-keep class kotlin.Metadata { *; }
-dontwarn kotlinx.serialization.**

# OkHttp3 & Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-keepclassmembers class okhttp3.internal.publicsuffix.PublicSuffixDatabase {
    public static okhttp3.internal.publicsuffix.PublicSuffixDatabase get();
}

# Android WebView print adapter & TextToSpeech callbacks
-keepclassmembers class * extends android.webkit.WebViewClient {
    public void onPageFinished(android.webkit.WebView, java.lang.String);
}
-keepclassmembers class * extends android.speech.tts.UtteranceProgressListener {
    *;
}
