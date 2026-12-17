import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
val releaseDate = LocalDate.now(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
val apiKey = providers.gradleProperty("FIREBASE_API_KEY").orElse("").get()
val appId = providers.gradleProperty("FIREBASE_APP_ID").orElse("").get()
val projectId = providers.gradleProperty("FIREBASE_PROJECT_ID").orElse("onekey-5067d").get()
val bucket = providers.gradleProperty("FIREBASE_STORAGE_BUCKET").orElse("onekey-5067d.firebasestorage.app").get()
val buildNumber = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1).coerceAtLeast(1)
val stableStorePath = System.getenv("ONEVAULT_KEYSTORE_PATH").orEmpty()

android {
    buildFeatures { buildConfig = true }
    namespace = "com.nir8.onevault"
    compileSdk = 35
    defaultConfig {
        buildConfigField("String", "RELEASE_DATE", "\"$releaseDate\"")
        applicationId = "com.nir8.onevault"
        minSdk = 23
        targetSdk = 35
        // Each GitHub release must have a strictly increasing Android versionCode
        // so Android recognises it as an update rather than the same/older build.
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
    }
    buildFeatures { buildConfig = true }
    signingConfigs {
        if (stableStorePath.isNotBlank()) {
            create("stable") {
                storeFile = file(stableStorePath)
                storePassword = System.getenv("ONEVAULT_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ONEVAULT_KEY_ALIAS")
                keyPassword = System.getenv("ONEVAULT_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        debug {
            if (stableStorePath.isNotBlank()) signingConfig = signingConfigs.getByName("stable")
            buildConfigField("boolean", "STABLE_SIGNING", stableStorePath.isNotBlank().toString())
            buildConfigField("String", "FIREBASE_API_KEY", "\"$apiKey\"")
            buildConfigField("String", "FIREBASE_APP_ID", "\"$appId\"")
            buildConfigField("String", "FIREBASE_PROJECT_ID", "\"$projectId\"")
            buildConfigField("String", "FIREBASE_STORAGE_BUCKET", "\"$bucket\"")
        }
        release {
            if (stableStorePath.isNotBlank()) signingConfig = signingConfigs.getByName("stable")
            isMinifyEnabled = false
            buildConfigField("boolean", "STABLE_SIGNING", stableStorePath.isNotBlank().toString())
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
