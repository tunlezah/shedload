plugins {
    alias(libs.plugins.android.test)
}

// Tests the installed app from the outside, so they can stop it and start it again.
android {
    namespace = "io.github.tunlezah.shedload.journey"
    targetProjectPath = ":androidApp"
    experimentalProperties["android.experimental.self-instrumenting"] = true
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    testOptions {
        managedDevices {
            localDevices {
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
}

dependencies {
    implementation(libs.androidx.test.runner)
    implementation(libs.androidx.test.ext)
    implementation(libs.androidx.uiautomator)
}
