# Keep JNI bridge classes and their native method names.
-keep class com.laylaopen.data.ai.LlamaBridge { *; }
-keep class com.laylaopen.sd.SdEngine { *; }

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.laylaopen.**$$serializer { *; }
-keepclassmembers class com.laylaopen.** {
    *** Companion;
}
-keepclasseswithmembers class com.laylaopen.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room
-keep class * extends androidx.room.RoomDatabase
-dontwarn io.grpc.**

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# OnnxRuntime
-keep class ai.onnxruntime.** { *; }
