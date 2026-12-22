// Plugins are declared here (apply false) so every module shares one classpath and one version each.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.roborazzi) apply false
}

// The Android the tests run on, resolved and checked like any other dependency. Robolectric itself stays offline.
val robolectricAndroid = configurations.create("robolectricAndroid") { isTransitive = false }
dependencies { robolectricAndroid(libs.robolectric.android) }
subprojects {
    tasks.withType<Test>().configureEach {
        inputs.files(robolectricAndroid)
        doFirst {
            systemProperty("robolectric.offline", "true")
            systemProperty("robolectric.dependency.dir", robolectricAndroid.singleFile.parent)
        }
    }
}
