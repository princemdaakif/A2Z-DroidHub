# A2Z DroidHub — Crash-Safe Release ProGuard / R8 Rules
-dontobfuscate

# Keep all app packages so reflective Room/Moshi/Hilt/Shizuku/Window calls never break
-keep class com.example.** { *; }

# Keep Moshi & Kotlin reflective JSON adapters
-keep class com.squareup.moshi.** { *; }
-keep class kotlin.reflect.** { *; }
-dontwarn com.squareup.moshi.**
-keep class com.example.data.remote.** { *; }

# Keep Room entities, DAOs, runtime & Hilt generated components
-keep class com.example.data.** { *; }
-keep class com.example.feature.** { *; }
-keep class com.example.core.** { *; }
-keep class androidx.room.** { *; }
-dontwarn androidx.room.**
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }

# Keep Retrofit, OkHttp, LineNumbers & Reflection attributes
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations

# Keep WorkManager workers instantiated via HiltWorkerFactory
-keep class * extends androidx.work.CoroutineWorker {
    public <init>(...);
}

# Keep AndroidX App Startup Initializers
-keep class * extends androidx.startup.Initializer { *; }
-keep class com.example.core.startup.** { *; }

# Keep Glance widgets
-keep class com.example.feature.home.widget.** { *; }

# Keep AndroidX ProfileInstaller
-keep class androidx.profileinstaller.** { *; }

# Keep ML Kit Barcode Scanning, Text Recognition (OCR), Language ID, Translate & Document Scanner
-keep class com.google.mlkit.vision.barcode.** { *; }
-keep class com.google.mlkit.vision.text.** { *; }
-keep class com.google.mlkit.vision.documentscanner.** { *; }
-keep class com.google.mlkit.vision.face.** { *; }
-keep class com.google.mlkit.nl.** { *; }
-dontwarn com.google.mlkit.**

# Keep Media3 Transformer, Effects & ExoPlayer
-keep class androidx.media3.transformer.** { *; }
-keep class androidx.media3.effect.** { *; }
-keep class androidx.media3.exoplayer.** { *; }
-keep class androidx.media3.ui.** { *; }
-keep class androidx.media3.datasource.okhttp.** { *; }
-dontwarn androidx.media3.**

# Keep BiometricPrompt
-keep class androidx.biometric.** { *; }

# Keep Apache Commons Compress & XZ for 7z extraction
-keep class org.apache.commons.compress.** { *; }
-keep class org.tukaani.xz.** { *; }
-dontwarn org.apache.commons.compress.**
-dontwarn java.nio.file.**

# Keep foreground services, VPN service, system receivers/services, and default SMS restore components
-keep class com.example.feature.transfer.** { *; }
-keep class com.example.feature.automation.** { *; }
-keep class com.example.feature.tools.system.** { *; }
-keep class kotlin.Metadata { *; }
-keep class com.example.feature.tools.device.**Service { *; }
-keep class com.example.feature.tools.apps.**Service { *; }
-keep class com.example.feature.tools.network.**Service { *; }
-keep class com.example.feature.tools.utilities.**Service { *; }

# Keep youtubedl-android, FFmpeg, aria2c
-keep class com.yausername.** { *; }
-keep class com.yausername.youtubedl_android.** { *; }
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

# Keep JankStats monitor & suppress optional metrics warnings
-keep class com.example.core.perf.** { *; }
-dontwarn androidx.metrics.**

# Keep Apache POI HSSF (.xls) & suppress optional PDFBox/POI/Commons-Compress warnings
-keep class org.apache.poi.hssf.** { *; }
-keep class org.apache.poi.poifs.** { *; }
-dontwarn org.apache.poi.**
-dontwarn com.tom_roush.pdfbox.**
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
-dontwarn javax.imageio.**
-dontwarn org.brotli.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.apache.commons.logging.**
-dontwarn java.awt.**
-dontwarn javax.xml.stream.**

# Keep Retrofit, OkHttp, Gson & Kotlinx Serialization
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-dontwarn retrofit2.**
-keep class okhttp3.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class com.google.gson.** { *; }
-keep class * implements com.google.gson.TypeAdapter
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer
-dontwarn com.google.gson.**
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.example.**$$serializer { *; }
-keepclassmembers class com.example.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-dontwarn kotlinx.serialization.**

# Keep Jetpack Compose runtime & Coil image decoders
-keep class androidx.compose.runtime.** { *; }
-keep class coil.** { *; }
-keep class coil3.** { *; }
-dontwarn coil.**
-dontwarn coil3.**

# Keep Self-Updater, Automation, Gaming & Quick Settings Tile components
-keep class com.example.feature.selfupdate.** { *; }
-keep class com.example.feature.gaming.** { *; }
-keep class * extends android.service.quicksettings.TileService { *; }
-keep class * extends android.service.notification.NotificationListenerService { *; }

# Keep ONNX Runtime, LiteRT/TFLite & MediaPipe
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**
-keep class org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.**
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**

# Keep WireGuard Go/Android tunnel & LibSU root shell
-keep class com.wireguard.** { *; }
-dontwarn com.wireguard.**
-keep class com.topjohnwu.superuser.** { *; }
-dontwarn com.topjohnwu.superuser.**

# Keep Tesseract4Android & Leptonica JNI bindings
-keep class cz.adaptech.tesseract4android.** { *; }
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
-dontwarn cz.adaptech.tesseract4android.**
-dontwarn com.googlecode.**
-keep class com.google.mlkit.** { *; }

