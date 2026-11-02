plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.commons.codec)
    implementation(libs.kotlinx.serialization.json)
    compileOnly(libs.onnxruntime)
    testImplementation(libs.onnxruntime)

    testImplementation(platform(libs.junit5.bom))
    testImplementation(libs.junit5.jupiter)
    testRuntimeOnly(libs.junit5.platform.launcher)
    testImplementation(kotlin("reflect"))
}

tasks.test {
    useJUnitPlatform()
    // GoldenParityTest reads the P3 artifacts from here (it skips itself when they are absent).
    systemProperty("cardo.models.nlu.dir", rootProject.file("models/nlu").absolutePath)
    inputs.files(fileTree(rootProject.file("models/nlu"))).withPropertyName("nluModels").optional()
}
