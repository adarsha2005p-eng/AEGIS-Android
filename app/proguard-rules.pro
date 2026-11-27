# PocketAI ProGuard Rules
# Keep Room entities and DAOs
-keep class androidx.room.** { *; }
-dontwarn androidx.room.**

# Keep data models
-keepclassmembers class com.pocketai.app.data.database.entities.** { *; }

# Keep native JNI bridge and callbacks
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.pocketai.app.inference.LlamaNativeBridge { *; }
-keep interface com.pocketai.app.inference.NativeInferenceCallback { *; }
-keep class * implements com.pocketai.app.inference.NativeInferenceCallback { *; }
