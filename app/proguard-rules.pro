# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.lumina.tv.**$$serializer { *; }
-keepclassmembers class com.lumina.tv.** {
    *** Companion;
}
-keepclasseswithmembers class com.lumina.tv.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**

# ZXing
-dontwarn com.google.zxing.**

# Media3 ExoPlayer
-dontwarn androidx.media3.**

# libass-android (ass-kt JNI + ass-media reflection on MatroskaExtractor)
-keep class io.github.peerless2012.ass.** { *; }
-keep class androidx.media3.extractor.mkv.MatroskaExtractor { *; }

# pinyin4j (loads /pinyindb/unicode_to_hanyu_pinyin.txt resource)
-dontwarn net.sourceforge.pinyin4j.**
-keep class net.sourceforge.pinyin4j.** { *; }

