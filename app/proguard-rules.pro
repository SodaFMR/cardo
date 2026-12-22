# The code is public, so names stay readable in crash traces and in the check that reads the release dex.
-dontobfuscate

# ONNX Runtime looks its classes up from native code. Its own rules also keep the telemetry client, so
# app/build.gradle.kts ignores them and these leave it out.
-keep class !ai.onnxruntime.telemetry.**,!ai.onnxruntime.TelemetryInitializer,ai.onnxruntime.** { *; }

# sherpa-onnx reads the fields of its configuration classes from native code and ships no rules.
-keep class com.k2fsa.sherpa.onnx.** { *; }
