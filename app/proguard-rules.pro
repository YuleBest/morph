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


# Commons Compress: keep core classes (some codecs init static factories via optional classes)
-keep class org.apache.commons.compress.** { *; }
-dontwarn com.github.luben.**
-dontwarn org.brotli.**
-dontwarn net.jpountz.**
-dontwarn org.xerial.**
-dontwarn org.tukaani.**
-dontwarn org.apache.commons.compress.**

# PDFBox Android: BouncyCastle and desktop JPEG2000/AWT bridges excluded (unencrypted merge/extract only)
-dontwarn org.bouncycastle.**
-dontwarn com.gemalto.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.mail.**
-dontwarn javax.annotation.**

# SLF4J optional binder (falls back to NOP at runtime)
-dontwarn org.slf4j.impl.**

# Junrar (pure Java RAR extraction)
-keep class com.github.junrar.** { *; }

# SnakeYAML (SafeConstructor for Map/List, no JavaBeans introspection needed)
-dontwarn java.beans.**
-dontwarn org.jspecify.**
-dontwarn com.google.re2j.**
-keep class org.yaml.snakeyaml.nodes.** { *; }
-keep class org.commonmark.** { *; }
-keep class org.jsoup.** { *; }

# MaterialKolor (Poko annotations only)
-dontwarn dev.drewhamilton.poko.**

# Zip4j (ZIP AES/ZipCrypto read & write)
-keep class net.lingala.zip4j.** { *; }
-dontwarn net.lingala.zip4j.**
