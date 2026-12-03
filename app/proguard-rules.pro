# Classes that native code creates or calls by name
-keep class com.samplegen.yo.ml.Sa3Result { <init>(...); }
-keep class com.samplegen.yo.ml.GenerationCancelled { <init>(...); }
-keep interface com.samplegen.yo.ml.Sa3Listener { *; }
-keep class * implements com.samplegen.yo.ml.Sa3Listener { *; }
-keepclasseswithmembernames class * { native <methods>; }
