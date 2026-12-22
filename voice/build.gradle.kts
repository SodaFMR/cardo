plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.github.sodafmr.cardo.voice"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    androidResources {
        // The speech model is read in place, and compressing the others saves almost nothing.
        noCompress += "onnx"
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    packaging {
        // Same reason as in :app: only arm64-v8a and x86_64 are used, and two libraries collide on the others.
        jniLibs.excludes += setOf("lib/x86/**", "lib/armeabi-v7a/**")
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":third-party:sherpa-onnx"))
    implementation(libs.onnxruntime.android)
    api(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)

    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
