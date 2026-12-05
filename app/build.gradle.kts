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
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.deviceinfo.aakif"
    minSdk = 28
    targetSdk = 36
    versionCode = 2
    versionName = "2.0.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    ndk {
      abiFilters += "arm64-v8a"
    }
    fun escapeBuildConfig(raw: String?): String =
      "\"" + (raw ?: "").replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    buildConfigField("String", "AMAZON_PAAPI_ACCESS_KEY", escapeBuildConfig(System.getenv("AMAZON_PAAPI_ACCESS_KEY")))
    buildConfigField("String", "AMAZON_PAAPI_SECRET_KEY", escapeBuildConfig(System.getenv("AMAZON_PAAPI_SECRET_KEY")))
    buildConfigField("String", "AMAZON_PARTNER_TAG", escapeBuildConfig(System.getenv("AMAZON_PARTNER_TAG")))
    buildConfigField("String", "FLIPKART_AFFILIATE_ID", escapeBuildConfig(System.getenv("FLIPKART_AFFILIATE_ID")))
    buildConfigField("String", "FLIPKART_AFFILIATE_TOKEN", escapeBuildConfig(System.getenv("FLIPKART_AFFILIATE_TOKEN")))
  }

  flavorDimensions += "tier"
  productFlavors {
    create("lite") {
      dimension = "tier"
      versionNameSuffix = "-lite"
      buildConfigField("boolean", "IS_FULL_VERSION", "false")
    }
    create("full") {
      dimension = "tier"
      versionNameSuffix = "-full"
      buildConfigField("boolean", "IS_FULL_VERSION", "true")
    }
  }

  packaging {
    jniLibs {
      useLegacyPackaging = true
    }
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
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
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

dependencies {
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
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(libs.retrofit)
  implementation(libs.nanohttpd)
  implementation(libs.youtubedl.library)
  implementation(libs.youtubedl.ffmpeg)
  implementation(libs.youtubedl.aria2c)
  implementation(libs.shizuku.api)
  implementation(libs.shizuku.provider)
  implementation(libs.mlkit.subject.segmentation)
  implementation(libs.mlkit.document.scanner)
  implementation(libs.pdfbox.android)
  implementation(libs.vico.compose)
  implementation(libs.vico.compose.m3)
  implementation(libs.vico.core)
  implementation(libs.androidx.exifinterface)
  implementation(libs.androidx.documentfile)
  implementation(libs.commons.net)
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

tasks.register("copyFlavorDebugApksToRoot") {
  dependsOn("assembleLiteDebug", "assembleFullDebug")
  val liteSrcApk = layout.buildDirectory.file("outputs/apk/lite/debug/app-lite-debug.apk")
  val fullSrcApk = layout.buildDirectory.file("outputs/apk/full/debug/app-full-debug.apk")
  val liteDestApk = rootProject.layout.projectDirectory.file("A2Z-DroidHub-lite-debug.apk")
  val liteDestZip = rootProject.layout.projectDirectory.file("A2Z-DroidHub-lite-debug.zip")
  val fullDestApk = rootProject.layout.projectDirectory.file("A2Z-DroidHub-full-debug.apk")
  val fullDestZip = rootProject.layout.projectDirectory.file("A2Z-DroidHub-full-debug.zip")
  doLast {
    val liteSrc = liteSrcApk.get().asFile
    if (liteSrc.exists()) {
      liteSrc.copyTo(liteDestApk.asFile, overwrite = true)
      ZipOutputStream(BufferedOutputStream(liteDestZip.asFile.outputStream())).use { zos ->
        zos.putNextEntry(ZipEntry("A2Z-DroidHub-lite-debug.apk"))
        liteSrc.inputStream().use { input -> input.copyTo(zos) }
        zos.closeEntry()
      }
    }
    val fullSrc = fullSrcApk.get().asFile
    if (fullSrc.exists()) {
      fullSrc.copyTo(fullDestApk.asFile, overwrite = true)
      ZipOutputStream(BufferedOutputStream(fullDestZip.asFile.outputStream())).use { zos ->
        zos.putNextEntry(ZipEntry("A2Z-DroidHub-full-debug.apk"))
        fullSrc.inputStream().use { input -> input.copyTo(zos) }
        zos.closeEntry()
      }
    }
  }
}

tasks.register("copyDebugApkToRoot") {
  dependsOn("copyFlavorDebugApksToRoot")
}

tasks.register("copyReleaseApkToRoot") {
  dependsOn("assembleLiteRelease", "assembleFullRelease")
  val liteSrc = layout.buildDirectory.file("outputs/apk/lite/release/app-lite-release.apk")
  val fullSrc = layout.buildDirectory.file("outputs/apk/full/release/app-full-release.apk")
  val liteDest = rootProject.layout.projectDirectory.file("app-lite-release.apk")
  val fullDest = rootProject.layout.projectDirectory.file("app-full-release.apk")
  doLast {
    liteSrc.get().asFile.takeIf { it.exists() }?.copyTo(liteDest.asFile, overwrite = true)
    fullSrc.get().asFile.takeIf { it.exists() }?.copyTo(fullDest.asFile, overwrite = true)
  }
}

