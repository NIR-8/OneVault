plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
val apiKey = providers.gradleProperty("FIREBASE_API_KEY").orElse("").get()
val appId = providers.gradleProperty("FIREBASE_APP_ID").orElse("").get()
val projectId = providers.gradleProperty("FIREBASE_PROJECT_ID").orElse("onekey-5067d").get()
val bucket = providers.gradleProperty("FIREBASE_STORAGE_BUCKET").orElse("onekey-5067d.firebasestorage.app").get()
android {
    namespace = "com.nir8.onevault"
    compileSdk = 35
    defaultConfig { applicationId = "com.nir8.onevault"; minSdk = 23; targetSdk = 35; versionCode = 1; versionName = "1.0.0" }
    buildFeatures { buildConfig = true }
    buildTypes {
        debug {
            buildConfigField("String", "FIREBASE_API_KEY", "\"$apiKey\"")
            buildConfigField("String", "FIREBASE_APP_ID", "\"$appId\"")
            buildConfigField("String", "FIREBASE_PROJECT_ID", "\"$projectId\"")
            buildConfigField("String", "FIREBASE_STORAGE_BUCKET", "\"$bucket\"")
        }
        release {
            isMinifyEnabled = false
            buildConfigField("String", "FIREBASE_API_KEY", "\"$apiKey\"")
            buildConfigField("String", "FIREBASE_APP_ID", "\"$appId\"")
            buildConfigField("String", "FIREBASE_PROJECT_ID", "\"$projectId\"")
            buildConfigField("String", "FIREBASE_STORAGE_BUCKET", "\"$bucket\"")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("com.google.android.material:material:1.12.0")
}
