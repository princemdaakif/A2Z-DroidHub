import java.io.BufferedOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.hilt.android)
}

android {
  namespace = "com.example"
  compileSdk = 37

  defaultConfig {
    val versionFileText = rootProject.file("version.txt").takeIf { it.exists() }?.readText()?.trim().orEmpty()
    val propVersionCode = (project.findProperty("VERSION_CODE")?.toString() ?: System.getenv("VERSION_CODE"))?.toIntOrNull()
    val propVersionName = (project.findProperty("VERSION_NAME")?.toString() ?: System.getenv("VERSION_NAME"))?.takeIf { it.isNotBlank() }
    val parsedTag = (
      System.getenv("RELEASE_TAG")?.takeIf { it.isNotBlank() }
        ?: propVersionName
        ?: versionFileText.takeIf { it.isNotBlank() }
      )?.let {
        com.example.core.version.ReleaseVersioning.parseTagOrNull(it)
      }
    applicationId = "com.deviceinfo.yfrxwb"
    minSdk = 23
    targetSdk = 37
    versionCode = propVersionCode ?: parsedTag?.versionCode ?: 20100000
    versionName = propVersionName ?: parsedTag?.versionName ?: versionFileText.ifBlank { "2.1.0" }

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    multiDexEnabled = true
    vectorDrawables {
      useSupportLibrary = true
    }
    ndk {
      abiFilters += listOf("arm64-v8a", "armeabi-v7a")
    }
    fun escapeBuildConfig(raw: String?): String =
      "\"" + (raw ?: "").replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    buildConfigField("String", "AMAZON_PAAPI_ACCESS_KEY", escapeBuildConfig(System.getenv("AMAZON_PAAPI_ACCESS_KEY")))
    buildConfigField("String", "AMAZON_PAAPI_SECRET_KEY", escapeBuildConfig(System.getenv("AMAZON_PAAPI_SECRET_KEY")))
    buildConfigField("String", "AMAZON_PARTNER_TAG", escapeBuildConfig(System.getenv("AMAZON_PARTNER_TAG")))
    buildConfigField("String", "FLIPKART_AFFILIATE_ID", escapeBuildConfig(System.getenv("FLIPKART_AFFILIATE_ID")))
    buildConfigField("String", "FLIPKART_AFFILIATE_TOKEN", escapeBuildConfig(System.getenv("FLIPKART_AFFILIATE_TOKEN")))
    buildConfigField("boolean", "IS_FULL_VERSION", "true")
  }

  packaging {
    jniLibs {
      useLegacyPackaging = true
      excludes += setOf(
        "lib/x86/**",
        "lib/x86_64/**"
      )
    }
    resources {
      excludes += setOf(
        "META-INF/DEPENDENCIES",
        "META-INF/LICENSE",
        "META-INF/LICENSE.txt",
        "META-INF/NOTICE",
        "META-INF/NOTICE.txt",
        "META-INF/AL2.0",
        "META-INF/LGPL2.1",
        "META-INF/*.kotlin_module",
        "META-INF/com.android.tools/**",
        "META-INF/maven/**",
        "DebugProbesKt.bin",
        "kotlin-tooling-metadata.json"
      )
    }
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      storeFile = rootProject.file(
        providers.environmentVariable("RELEASE_STORE_FILE").orElse("keystore/a2z-release.jks").get()
      )
      storePassword = providers.environmentVariable("RELEASE_STORE_PASSWORD").orElse("A2ZDroidHubRelease2026!").get()
      keyAlias = providers.environmentVariable("RELEASE_KEY_ALIAS").orElse("a2zrelease").get()
      keyPassword = providers.environmentVariable("RELEASE_KEY_PASSWORD")
        .orElse(providers.environmentVariable("RELEASE_STORE_PASSWORD"))
        .orElse("A2ZDroidHubRelease2026!")
        .get()
      enableV1Signing = true
      enableV2Signing = true
      enableV3Signing = true
    }
    create("debugConfig") {
      storeFile = rootProject.file("debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isDebuggable = false
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      val releaseStorePath = providers.environmentVariable("RELEASE_STORE_FILE").orElse("keystore/a2z-release.jks").get()
      signingConfig = if (rootProject.file(releaseStorePath).exists()) {
        signingConfigs.getByName("release")
      } else {
        signingConfigs.getByName("debugConfig")
      }
    }
    debug {
      isCrunchPngs = false
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  lint {
    abortOnError = false
    checkReleaseBuilds = false
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
  androidResources {
    localeFilters += listOf("en")
  }
  bundle {
    language { enableSplit = true }
    density { enableSplit = true }
    abi { enableSplit = true }
  }
}

dependencies {
  implementation(project(":audio-adapter-api"))
  implementation(project(":audio-adapter-generic"))
  implementation(project(":audio-adapter-sony"))
  implementation(project(":audio-adapter-nothing"))
  implementation(project(":audio-adapter-samsung"))
  implementation(project(":audio-adapter-apple"))
  implementation(project(":audio-adapter-oneplus"))
  implementation(project(":audio-adapter-oppo"))
  implementation(project(":audio-adapter-realme"))
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.core.splashscreen)
  implementation(libs.androidx.profileinstaller)
  implementation(libs.androidx.biometric)
  implementation(libs.play.services.location)
  implementation(libs.play.services.nearby)
  implementation(libs.mlkit.barcode.scanning)
  implementation(libs.mlkit.text.recognition)
  implementation(libs.androidx.media3.transformer)
  implementation(libs.androidx.media3.common)
  implementation(libs.androidx.media3.effect)
  implementation(libs.commons.compress)
  implementation(libs.tukaani.xz)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  implementation(libs.hilt.android)
  implementation(libs.androidx.hilt.navigation.compose)
  implementation(libs.androidx.hilt.work)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.androidx.glance.appwidget)
  implementation(libs.androidx.glance.material3)
  implementation(libs.zxing.core)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(libs.retrofit)
  implementation(libs.nanohttpd)
  implementation(libs.youtubedl.library)
  implementation(libs.youtubedl.ffmpeg)
  implementation(libs.youtubedl.aria2c)
  implementation(libs.shizuku.api)
  implementation(libs.shizuku.provider)
  implementation(libs.libsu.core)
  implementation(libs.mlkit.subject.segmentation)
  implementation(libs.mlkit.document.scanner)
  implementation(libs.mlkit.text.recognition.devanagari)
  implementation(libs.mlkit.translate)
  implementation(libs.mlkit.language.id)
  implementation(libs.mlkit.face.detection)
  implementation(libs.tesseract4android)
  implementation(libs.pdfbox.android)
  // Unused chart library commented out to keep APK compact
  // implementation(libs.vico.compose)
  // implementation(libs.vico.compose.m3)
  // implementation(libs.vico.core)
  implementation(libs.androidx.exifinterface)
  implementation(libs.androidx.documentfile)
  implementation(libs.androidx.metrics.performance)
  implementation(libs.commons.net)
  implementation(libs.apache.poi)
  implementation(libs.tim06.openvpn)
  implementation(libs.onnxruntime.android)
  implementation(libs.tensorflow.lite)
  implementation(libs.tensorflow.lite.gpu)
  implementation(libs.tensorflow.lite.gpu.api)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
  "ksp"(libs.hilt.compiler)
  "ksp"(libs.androidx.hilt.compiler)
}

tasks.register("copyDebugApkToRoot") {
  dependsOn("assembleDebug")
  val srcApk = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk")
  val destApk = rootProject.layout.projectDirectory.file("A2Z-DroidHub-full-debug.apk")
  val destZip = rootProject.layout.projectDirectory.file("A2Z-DroidHub-full-debug.zip")
  doLast {
    val src = srcApk.get().asFile
    if (src.exists()) {
      src.copyTo(destApk.asFile, overwrite = true)
      ZipOutputStream(BufferedOutputStream(destZip.asFile.outputStream())).use { zos ->
        zos.putNextEntry(ZipEntry("A2Z-DroidHub-full-debug.apk"))
        src.inputStream().use { input -> input.copyTo(zos) }
        zos.closeEntry()
      }
    }
  }
}

tasks.register("copyReleaseApkToRoot") {
  dependsOn("assembleRelease")
  val srcApk = layout.buildDirectory.file("outputs/apk/release/app-release.apk")
  val destApk = rootProject.layout.projectDirectory.file("A2Z-DroidHub-release.apk")
  val destZip = rootProject.layout.projectDirectory.file("A2Z-DroidHub-release.zip")
  doLast {
    val src = srcApk.get().asFile
    if (src.exists()) {
      src.copyTo(destApk.asFile, overwrite = true)
      ZipOutputStream(BufferedOutputStream(destZip.asFile.outputStream())).use { zos ->
        zos.putNextEntry(ZipEntry("A2Z-DroidHub-release.apk"))
        src.inputStream().use { input -> input.copyTo(zos) }
        zos.closeEntry()
      }
    }
  }
}

