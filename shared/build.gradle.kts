import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.skie)
}

kotlin {
    val xcframeworkName = "OmniTermShared"
    val xcf = XCFramework(xcframeworkName)
    val iosDeviceOnly = providers.gradleProperty("omniterm.iosDeviceOnly").orNull == "true"
    val iosSimulatorOnly = providers.gradleProperty("omniterm.iosSimulatorOnly").orNull == "true"

    val iosTargets = when {
        iosDeviceOnly -> listOf(iosArm64())
        iosSimulatorOnly -> listOf(iosSimulatorArm64())
        else -> listOf(iosArm64(), iosSimulatorArm64())
    }

    iosTargets.forEach { target ->
        target.binaries.framework {
            baseName = xcframeworkName
            isStatic = true
            export(project(":core"))
            export(project(":domain"))
            xcf.add(this)
        }
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        commonMain.dependencies {
            api(project(":core"))
            api(project(":domain"))
            implementation(project(":data"))
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
        }
    }
}
