import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.testiauto"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.testiauto"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "1.5"
        // Schermata piena (Car App Library): le auto vere la accettano solo da Google Play, e finché
        // è presente il simulatore apre quella al posto dell'app musicale. Per averla: -PfullScreenCarApp
        manifestPlaceholders["fullScreenCarApp"] = providers.gradleProperty("fullScreenCarApp").isPresent
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Uso personale: stessa firma della versione di sviluppo, così si aggiorna senza perdere i permessi.
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    lint {
        // L'app rispecchia Spotify e non ha un catalogo: la ricerca vocale spetta a Spotify.
        disable += setOf("MissingIntentFilterForMediaSearch", "MissingOnPlayFromSearch")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // Android for Cars App Library: schermata dell'app su Android Auto
    implementation("androidx.car.app:app:1.7.0")
    implementation("androidx.car.app:app-projected:1.7.0")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("junit:junit:4.13.2")
}
