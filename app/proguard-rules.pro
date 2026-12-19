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

# Room: the generated implementation is instantiated reflectively by RoomDatabase.
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class **_Impl { *; }
-keep class com.laylaopen.data.local.** { *; }
-dontwarn io.grpc.**

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# OnnxRuntime
-keep class ai.onnxruntime.** { *; }

# Sherpa-ONNX JNI classes are looked up by name from native code.
-keep class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn com.k2fsa.sherpa.onnx.**

# Coil uses reflection for image loaders and factories.
-keep class coil.** { *; }
-dontwarn coil.**

# OkHttp uses reflection for some platform features.
-dontwarn okhttp3.internal.platform.**
-dontwarn okio.**

# Datastore preferences are accessed via reflection by the data store delegate.
-keep class androidx.datastore.preferences.** { *; }

# Kotlin reflection for serialization and coroutines.
-keepnames class kotlinx.serialization.** { *; }
