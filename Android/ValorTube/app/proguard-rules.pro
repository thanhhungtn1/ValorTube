# Readable stack traces in crash reports.
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,*Annotation*
-renamesourcefileattribute SourceFile

# NewPipe Extractor parses YouTube with reflection-heavy libraries (Rhino for the
# signature/n-parameter deobfuscation, protobuf for some requests). Keep them whole.
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-keep class com.google.protobuf.** { *; }
-keep class org.ocpsoft.prettytime.i18n.** { *; }
-dontwarn org.mozilla.javascript.**
-dontwarn org.mozilla.classfile.**
-dontwarn javax.script.**
-dontwarn java.beans.**
-dontwarn jdk.dynalink.**
-dontwarn com.google.re2j.**
-dontwarn org.jspecify.**
-dontwarn javax.annotation.**
-dontwarn edu.umd.cs.findbugs.annotations.**

# jsoup / nanojson are used through normal calls; nothing extra to keep.
-dontwarn org.jsoup.**

# kotlinx.serialization: keep generated serializers of the app's @Serializable classes.
-keepclassmembers class com.valortube.android.** {
    *** Companion;
}
-keepclasseswithmembers class com.valortube.android.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.valortube.android.**$$serializer { *; }

# Navigation routes are @Serializable objects/classes looked up by name.
-keep class com.valortube.android.ui.*Route { *; }
-keep class com.valortube.android.ui.*Route$* { *; }

# WorkManager instantiates workers by class name.
-keep class com.valortube.android.download.DownloadWorker { <init>(...); }

-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# JNA (net.java.dev.jna:jna@aar) ships no consumer ProGuard rules; libjnidispatch.so
# looks up Pointer.peer and other JNA members via JNI, and UniFFI bindings resolve
# Library methods and @Structure.FieldOrder fields by reflection.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.Library { *; }
-keep class * implements com.sun.jna.Callback { *; }
-keep class * extends com.sun.jna.Structure {
    <fields>;
    <init>(...);
}
-keep class * implements com.sun.jna.Structure$ByValue { *; }
-keep class * implements com.sun.jna.Structure$ByReference { *; }
-dontwarn java.awt.**
-dontwarn com.sun.jna.**

-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
