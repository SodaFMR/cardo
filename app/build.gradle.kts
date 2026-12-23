import com.android.build.api.artifact.ScopedArtifact
import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.ScopedArtifacts

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

apply(from = rootProject.file("gradle/privacy-check.gradle.kts"))

@Suppress("UNCHECKED_CAST")
val registerPrivacyCheck = extra["registerPrivacyCheck"] as (Map<String, Any>) -> List<TaskProvider<Task>>

@Suppress("UNCHECKED_CAST")
val projectJarsOf = extra["projectJarsOf"] as (Task) -> ListProperty<RegularFile>

@Suppress("UNCHECKED_CAST")
val projectDirectoriesOf = extra["projectDirectoriesOf"] as (Task) -> ListProperty<Directory>

androidComponents {
    onVariants { variant ->
        val classJars = variant.runtimeConfiguration.incoming.artifactView {
            attributes.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "android-classes-jar")
        }.artifacts
        registerPrivacyCheck(
            mapOf(
                "name" to variant.name,
                "flavor" to variant.flavorName.orEmpty(),
                "baseName" to "${variant.flavorName}-${variant.buildType}",
                "release" to (variant.buildType == "release"),
                "applicationId" to variant.applicationId,
                "mergedManifest" to variant.artifacts.get(SingleArtifact.MERGED_MANIFEST),
                "nativeLibraries" to variant.artifacts.get(SingleArtifact.MERGED_NATIVE_LIBS),
                "apk" to variant.artifacts.get(SingleArtifact.APK),
                "libraries" to classJars.resolvedArtifacts.map { jars ->
                    jars.map { jar ->
                        val id = jar.id.componentIdentifier
                        "${if (id is ProjectComponentIdentifier) "project ${id.projectPath}" else id.displayName}|${jar.file}"
                    }.sorted()
                },
                "libraryFiles" to classJars.artifactFiles,
                "fixtureClasspath" to files(sdkComponents.bootClasspath, classJars.artifactFiles),
            ),
        ).forEach { task ->
            variant.artifacts.forScope(ScopedArtifacts.Scope.PROJECT).use(task)
                .toGet(ScopedArtifact.CLASSES, projectJarsOf, projectDirectoriesOf)
        }
    }
}

android {
    namespace = "io.github.sodafmr.cardo"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "io.github.sodafmr.cardo"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        // scripts/release.sh passes these on the command line; plain builds get the dev defaults.
        versionCode = (providers.gradleProperty("cardoVersionCode").orNull ?: "1").toInt()
        versionName = providers.gradleProperty("cardoVersionName").orNull ?: "0.1.0-dev"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Two apps from one codebase. "Cardo Offline" has no internet permission and no network code. Separate IDs
    // keep an update from turning one into the other, which would add the permission without asking.
    flavorDimensions += "network"
    productFlavors {
        create("online") {
            dimension = "network"
            isDefault = true
        }
        create("offline") {
            dimension = "network"
            applicationIdSuffix = ".offline"
            versionNameSuffix = "-offline"
        }
    }

    buildTypes {
        debug {
            ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        }
        release {
            // Always unsigned: scripts/release.sh signs the finished APK, so no plugin ever runs next to the key.
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Its rules keep the telemetry client. proguard-rules.pro keeps what the native code needs.
            optimization.keepRules { ignoreFrom("com.microsoft.onnxruntime:onnxruntime-android") }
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

    // The understanding model, as assets/nlu.
    sourceSets.getByName("main").assets.srcDir(rootProject.file("models"))

    androidResources {
        // :voice reads its models in place, which only works when they are not compressed.
        noCompress += "onnx"
        ignoreAssetsPatterns += listOf("!*.md", "!*golden*")
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests {
            // Roborazzi/Robolectric need merged resources, assets and the manifest on the unit-test classpath.
            isIncludeAndroidResources = true
            // All the screens are drawn in one process, and the default is 512 MB.
            all { it.maxHeapSize = "2g" }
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
    implementation(project(":net-api"))
    "onlineImplementation"(project(":net"))
    implementation(libs.onnxruntime.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.navigation.compose)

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

    // On a phone: scripts/box-check.sh.
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
