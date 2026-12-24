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
