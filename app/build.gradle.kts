import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// ---------------------------------------------------------------------------
// Roll Call Track billing configuration
//
// This app does not use Google Play Billing. Pro checkout is a RevenueCat
// Web Purchase Link (Stripe is the gateway) opened in Chrome Custom Tabs.
//
// Before distributing a build that can take payment:
//   1. Attach Stripe to the RevenueCat Billing config. Do not leave a
//      claimable sandbox as the live gateway.
//   2. Create products at $1.99/month and $19.99/year, an offering, and an
//      entitlement the site calls "adfree" (Pro in the app).
//   3. Create a PRODUCTION Web Purchase Link under Funnels → Purchase Links.
//   4. Replace WEB_PURCHASE_TOKEN below with that production token only.
//      Never paste a sandbox token. The app refuses to open checkout when
//      the placeholder is still set, or when the token contains "sandbox".
//   5. Copy the Redemption Links custom URL scheme from the web config and
//      set revenueCatRedemptionScheme / REDEMPTION_SCHEME (example shape:
//      rc-3fbf200a7c). It must match AndroidManifest scheme placeholder.
//   6. Optionally set MONTHLY_PACKAGE_ID and ANNUAL_PACKAGE_ID to the
//      offering package identifiers (often $rc_monthly and $rc_annual) so
//      checkout skips the hosted package picker.
//
// The entitlement check is https://rollcalltrack.com/api/entitlement
// (override ENTITLEMENT_URL). The app sends app_uid and, when a redemption
// link is opened, redemption_token and redeem_url. No RevenueCat secret key
// is shipped in the APK. See BillingConfig.kt and README.md.
// ---------------------------------------------------------------------------

android {
    namespace = "com.rollcalltrack.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.rollcalltrack.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        // RevenueCat dashboard → Web config → Redemption Links → custom scheme.
        // Placeholder until the live scheme is copied. Lowercase, no spaces.
        manifestPlaceholders["revenueCatRedemptionScheme"] = "rc-pending"

        buildConfigField("String", "SITE_ORIGIN", "\"https://rollcalltrack.com\"")
        buildConfigField(
            "String",
            "ENTITLEMENT_URL",
            "\"https://rollcalltrack.com/api/entitlement\"",
        )
        buildConfigField(
            "String",
            "WEB_PURCHASE_TOKEN",
            "\"REPLACE_WITH_REVENUECAT_WEB_PURCHASE_LINK_TOKEN\"",
        )
        buildConfigField("String", "REDEMPTION_SCHEME", "\"rc-pending\"")
        // Leave blank until they match the live offering. "$" must be escaped.
        buildConfigField("String", "MONTHLY_PACKAGE_ID", "\"\"")
        buildConfigField("String", "ANNUAL_PACKAGE_ID", "\"\"")

        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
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

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
}
