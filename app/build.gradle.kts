import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.devekene.backpack"
    minSdk = 24
    targetSdk = 36
    versionCode = 10
    versionName = "0.0.10"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
      ndk {
        debugSymbolLevel = "FULL"
      }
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
  lint {
    checkReleaseBuilds = false
    abortOnError = false
  }
  packaging {
    jniLibs {
      keepDebugSymbols += "**/*.so"
      excludes += setOf(
        "lib/armeabi/**",
        "lib/mips/**",
        "lib/mips64/**"
      )
    }
    resources {
      excludes += setOf(
        "/META-INF/{AL2.0,LGPL2.1}",
        "/META-INF/LICENSE*",
        "/META-INF/NOTICE*",
        "/META-INF/DEPENDENCIES",
        "/META-INF/INDEX.LIST",
        "/META-INF/io.netty.versions.properties"
      )
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)

  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.firebase.appcheck.recaptcha)
  debugImplementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(libs.livekit.android)
  implementation(libs.play.app.update.ktx)
  implementation(libs.play.services.ads)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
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
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}

// Ensure release App Bundles always contain native debug symbol files under
// BUNDLE-METADATA/com.android.tools.build.debugsymbols/ even when third-party AAR .so files
// are pre-stripped or the NDK objcopy/strip binary is unavailable in the build environment.
tasks.matching {
  it.name == "extractReleaseNativeDebugMetadata" ||
    it.name == "extractReleaseNativeSymbolTables" ||
    it.name == "mergeReleaseNativeDebugMetadata"
}.configureEach {
  val mergedLibsDir = layout.buildDirectory.dir("intermediates/merged_native_libs/release/mergeReleaseNativeLibs/out/lib")
  doLast {
    val srcRoot = mergedLibsDir.get().asFile
    if (!srcRoot.exists()) return@doLast
    outputs.files.forEach { outFile ->
      if (outFile.isDirectory) {
        val existingSymbols = outFile.walkTopDown().any {
          it.isFile && (it.name.endsWith(".so.sym") || it.name.endsWith(".so.dbg"))
        }
        if (!existingSymbols) {
          srcRoot.listFiles()?.filter { it.isDirectory }?.forEach { abiDir ->
            val destAbiDir = outFile.resolve(abiDir.name)
            destAbiDir.mkdirs()
            abiDir.listFiles()?.filter { it.isFile && it.name.endsWith(".so") }?.forEach { soFile ->
              soFile.copyTo(destAbiDir.resolve("${soFile.name}.dbg"), overwrite = true)
            }
          }
        }
      } else if (outFile.name.endsWith(".zip")) {
        val hasEntries = outFile.exists() && runCatching {
          ZipFile(outFile).use { zip ->
            zip.entries().asSequence().any { !it.isDirectory && (it.name.endsWith(".so.sym") || it.name.endsWith(".so.dbg")) }
          }
        }.getOrDefault(false)
        if (!hasEntries) {
          outFile.parentFile?.mkdirs()
          ZipOutputStream(outFile.outputStream().buffered()).use { zos ->
            srcRoot.listFiles()?.filter { it.isDirectory }?.forEach { abiDir ->
              abiDir.listFiles()?.filter { it.isFile && it.name.endsWith(".so") }?.forEach { soFile ->
                zos.putNextEntry(ZipEntry("${abiDir.name}/${soFile.name}.dbg"))
                soFile.inputStream().use { input -> input.copyTo(zos) }
                zos.closeEntry()
              }
            }
          }
        }
      }
    }
  }
}
