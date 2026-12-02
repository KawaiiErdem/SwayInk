import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

base {
    archivesName.set("SwayInk-v1.2.2")
}

android {
    namespace = "com.swayink.studio"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.swayink.studio"
        minSdk = 29
        targetSdk = 35
        versionCode = 10
        versionName = "1.2.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val keystorePropsFile = rootProject.file("signing/keystore.properties")
    val envKeystorePath = System.getenv("SWAYINK_KEYSTORE_PATH")

    signingConfigs {
        if (!envKeystorePath.isNullOrBlank() && file(envKeystorePath).exists()) {
            create("release") {
                storeFile = file(envKeystorePath)
                storePassword = System.getenv("SWAYINK_STORE_PASSWORD") ?: ""
                keyAlias = System.getenv("SWAYINK_KEY_ALIAS") ?: ""
                keyPassword = System.getenv("SWAYINK_KEY_PASSWORD") ?: ""
            }
        } else if (keystorePropsFile.exists()) {
            val props = Properties().apply {
                keystorePropsFile.inputStream().use { load(it) }
            }
            val sf = props.getProperty("storeFile")
            val resolvedStoreFile = if (!sf.isNullOrBlank()) {
                val direct = file(sf)
                if (direct.exists()) direct else File(keystorePropsFile.parentFile, sf)
            } else {
                null
            }
            if (resolvedStoreFile != null && resolvedStoreFile.exists()) {
                create("release") {
                    storeFile = resolvedStoreFile
                    storePassword = props.getProperty("storePassword")
                    keyAlias = props.getProperty("keyAlias")
                    keyPassword = props.getProperty("keyPassword")
                }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":shared"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")

    implementation("androidx.input:input-motionprediction:1.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
