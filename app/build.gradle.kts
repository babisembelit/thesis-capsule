import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

// The release key, made once by setup-signing.sh and kept outside this repo.
// Without it, the release APK is built unsigned.
val signingDir = File(
    providers.environmentVariable("THESIS_CAPSULE_SIGNING").orNull
        ?: "${System.getProperty("user.home")}/.thesis-capsule"
)
val signingSettings = File(signingDir, "signing.properties")

android {
    namespace = "com.thesis_capsule"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.thesis_capsule"
        minSdk = 26
        targetSdk = 37
        versionCode = 3
        versionName = "1.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (signingSettings.exists()) {
            create("release") {
                val secret = Properties()
                    .apply { signingSettings.inputStream().use { load(it) } }
                    .getProperty("password")
                storeFile = File(signingDir, "release.jks")
                storePassword = secret
                keyAlias = "thesis-capsule"
                keyPassword = secret
            }
        }
    }

    buildTypes {
        debug {
            // The local test server, reached over USB with `adb reverse tcp:8787 tcp:8787`.
            buildConfigField("String", "SERVER_URL", "\"http://localhost:8787\"")
        }
        release {
            buildConfigField("String", "SERVER_URL", "\"https://thesis-capsule.weekendwallstreet.workers.dev\"")
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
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
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.work.runtime)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.mobile.wallet.adapter.clientlib)
    implementation(libs.mobile.wallet.adapter.common)
    implementation(libs.multimult)
    implementation(libs.okhttp)
    implementation(libs.seeker.connect)
    implementation(libs.seeker.connect.compose)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
