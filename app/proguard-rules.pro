# iSmartPlayer Release ProGuard / R8 rules
-keep class com.ismartplayer.domain.model.** { *; }
-keep class androidx.media3.** { *; }
-keep class com.ismartplayer.core.database.entity.** { *; }

# Keep Kotlinx Serialization generated serializers (OpenSubtitles API models)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.ismartplayer.data.repository.OpenSubtitlesRepository$** { *; }
-keepclassmembers class com.ismartplayer.data.repository.OpenSubtitlesRepository$** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep optional / transitive JVM-only warnings clean under R8
-dontwarn javax.security.sasl.**
-dontwarn org.ietf.jgss.**
-dontwarn org.bouncycastle.**
-dontwarn com.hierynomus.**
-dontwarn org.apache.commons.net.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn coil3.PlatformContext
-dontwarn java.lang.management.**
-dontwarn javax.naming.**
-dontwarn javax.el.**
-dontwarn net.engio.mbassy.dispatch.el.**

# NextLib Media3 FFmpeg extensions & JNI callbacks
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class androidx.media3.decoder.VideoDecoderOutputBuffer { *; }
-keep class io.github.anilbeesetti.nextlib.** { *; }
-dontwarn io.github.anilbeesetti.nextlib.**

# TinyASR on-device speech recognition JNI bridge
-keep class com.ismartplayer.core.asr.TinyAsrNative { *; }
-dontwarn com.ismartplayer.core.asr.TinyAsrNative

