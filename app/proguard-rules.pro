-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.framecraft.ai.domain.model.**$$serializer { *; }
-keepclassmembers class com.framecraft.ai.domain.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.framecraft.ai.domain.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
