plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "fr.rom.tickets"
    compileSdk = 35

    defaultConfig {
        applicationId = "fr.rom.tickets"
        minSdk = 26
        targetSdk = 35
        val run = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionCode = run
        versionName = "1.0.$run"
    }

    // Signature fixe : chaque nouvelle version s'installe par-dessus l'ancienne
    // sans perdre l'historique.
    signingConfigs {
        create("perso") {
            storeFile = file("tickets.keystore")
            storePassword = "tickets"
            keyAlias = "tickets"
            keyPassword = "tickets"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("perso")
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("perso")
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
    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/LICENSE.md",
                "META-INF/NOTICE.md",
                "META-INF/LICENSE",
                "META-INF/NOTICE",
            )
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    // Scanner de documents Google : détection des bords, recadrage, redressement
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0-beta1")

    // Envoi des e-mails en SMTP
    implementation("com.sun.mail:android-mail:1.6.7")
    implementation("com.sun.mail:android-activation:1.6.7")

    // Miniatures
    implementation("io.coil-kt:coil-compose:2.7.0")
}
