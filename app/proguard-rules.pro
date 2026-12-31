# Add project specific ProGuard rules here.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Entry points & media components
-keep class com.example.MainActivity { *; }
-keep class com.example.NantezApplication { *; }
-keep class com.example.media.AudioPlaybackService { *; }
-keep class com.example.media.MediaButtonIntentReceiver { *; }

# Room entities, DAOs, and databases
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }

# Kotlin coroutines & serialization metadata
-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod
-dontwarn kotlinx.coroutines.**

# ML Kit Play Services OCR
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.android.gms.**

# Coil
-dontwarn coil.**
-dontwarn okhttp3.**
-dontwarn okio.**

