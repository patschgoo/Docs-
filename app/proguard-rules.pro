# OpenCV's native code looks up Java classes and fields by name.
-keep class org.opencv.** { *; }
-dontwarn org.opencv.**

# Keep app model classes readable in crash reports.
-keepattributes SourceFile,LineNumberTable
