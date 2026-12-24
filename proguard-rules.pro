# Armusic R8 rules.
# Keep every app class and member: the app is plain Java with a 500 KB activity, services/receivers/tiles/
# wallpaper declared in the manifest, and the in-app crash log (AppLog) prints class + method names, so
# readable names matter more than the few KB obfuscation would save. Libraries (Media3) are still shrunk.
-keep class com.arman.musicplayer.** { *; }
-dontobfuscate
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-dontwarn org.checkerframework.**
-dontwarn kotlin.**
-dontwarn com.google.errorprone.annotations.**
