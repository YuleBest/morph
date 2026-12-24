# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keepclassmembers class com.yule.morph.** {
    *** Companion;
}
-keepclasseswithmembers class com.yule.morph.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.yule.morph.**$$serializer { *; }

# Miuix / Compose Multiplatform
-dontwarn top.yukonga.miuix.**

# Commons Compress (optional codec bridges not bundled)
-dontwarn com.github.luben.**
-dontwarn org.brotli.**
-dontwarn net.jpountz.**
-dontwarn org.xerial.**
-dontwarn org.tukaani.**
-dontwarn org.apache.commons.compress.**

# PDFBox Android: BouncyCastle intentionally excluded (unencrypted merge/extract only; AAR rules cover its keeps)
-dontwarn org.bouncycastle.**
-dontwarn javax.mail.**
-dontwarn javax.annotation.**

# Junrar (pure Java RAR extraction)
-keep class com.github.junrar.** { *; }

# SnakeYAML / Jsoup / CommonMark
-dontwarn org.jspecify.**
-dontwarn com.google.re2j.**
-keep class org.yaml.snakeyaml.** { *; }
-keep class org.commonmark.** { *; }
-keep class org.jsoup.** { *; }
