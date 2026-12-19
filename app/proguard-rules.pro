# ProGuard / R8 rules for DGS ZME PTW (Item 44)

# Keep Kotlinx Serialization metadata and serializers
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.AnnotationsKt
-keep,includedescriptorclasses class com.example.**$$serializer { *; }
-keepclassmembers class com.example.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Room entities & generated database implementations
-keep class com.example.data.local.** { *; }
-keep class * extends androidx.room.RoomDatabase

# Keep Hilt / Dagger generated classes
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }

# Keep pure data/security models intact for reflection-free serialization
-keep class com.example.core.security.SecurityEngine$* { *; }
-keep class com.example.core.safety.PermitSafetyEngine$* { *; }

# Strip debug & verbose log calls in release builds
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}
