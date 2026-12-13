# Native reader JNI names are resolved from the prebuilt ZXing-C++ library.
-keep,includedescriptorclasses class de.markusfisch.android.zxingcpp.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }
# Retrofit and serialization include their consumer rules. Preserve generic API metadata.
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault
