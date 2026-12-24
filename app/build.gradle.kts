plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.pocketnoc"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.pocketnoc"
        minSdk = 26
        targetSdk = 36
        versionCode = 152
        versionName = "1.1"
    }

    val ksFile = file(System.getenv("POCKET_NOC_KEYSTORE_PATH") ?: "keystore/pocket-noc.jks")
    if (ksFile.exists()) {
        signingConfigs {
            create("pocketNoc") {
                storeFile = ksFile
                storePassword = System.getenv("POCKET_NOC_STORE_PASSWORD") ?: ""
                keyAlias = System.getenv("POCKET_NOC_KEY_ALIAS") ?: "pocket_noc"
                keyPassword = System.getenv("POCKET_NOC_KEY_PASSWORD") ?: ""
            }
        }
    }

    buildTypes {
        getByName("debug") {
            if (ksFile.exists()) {
                signingConfig = signingConfigs.getByName("pocketNoc")
            }
        }
        getByName("release") {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (ksFile.exists()) {
                signingConfig = signingConfigs.getByName("pocketNoc")
            }
        }
    }

    buildFeatures {
        compose = true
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
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.work:work-runtime-ktx:2.9.0")

    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")
}
