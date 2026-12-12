import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

/**
 * Design tokens for Cataiyst, shared by the Android app and the wasmJs web target.
 * Everything here is pure common code: the palette (dark/light), the Ui spacing
 * constants, the named state colors and the AccentBar/ToneBar primitives.
 * The Android app keeps thin delegating wrappers in its Visuals.kt so existing
 * call sites do not need import changes.
 */
kotlin {
    jvm()
    wasmJs {
        browser()
    }
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.ui)
            implementation(compose.material3)
            implementation(projects.editor)
        }
    }
}

android {
    namespace = "com.cataiyst.design"
    compileSdk = 36

    defaultConfig {
        minSdk = 29
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
