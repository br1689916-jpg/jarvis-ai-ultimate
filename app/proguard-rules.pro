# OpenWakeWord loads ONNX models and runtime classes used by the wake-word detector.
-keep class com.openwakeword.** { *; }
-keep class ai.onnxruntime.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
