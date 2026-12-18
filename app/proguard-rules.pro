# Keep kotlinx.serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.palettealarm.app.data.model.**$$serializer { *; }
-keepclassmembers class com.palettealarm.app.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.palettealarm.app.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Spotify App Remote SDK classes when AAR is placed in app/libs/
-keep class com.spotify.android.appremote.** { *; }
-keep class com.spotify.protocol.** { *; }
-dontwarn com.spotify.**
