plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "io.github.tunlezah.shedload"
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        applicationId = "io.github.tunlezah.shedload"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 3
        versionName = "0.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The signing key lives in GitHub's secrets, never in this repository. Without it a build is
    // signed with a throwaway key, and Android won't install that over an earlier build.
    val keyFile = providers.environmentVariable("SHEDLOAD_KEY_FILE").orNull
    if (keyFile != null) {
        signingConfigs.getByName("debug") {
            storeFile = file(keyFile)
            storePassword = providers.environmentVariable("SHEDLOAD_KEY_PASSWORD").get()
            keyAlias = "shedload"
            keyPassword = storePassword
        }
    }

    testOptions {
        managedDevices {
            localDevices {
                // The oldest Android the app supports, and the one on the test phone.
                for (level in listOf(31, 35)) {
                    create("api$level") {
                        device = "Pixel 6"
                        apiLevel = level
                        systemImageSource = "google_apis"
                    }
                }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.activity.compose)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.ext)
    androidTestImplementation(libs.androidx.uiautomator)
}
