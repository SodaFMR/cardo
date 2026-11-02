import com.android.build.api.artifact.SingleArtifact

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

apply(from = rootProject.file("gradle/privacy-check.gradle.kts"))

@Suppress("UNCHECKED_CAST")
val registerPrivacyCheck = extra["registerPrivacyCheck"] as (String, Provider<RegularFile>) -> Unit
androidComponents {
    onVariants { variant ->
        registerPrivacyCheck(variant.name, variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
    }
}

android {
    namespace = "io.github.sodafmr.cardo"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "io.github.sodafmr.cardo"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        debug {
            ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        }
        release {
            ndk { abiFilters += "arm64-v8a" }
        }
    }

    packaging {
        jniLibs {
            // onnxruntime-android and the sherpa-onnx static AAR both ship their own lib/x86/libonnxruntime.so
            // (different builds, so pickFirsts would be wrong). We only ship arm64-v8a and x86_64, so drop
            // the ABIs we do not target before the native-lib merge sees them.
            excludes += setOf("lib/x86/**", "lib/armeabi-v7a/**")
        }
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests {
            // Roborazzi/Robolectric need merged resources, assets and the manifest on the unit-test classpath.
            isIncludeAndroidResources = true
        }
    }
}

roborazzi {
    // Committed, reviewable goldens: app/src/test/screenshots/<area>/<Name>.png (see ThemeScreenshotTest).
    outputDir.set(layout.projectDirectory.dir("src/test/screenshots"))
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":brain"))
    implementation(project(":voice"))
    implementation(project(":actions"))
    implementation(libs.onnxruntime.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.core.splashscreen)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
}
