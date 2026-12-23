plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("io.github.takahirom.roborazzi")
}

// The release key lives outside the repo and the cloud: ~/.secrets/tirelire-android.jks, its
// password in tirelire-android.pass. Without them, release builds come out unsigned.
val secrets = File(System.getProperty("user.home"), ".secrets")
val releaseKey = File(secrets, "tirelire-android.jks")
val releasePassword = File(secrets, "tirelire-android.pass")

android {
    namespace = "local.tirelire.android"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "local.tirelire.android"
        minSdk = 34
        targetSdk = 36
        versionCode = 15
        versionName = "0.4.0"
    }
    signingConfigs {
        if (releaseKey.exists() && releasePassword.exists()) {
            create("release") {
                storeFile = releaseKey
                storePassword = releasePassword.readText().trim()
                keyAlias = "tirelire"
                keyPassword = storePassword
            }
        }
    }
    buildTypes {
        debug {
            // Installs beside the release from Obtainium, never over it.
            applicationIdSuffix = ".debug"
            resValue("string", "app_name", "Tirelire debug")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
            resValue("string", "app_name", "Tirelire")
        }
    }
    buildFeatures {
        compose = true
        resValues = true
    }
    testOptions {
        unitTests {
            // Robolectric draws the screenshot tests with the app's own resources.
            isIncludeAndroidResources = true
            all {
                it.jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED", "--add-opens=java.base/java.io=ALL-UNNAMED")
                it.maxHeapSize = "2g"
            }
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("androidx.glance:glance-appwidget:1.2.0")
    implementation("androidx.glance:glance-material3:1.2.0")
    testImplementation(kotlin("test-junit"))
    // Screenshot tests of the main screens (src/test/screenshots), drawn on the JVM.
    testImplementation("org.robolectric:robolectric:4.17")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.83.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.83.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("com.google.android.material:material:1.14.0")
}
