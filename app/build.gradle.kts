plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.gplroute.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.gplroute.app"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
    }

    // Clé de signature : app/signing.keystore, déchiffré par le build GitHub à partir de
    // app/signing.keystore.enc avec le secret SIGNING_PASSWORD (jamais en clair dans le dépôt).
    // Sans ce fichier (build local), on signe avec la clé de debug d'Android Studio.
    val signingFile = file("signing.keystore")
    val signingPassword = System.getenv("SIGNING_PASSWORD")
    val canSign = signingFile.exists() && !signingPassword.isNullOrEmpty()
    signingConfigs {
        if (canSign) {
            create("perso") {
                storeFile = signingFile
                storePassword = signingPassword
                keyAlias = "stationsgpl"
                keyPassword = signingPassword
            }
        }
    }

    buildTypes {
        debug {
            if (canSign) signingConfig = signingConfigs.getByName("perso")
        }
        release {
            isMinifyEnabled = false
            signingConfig = if (canSign) signingConfigs.getByName("perso") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.osmdroid:osmdroid-android:6.1.20")

    testImplementation("junit:junit:4.13.2")
}
