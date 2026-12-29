import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlinx.atomicfu)
}

kotlin {
    // A "mobile" source set shared by android and iOS only, for code that needs libraries with
    // no jvm() variant. Declared through the hierarchy template, not by hand: a manual
    // dependsOn() switches the default template off, after which iosArm64Main no longer
    // includes iosMain (iOS: "expected ... has no actual declaration") and android treats
    // mobileMain as a separate module (sealed types from commonMain can't be extended).
    applyDefaultHierarchyTemplate {
        common {
            group("mobile") {
                withCompilations { it.platformType == KotlinPlatformType.androidJvm }
                group("ios") { withIos() }
            }
        }
    }
    android {
        namespace = "coredevices.pebble"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }

        androidResources {
            enable = true
        }

        withHostTestBuilder {}

        optimization {
            consumerKeepRules.file("consumer-rules.pro")
        }
    }

// Target declarations - add or remove as needed below. These define
// which platforms this KMP module supports.
// See: https://kotlinlang.org/docs/multiplatform-discover-project.html#targets


// For iOS targets, this is also where you should
// configure native binary output. For more information, see:
// https://kotlinlang.org/docs/multiplatform-build-native-binaries.html#build-xcframeworks

// A step-by-step guide on how to include this library in an XCode
// project can be found here:
// https://developer.android.com/kotlin/multiplatform/migrate
    jvm {
        compilerOptions {
            // Compose Multiplatform 1.11.1's own artifacts ship inline functions compiled at
            // JVM target 21 - staying at 17 here fails with "Cannot inline bytecode built with
            // JVM target 21 into bytecode that is being built with JVM target 17" on a clean
            // build (surfaced building on a second machine; likely always latent, just hidden
            // by warm incremental-compile caches). Independent of the android {} target above.
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }

    val xcfName = "pebbleKit"

    iosArm64 {
        binaries.framework {
            baseName = xcfName
        }
    }

    iosSimulatorArm64 {
        binaries.framework {
            baseName = xcfName
        }
    }

// Source set declarations.
// Declaring a target automatically creates a source set with the same name. By default, the
// Kotlin Gradle Plugin creates additional source sets that depend on each other, since it is
// common to share sources between related targets.
// See: https://kotlinlang.org/docs/multiplatform-hierarchy.html
    sourceSets {
        all {
            languageSettings {
                optIn("kotlin.uuid.ExperimentalUuidApi")
                optIn("androidx.compose.material3.ExperimentalMaterial3Api")
                optIn("androidx.compose.foundation.layout.ExperimentalLayoutApi")
                optIn("kotlin.time.ExperimentalTime")
                optIn("androidx.compose.material3.ExperimentalMaterial3ExpressiveApi")
            }
        }
        commonMain {
            dependencies {
                implementation(project(":libpebble3"))
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(libs.compose.material3)
                implementation(compose.materialIconsExtended)
                implementation(libs.koin.core)
                implementation(libs.koin.compose)
                implementation(libs.koin.compose.viewmodel)
                implementation(compose.components.resources)
                implementation(libs.androidx.navigation.compose)
                implementation(libs.paging.compose)
                implementation(compose.components.uiToolingPreview)
                implementation(libs.kotlinx.io.core)
                implementation(libs.kermit)
                implementation(project(":util"))
                implementation(libs.serialization)
                implementation(libs.kotlinx.datetime)
                implementation(libs.settings)
                implementation(libs.settings.test)
                implementation(libs.settings.serialization)
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.contentNegotiation)
                implementation(libs.ktor.client.serialization.json)
                implementation(libs.coil)
                implementation(libs.coil.ktor)
                implementation(libs.webview)
                implementation(libs.backhandler)
                api(libs.uri)
                implementation(libs.firebase.auth)
                implementation(libs.firebase.firestore)
                api(project(":cactus"))
                api(libs.algolia)
                implementation(libs.reorderable)
                implementation(libs.compass.geocoder)
                implementation(libs.compass.autocomplete)
                implementation(project(":libindex"))
            }
        }

        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.coroutines.test)
                implementation(libs.ktor.client.mock)
            }
        }

        // com.viktormykhailiv:health-kmp and dev.gitlive:firebase-crashlytics publish no jvm()
        // variant (see docs/ubuntu-touch-poc-plan.md). RealPlatformHealthSync (the only
        // health-kmp-backed class) lives here; the crashlytics touch points instead go through
        // a small expect/actual seam (util/Crashlytics.kt) since they're a handful of one-line
        // calls, not worth a whole class split.
        val mobileMain by getting {
            dependencies {
                implementation(libs.health.kmp)
                implementation(libs.firebase.crashlytics)
                implementation(libs.compass.geocoder.mobile)
                implementation(libs.compass.autocomplete.mobile)
                implementation(libs.coredevices.speex)
            }
        }

        androidMain {
            dependencies {
                // Add Android-specific dependencies here. Note that this source set depends on
                // commonMain by default and will correctly pull the Android artifacts of any KMP
                // dependencies declared in commonMain.
                implementation(compose.uiTooling)
                implementation(libs.androidx.activity.compose)
                // gitlive's compile variant declares com.google.firebase:* without versions.
                implementation(project.dependencies.platform(libs.firebase.bom))
            }
        }

        iosMain {
            dependencies {
                // Add iOS-specific dependencies here. This a source set created by Kotlin Gradle
                // Plugin (KGP) that each specific iOS target (e.g., iosX64) depends on as
                // part of KMP’s default source set hierarchy. Note that this source set depends
                // on common by default and will correctly pull the iOS artifacts of any
                // KMP dependencies declared in commonMain.
            }
        }

        jvmMain {
            dependencies {
            }
        }
    }

}

compose.resources {
    packageOfResClass = "coreapp.pebble.generated.resources"
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        freeCompilerArgs.addAll(listOf(
            "-P",
            "plugin:androidx.compose.compiler.plugins.kotlin:reportsDestination=" +
                    project.buildDir.absolutePath + "/compose_metrics",
            "-P",
            "plugin:androidx.compose.compiler.plugins.kotlin:metricsDestination=" +
                    project.buildDir.absolutePath + "/compose_metrics"
        ))
    }
}