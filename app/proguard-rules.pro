# A2Z DroidHub — Tightened, Crash-Safe Release ProGuard / R8 Rules
-dontobfuscate

# Keep LineNumbers & Reflection attributes for crash reports, Retrofit & Moshi
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,*Annotation*

# Targeted app keeps so R8 can shrink and optimize unused UI/utility code safely
-keep class com.example.data.remote.** { *; }
-keep class com.example.data.local.** { *; }
-keep class com.example.feature.automation.TriggerInstance { *; }
-keep class com.example.feature.automation.ConditionInstance { *; }
-keep class com.example.feature.automation.ActionInstance { *; }
-keep class com.example.feature.automation.AutomationBackupBundleDto { *; }
-keep class com.example.feature.automation.AutomationBackupRuleDto { *; }
-keep class com.example.feature.home.widget.** { *; }
-keep class com.example.core.startup.** { *; }
-keep class com.example.core.perf.** { *; }
-keep class kotlin.Metadata { *; }

# Keep Android manifest components (Services, Receivers, Tiles, NotificationListeners, Initializers, RoomDB, Workers)
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class * extends androidx.work.CoroutineWorker {
    public <init>(...);
}
-keep class * extends androidx.startup.Initializer { *; }
-keep class * extends android.service.quicksettings.TileService { *; }
-keep class * extends android.service.notification.NotificationListenerService { *; }
-keep class * extends android.app.Service { *; }
-keep class * extends android.content.BroadcastReceiver { *; }

# Keep Moshi & Kotlin reflective JSON adapters (used by KotlinJsonAdapterFactory)
-keep class com.squareup.moshi.** { *; }
-keep class kotlin.reflect.** { *; }
-dontwarn com.squareup.moshi.**
-dontwarn androidx.room.**

# Keep Retrofit interface generics (OkHttp, Coil, Hilt, Compose ship their own consumer rules)
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-dontwarn retrofit2.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn coil.**

# Keep AndroidX ProfileInstaller & BiometricPrompt
-keep class androidx.profileinstaller.** { *; }
-keep class androidx.biometric.** { *; }
-dontwarn androidx.metrics.**

# Keep only the ML Kit modules actually used (no blanket com.google.mlkit.** keep)
-keep class com.google.mlkit.vision.barcode.** { *; }
-keep class com.google.mlkit.vision.text.** { *; }
-keep class com.google.mlkit.vision.documentscanner.** { *; }
-keep class com.google.mlkit.vision.face.** { *; }
-keep class com.google.mlkit.vision.segmentation.** { *; }
-keep class com.google.mlkit.nl.** { *; }
-dontwarn com.google.mlkit.**

# Keep Media3 Transformer & Effects (used by Storage Video Compressor)
-keep class androidx.media3.transformer.** { *; }
-keep class androidx.media3.effect.** { *; }
-dontwarn androidx.media3.**

# Keep Tesseract4Android & Leptonica JNI bindings (used by Screen Translate OCR)
-keep class cz.adaptech.tesseract4android.** { *; }
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
-dontwarn cz.adaptech.tesseract4android.**
-dontwarn com.googlecode.**

# Keep Apache Commons Compress & XZ for 7z extraction
-keep class org.apache.commons.compress.** { *; }
-keep class org.tukaani.xz.** { *; }
-dontwarn org.apache.commons.compress.**
-dontwarn java.nio.file.**

# Keep youtubedl-android, FFmpeg, aria2c
-keep class com.yausername.** { *; }
-dontwarn com.yausername.**

# Keep NanoHTTPD local servers & Apache Commons Net FTP
-keep class fi.iki.elonen.** { *; }
-dontwarn fi.iki.elonen.**
-keep class org.apache.commons.net.** { *; }
-dontwarn org.apache.commons.net.**

# Keep Shizuku API & Binder providers & LibSU root shell
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-dontwarn moe.shizuku.**
-keep class com.topjohnwu.superuser.** { *; }
-dontwarn com.topjohnwu.superuser.**

# Keep Nearby Connections
-keep class com.google.android.gms.nearby.** { *; }
-dontwarn com.google.android.gms.nearby.**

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
