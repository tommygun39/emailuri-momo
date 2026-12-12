plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "ro.momo.emailuri"
    compileSdk = 35

    defaultConfig {
        applicationId = "ro.momo.emailuri"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0.${System.getenv("GITHUB_RUN_NUMBER") ?: "0"}"
        // de unde ia aplicația versiunile noi (repository-ul public cu versiune.json)
        buildConfigField("String", "URL_PERECHE", "\"https://script.google.com/macros/s/AKfycbxi0m9F93LNTA3nlQ97QnPCoRiHlIQlbXqT_cZ4F_Qg4M0I7Ym2Jhm-vQXSjapkEh-e/exec\"")
        buildConfigField("String", "REPO_ACTUALIZARI", "\"tommygun39/emailuri-momo\"")
    }

    // Aceeași cheie la fiecare construire, ca actualizările să se instaleze peste versiunea veche.
    signingConfigs {
        create("personal") {
            storeFile = file("cheie-semnare.jks")
            storePassword = "emailuri-momo"
            keyAlias = "emailuri"
            keyPassword = "emailuri-momo"
        }
    }
    buildTypes {
        release {
            // Optimizare R8: aplicație mai mică și mai rapidă (Compose rulează mult mai fluid)
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("personal")
        }
        debug { signingConfig = signingConfigs.getByName("personal") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
}
