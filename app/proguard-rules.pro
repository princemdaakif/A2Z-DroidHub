# A2Z DroidHub — R8 Full Mode ProGuard Rules

# Keep Moshi DTO models
-keep class com.example.data.remote.** { *; }

# Keep Room entities and database classes
-keep class com.example.data.local.** { *; }

# Keep Retrofit & OkHttp annotations
-keepattributes Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations

# Keep WorkManager workers instantiated via HiltWorkerFactory
-keep class * extends androidx.work.CoroutineWorker {
    public <init>(...);
}

# Keep Glance widgets
-keep class com.example.feature.home.widget.** { *; }

# Keep AndroidX ProfileInstaller
-keep class androidx.profileinstaller.** { *; }

# Keep ML Kit Barcode Scanning, Text Recognition (OCR) & CameraX
-keep class com.google.mlkit.vision.barcode.** { *; }
-keep class com.google.mlkit.vision.text.** { *; }
-dontwarn com.google.mlkit.**

# Keep Media3 Transformer & Effects
-keep class androidx.media3.transformer.** { *; }
-keep class androidx.media3.effect.** { *; }
-dontwarn androidx.media3.**

# Keep BiometricPrompt
-keep class androidx.biometric.** { *; }

# Keep Apache Commons Compress & XZ for 7z extraction
-keep class org.apache.commons.compress.** { *; }
-keep class org.tukaani.xz.** { *; }
-dontwarn org.apache.commons.compress.**
-dontwarn java.nio.file.**

# Keep foreground services, VPN service, and default SMS restore components
-keep class com.example.feature.transfer.** { *; }
-keep class com.example.feature.automation.** { *; }
-keep class kotlin.Metadata { *; }
-keep class com.example.feature.tools.device.**Service { *; }
-keep class com.example.feature.tools.apps.**Service { *; }
-keep class com.example.feature.tools.network.**Service { *; }
-keep class com.example.feature.tools.utilities.**Service { *; }

# Keep youtubedl-android, FFmpeg, aria2c
-keep class com.yausername.** { *; }
-dontwarn com.yausername.**

# Keep NanoHTTPD local servers & PC Link
-keep class fi.iki.elonen.** { *; }
-keep class com.example.feature.pclink.** { *; }
-dontwarn fi.iki.elonen.**

# Keep Shizuku API & Binder providers
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-keep class com.example.feature.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-dontwarn moe.shizuku.**

# Keep ML Kit Subject Segmentation & Nearby Connections
-keep class com.google.mlkit.vision.segmentation.** { *; }
-keep class com.google.android.gms.nearby.** { *; }
-dontwarn com.google.android.gms.nearby.**

# Keep Apache Commons Net FTP constants
-keep class org.apache.commons.net.** { *; }
-dontwarn org.apache.commons.net.**

