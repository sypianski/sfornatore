import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) load(f.inputStream())
}

android {
    namespace = "cc.sypianski.sfornatore"
    compileSdk = 35

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("sfornatore") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    defaultConfig {
        applicationId = "cc.sypianski.sfornatore"
        minSdk = 26
        targetSdk = 35
        versionCode = 16
        versionName = "0.10.1"
    }

    // Dwa identyfikatory równolegle: „legacy” to dotychczasowa aplikacja (aktualizacje z niej działają),
    // „sypianski” to nowy identyfikator zgodny z regułą app.sypianski.* — instalują się obok siebie.
    flavorDimensions += "appid"
    productFlavors {
        create("legacy") {
            dimension = "appid"
            applicationId = "cc.sypianski.sfornatore"
        }
        create("sypianski") {
            dimension = "appid"
            applicationId = "app.sypianski.sfornatore"
        }
    }

    buildTypes {
        val sig = signingConfigs.findByName("sfornatore")
        debug {
            if (sig != null) signingConfig = sig
        }
        release {
            if (sig != null) signingConfig = sig
            isMinifyEnabled = false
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
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    debugImplementation(libs.androidx.ui.tooling)
}
