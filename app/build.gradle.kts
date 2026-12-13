import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// ---------------------------------------------------------------------------
// Roll Call Track billing
//
// Pro checkout is live Stripe Checkout on the rollcalltrack.com Worker,
// opened in Chrome Custom Tabs. This app does not use Google Play Billing,
// AdMob, or an AdSense SDK, and it does not ship a payment secret.
//
//   Monthly  GET https://rollcalltrack.com/pro/checkout?plan=monthly&app_user_id=
//   Yearly   GET https://rollcalltrack.com/pro/checkout?plan=yearly&app_user_id=
//   Status   GET https://rollcalltrack.com/api/pro/status?app_user_id=&email=&session_id=
//   Return   rollcalltrack://pro/activate?session_id=cs_...
//
// app_user_id is the install UUID from SecureStore. Optional email is the
// address used at Stripe Checkout (checkout prefill and Restore Purchase).
//
// Direct installs also call, with User-Agent RollCallTrack-Android/{version}:
//   POST https://rollcalltrack.com/api/app/subscribe
//   GET  https://rollcalltrack.com/api/app/latest
// ---------------------------------------------------------------------------

android {
    namespace = "com.rollcalltrack.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.rollcalltrack.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.1.0"

        buildConfigField("String", "SITE_ORIGIN", "\"https://rollcalltrack.com\"")

        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
        }
    }

    // public and owner share applicationId so an owner APK updates a public install.
    flavorDimensions += "edition"
    productFlavors {
        create("public") {
            dimension = "edition"
            buildConfigField("boolean", "PRO_PREUNLOCKED", "false")
        }
        create("owner") {
            dimension = "edition"
            buildConfigField("boolean", "PRO_PREUNLOCKED", "true")
        }
    }

    val keystorePropertiesFile = listOf(
        rootProject.file("keystore.properties"),
        file("${System.getProperty("user.home")}/.rollcalltrack/keystore.properties"),
    ).firstOrNull { it.exists() }

    val keystoreProperties = Properties()
    if (keystorePropertiesFile != null) {
        keystorePropertiesFile.inputStream().use { keystoreProperties.load(it) }
        signingConfigs {
            create("release") {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (keystorePropertiesFile != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            isDebuggable = true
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
            excludes += "/META-INF/DEPENDENCIES"
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.security:security-crypto:1.1.0")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
}
