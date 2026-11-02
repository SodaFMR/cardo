plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.commons.codec)
    compileOnly(libs.onnxruntime)
    testImplementation(libs.onnxruntime)

    testImplementation(platform(libs.junit5.bom))
    testImplementation(libs.junit5.jupiter)
    testRuntimeOnly(libs.junit5.platform.launcher)
    testImplementation(kotlin("reflect"))
}

tasks.test {
    useJUnitPlatform()
}
