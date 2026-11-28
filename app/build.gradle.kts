plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.traductorpantalla"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.traductorpantalla"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.2")

    // OCR en el dispositivo (modelo incluido en la app, no necesita descarga)
    implementation("com.google.mlkit:text-recognition:16.0.1")

    // Traducción en el dispositivo (inglés -> español); descarga el idioma la primera vez
    implementation("com.google.mlkit:translate:17.0.3")
}
