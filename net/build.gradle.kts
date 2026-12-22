plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.github.sodafmr.cardo.net"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    api(project(":net-api"))
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
}

tasks.withType<Test>().configureEach {
    // NetHostTest compares the hosts in the code with the list the build check reads.
    systemProperty("cardo.hosts.file", rootProject.file("gradle/privacy/hosts.txt").absolutePath)
    inputs.file(rootProject.file("gradle/privacy/hosts.txt")).withPropertyName("hosts")
}
