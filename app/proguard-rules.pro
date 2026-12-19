# Keep Ktor & kotlinx.serialization models if R8 minification is enabled in release builds
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.filome.server.model.**$$serializer { *; }
-keepclassmembers class com.filome.server.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.filome.server.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
