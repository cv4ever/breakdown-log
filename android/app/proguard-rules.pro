# kotlinx.serialization keeps its generated serializers through its own consumer rules.

# sherpa-onnx's JNI reads Kotlin config fields by name (GetFieldID); renaming them aborts the app.
-keep class com.k2fsa.sherpa.onnx.** { *; }

# LiteRT-LM crosses JNI the same way.
-keep class com.google.ai.edge.litertlm.** { *; }

# Crash reports in Sentry stay readable without uploading R8 mapping files: shrink, don't rename.
-dontobfuscate
