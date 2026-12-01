plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val appVersion = rootProject.file("version.txt").readText().trim()

android {
    namespace = "com.marco.mltracker"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.marco.mltracker"
        minSdk = 26
        targetSdk = 34
        versionCode = appVersion.split(".").let { p ->
            (p.getOrNull(0)?.toIntOrNull() ?: 1) * 10000 + (p.getOrNull(1)?.toIntOrNull() ?: 0) * 100 + (p.getOrNull(2)?.toIntOrNull() ?: 0)
        }
        versionName = appVersion
    }

    signingConfigs {
        // chiave fissa nel repo: ogni versione ha la stessa firma e si aggiorna sopra la precedente
        create("ml") {
            storeFile = file("mltracker.keystore")
            storePassword = "mltracker"
            keyAlias = "mltracker"
            keyPassword = "mltracker"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("ml")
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
    }
    lint {
        // la build non si ferma per avvisi di lint: gli errori veri li segnala il compilatore
        abortOnError = false
        checkReleaseBuilds = false
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.osmdroid:osmdroid-android:6.1.18")
    implementation("com.github.marco90-cyber:MLTheme:1.0.1")
}
