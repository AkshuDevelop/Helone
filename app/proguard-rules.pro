# Keep Sherpa-ONNX JNI classes intact
-keep class com.k2fsa.sherpa.onnx.** { *; }

# Keep Helone TinyASR JNI bridge and native entry points
-keep class com.helone.speech.TinyAsrEngine { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep optional RNNoise / Silero VAD / Speech & Model specs
-keep class com.helone.speech.** { *; }
-keep class com.helone.audio.** { *; }

# Keep Services, BroadcastReceivers, and AppWidgetProviders
-keep class com.helone.service.** { *; }
-keep class com.helone.widget.** { *; }

# Keep data models & settings serialized via SharedPreferences / JSON
-keep class com.helone.data.** { *; }
-keep class com.helone.core.** { *; }

# Keep coroutine metadata & line numbers for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
