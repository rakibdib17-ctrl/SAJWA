plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.sajwa.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.sajwa.app"
        minSdk = 23
        targetSdk = 36
        versionCode = 3
        versionName = "1.0.0"
    }
    signingConfigs {
        create("release") {
            val storePath = System.getenv("SAJWA_UPLOAD_STORE_FILE")
            if (!storePath.isNullOrBlank()) storeFile = file(storePath)
            storePassword = System.getenv("SAJWA_UPLOAD_STORE_PASSWORD")
            keyAlias = System.getenv("SAJWA_UPLOAD_KEY_ALIAS")
            keyPassword = System.getenv("SAJWA_UPLOAD_KEY_PASSWORD")
        }
    }
    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("com.batoulapps.adhan:adhan:1.2.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.webkit:webkit:1.12.1")
}