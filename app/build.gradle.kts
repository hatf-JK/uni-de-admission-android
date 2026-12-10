plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// CI-overridable versioning & build toggles (safe defaults for local builds)
val ciVersionCode = providers.gradleProperty("versionCode").orNull?.toIntOrNull()
    ?: System.getenv("VERSION_CODE")?.toIntOrNull()
    ?: 1
val ciVersionName = providers.gradleProperty("versionName").orNull?.takeIf { it.isNotBlank() }
    ?: System.getenv("VERSION_NAME")?.takeIf { it.isNotBlank() }
    ?: "1.0.0"
val minifyRelease = providers.gradleProperty("minifyRelease").orNull?.toBooleanStrictOrNull()
    ?: System.getenv("ENABLE_R8")?.toBooleanStrictOrNull()
    ?: false

// Release signing credentials injected exclusively via environment variables or Gradle properties
val releaseKeystorePath = System.getenv("ANDROID_KEYSTORE_PATH")
    ?: providers.gradleProperty("ANDROID_KEYSTORE_PATH").orNull
val releaseKeystorePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
    ?: providers.gradleProperty("ANDROID_KEYSTORE_PASSWORD").orNull
val releaseKeyAlias = System.getenv("ANDROID_KEY_ALIAS")
    ?: providers.gradleProperty("ANDROID_KEY_ALIAS").orNull
val releaseKeyPassword = System.getenv("ANDROID_KEY_PASSWORD")
    ?: providers.gradleProperty("ANDROID_KEY_PASSWORD").orNull

val releaseKeystoreFile = releaseKeystorePath?.takeIf { it.isNotBlank() }?.let { file(it) }
val hasReleaseSigning = releaseKeystoreFile != null &&
    releaseKeystoreFile.exists() &&
    !releaseKeystorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()

val localDebugKeystore = file("${rootDir}/debug.keystore")

android {
    namespace = "com.example"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.aistudio.germanuniadvisor.pkwise"
        minSdk = 26
        targetSdk = 36
        versionCode = ciVersionCode
        versionName = ciVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (localDebugKeystore.exists()) {
            create("localDebugConfig") {
                storeFile = localDebugKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
                enableV4Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = minifyRelease
            isShrinkResources = minifyRelease
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            if (localDebugKeystore.exists()) {
                signingConfig = signingConfigs.getByName("localDebugConfig")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Reproducible, privacy-hardened builds: omit Google Play dependency metadata blob
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = true
        htmlReport = true
        xmlReport = true
        sarifReport = true
        disable += setOf("GradleDependency", "NewerVersionAvailable")
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    debugImplementation(libs.androidx.ui.tooling)
}
