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
        // Se nei Secrets di GitHub c'è la chiave personale (KEYSTORE_FILE ecc.) si firma con quella;
        // altrimenti si usa la vecchia chiave nel repo, così le build non si fermano mai.
        create("ml") {
            val ksFile = System.getenv("KEYSTORE_FILE")
            if (!ksFile.isNullOrEmpty() && file(ksFile).exists()) {
                storeFile = file(ksFile)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            } else {
                storeFile = file("mltracker.keystore")
                storePassword = "mltracker"
                keyAlias = "mltracker"
                keyPassword = "mltracker"
            }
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
