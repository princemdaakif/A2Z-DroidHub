# A2Z DroidHub — Crash-Safe Release ProGuard / R8 Rules
-dontobfuscate
-dontoptimize

# Keep LineNumbers, Generics, MethodParameters & Reflection attributes for crash reports, Retrofit, Moshi & Kotlin Reflect
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,Exceptions,MethodParameters,AnnotationDefault,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,RuntimeVisibleTypeAnnotations,*Annotation*

# Keep Kotlin Metadata & enum reflective methods (Moshi, Hilt, Compose, R8 full mode)
-keep class kotlin.Metadata { *; }
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep App Entry Points, Crash Handler, Startup, Display & Data Layers
-keep class com.example.DroidHubApplication { *; }
-keep class com.example.MainActivity { *; }
-keep class com.example.core.crash.** { *; }
-keep class com.example.core.startup.** { *; }
-keep class com.example.core.perf.** { *; }
-keep class com.example.core.display.** { *; }
-keep class com.example.core.security.** { *; }
-keep class com.example.data.remote.** { *; }
-keep class com.example.data.local.** { *; }
-keep class com.example.feature.home.widget.** { *; }

# Keep Feature Packages Used by Background Services, Reflection, IPC & Self-Update
-keep class com.example.feature.transfer.** { *; }
-keep class com.example.feature.automation.** { *; }
-keep class com.example.feature.tools.system.** { *; }
-keep class com.example.feature.pclink.** { *; }
-keep class com.example.feature.shizuku.** { *; }
-keep class com.example.feature.selfupdate.** { *; }
-keep class com.example.feature.gaming.** { *; }
-keep class com.example.feature.tools.multiboot.** { *; }
-keep class com.example.feature.tools.drivechecker.** { *; }
-keep class com.example.feature.tools.pchid.** { *; }
-keep class com.example.feature.tools.serial.** { *; }
-keep class com.example.feature.tools.espflash.** { *; }
-keep class com.example.feature.tools.pcmonitor.** { *; }
-keep class com.example.feature.tools.secondscreen.** { *; }
-keep class com.example.feature.tools.usbcloner.** { *; }
-keep class com.example.feature.tools.partition.** { *; }
-keep class com.example.feature.tools.recovery.** { *; }
-keep class com.example.feature.store.InstallResultReceiver { *; }
-keep class com.example.feature.store.AppPackageChangedReceiver { *; }
-keep class com.example.feature.store.AppStoreDownloadService { *; }
-keep class com.example.feature.store.StoreAppItem { *; }
-keep class com.example.feature.store.PackageAliasHelper { *; }

# Keep Android manifest components & ViewModels
-keep class * extends androidx.lifecycle.ViewModel {
    public <init>(...);
}
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class * extends androidx.work.CoroutineWorker {
    public <init>(...);
}
-keep class * extends androidx.startup.Initializer { *; }
-keep class * extends android.service.quicksettings.TileService { *; }
-keep class * extends android.service.notification.NotificationListenerService { *; }
-keep class * extends android.app.Service { *; }
-keep class * extends android.content.BroadcastReceiver { *; }

# Keep Room, Hilt, Dagger, Inject, WorkManager & DataStore (safe against R8 full mode)
-keep class androidx.room.** { *; }
-keep class dagger.hilt.** { *; }
-keep class androidx.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class androidx.datastore.** { *; }
-dontwarn androidx.room.**

# Keep Compose Runtime, Navigation, SplashScreen & Lifecycle Compose (several ship no consumer rules)
-keep class androidx.compose.runtime.** { *; }
-keep class androidx.core.splashscreen.** { *; }
-keep class androidx.navigation.** { *; }
-keep class androidx.activity.compose.** { *; }

# Keep Coil (Coil 2.7.0 AARs ship no proguard.txt)
-keep class coil.** { *; }
-dontwarn coil.**

# Keep Moshi & Kotlin reflective JSON adapters (used by KotlinJsonAdapterFactory)
-keep class com.squareup.moshi.** { *; }
-keep class kotlin.reflect.** { *; }
-dontwarn com.squareup.moshi.**

# Keep Retrofit & OkHttp
-keep class retrofit2.** { *; }
-keep class okhttp3.** { *; }
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-dontwarn retrofit2.**
-dontwarn okhttp3.**
-dontwarn okio.**

# Keep AndroidX ProfileInstaller & BiometricPrompt
-keep class androidx.profileinstaller.** { *; }
-keep class androidx.biometric.** { *; }
-dontwarn androidx.metrics.**

# Keep ML Kit modules (bundled vision & NL models)
-keep class com.google.mlkit.** { *; }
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

# Keep VPN Manager, OpenVPN3 Notification Reflection & Engine Classes
-keep class com.example.feature.vpn.** { *; }
-keep class com.tim.openvpn.** { *; }
-keep class com.tim.basevpn.** { *; }
-keep class com.tim.notification.** { *; }
-keep class net.openvpn.** { *; }
-dontwarn com.tim.**
-dontwarn net.openvpn.**

# Keep AI Photo Studio, ONNX Runtime Mobile, and TensorFlow Lite JNI/Delegate classes
-keep class com.example.feature.tools.aiphotostudio.** { *; }
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**
-keep class org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.**
-dontwarn org.tensorflow.lite.gpu.**

# Keep Game Controller Suite, TV Remote, Wallpapers & Audio Adapters
-keep class com.example.feature.tools.game_controller_suite.** { *; }
-keep class com.example.feature.tvremote.** { *; }
-keep class com.example.feature.tools.wallpapers.** { *; }
-keep class com.example.audioadapter.** { *; }

# Keep Android Bluetooth HID callbacks, service listeners & reflective removeBond()
-keepclassmembers class android.bluetooth.BluetoothDevice {
    public boolean removeBond();
}
-keep class * extends android.bluetooth.BluetoothHidDevice$Callback { *; }
-keep class * extends android.bluetooth.BluetoothProfile$ServiceListener { *; }
-dontwarn android.bluetooth.**

# Keep Parcelable CREATOR & Serializable members for safe MIUI / older Android state restoration
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}

# Keep ZXing QR code engine & suppress benign optional compile-time warnings
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**
-dontwarn org.slf4j.**
-dontwarn javax.lang.model.**
