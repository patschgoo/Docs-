# OpenCV's native code finds these by name. What the app never calls may be removed.
-keepclasseswithmembernames,includedescriptorclasses class org.opencv.** { native <methods>; }
-keep class org.opencv.core.CvException { <init>(...); }
-dontwarn org.opencv.**

# Keep app model classes readable in crash reports.
-keepattributes SourceFile,LineNumberTable
