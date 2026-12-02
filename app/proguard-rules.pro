# Reglas ProGuard / R8 para El Cine del Carpincho

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class ar.carpincho.plaympv.**$$serializer { *; }
-keepclassmembers class ar.carpincho.plaympv.** {
    *** Companion;
}
-keepclasseswithmembers class ar.carpincho.plaympv.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# JNI nativo de mpv-android-lib
-keep class is.xyz.mpv.** { *; }
-dontwarn is.xyz.mpv.**

# Media3 ExoPlayer
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# DataStore & OkHttp plataformas opcionales
-keep class androidx.datastore.preferences.protobuf.** { *; }
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
