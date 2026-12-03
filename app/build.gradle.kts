plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.hesabdari"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.hesabdari.stable"
        minSdk = 23
        targetSdk = 28
        versionCode = 30
        // Adds invoice settlements and bank-linked check lifecycle accounting while preserving existing data.
        versionName = "1.3.6"

        // The target phone (Galaxy A54) uses ARM64; omit unused emulator/x86 native runtimes.
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    // Use a persistent debug certificate when supplied by GitHub Actions.
    // Without these environment variables, local debug builds keep Android's default signing.
    val stableStore = System.getenv("ANDROID_KEYSTORE_PATH")
    if (!stableStore.isNullOrBlank()) {
        signingConfigs {
            create("stableDebug") {
                storeFile = file(stableStore)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
        buildTypes {
            getByName("debug") {
                signingConfig = signingConfigs.getByName("stableDebug")
            }
        }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("net.java.dev.jna:jna:5.18.1@aar")
    implementation("com.alphacephei:vosk-android:0.3.75@aar")
    implementation(files("libs/sherpa-onnx-2.0.3.aar"))
    implementation("com.github.csukuangfj.piper-phonemize:piper-phonemize:v1.6.1")
}
