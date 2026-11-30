plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Read the version from environment variables (CI injects these); local
// builds fall back to the defaults below. CI signs the release APK with
// -Pandroid.injected.signing.* (see .github/workflows/build-android.yml),
// so there is no signing config here.
val versionNameFromEnv: String? = System.getenv("VERSION_NAME")
val versionCodeFromEnv: String? = System.getenv("VERSION_CODE")

android {
    namespace = "com.faqxd.subhud"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.faqxd.subhud"
        minSdk = 26
        targetSdk = 34
        versionCode = versionCodeFromEnv?.toIntOrNull() ?: 1
        versionName = versionNameFromEnv ?: "0.1.0"
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // AndroidX core
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")

    // Material Components
    implementation("com.google.android.material:material:1.12.0")

    // Coroutines: reading a subtitle file off the main thread.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // JSON parsing uses the org.json classes built into the Android
    // framework; a bundled copy would be shadowed by them at runtime.

    // JVM unit tests for the pure Kotlin subtitle logic.
    testImplementation("junit:junit:4.13.2")
}
