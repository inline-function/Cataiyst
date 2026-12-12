import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

/**
 * The editor kernel is its own module because nothing in it is about Cataiyst: it lays out
 * lines, maps offsets and moves a caret. Keeping it separate is what lets the 文件 tab, the
 * md reader and later the UI-edit tab all ride on the same primitives, and it keeps the
 * tempting-but-wrong idea of "just use BasicTextField for the text" out of the app module.
 *
 * Two targets, one behaviour. `model/`, `layout/`, `state/`, `structure/`, `highlight/`,
 * `completion/` and `action/` live in commonMain and carry no Android import; the drawing
 * surface and the popups live in androidMain. The jvm target exists so the compiler keeps
 * proving that split, not because a desktop shell is built here yet — when it is, it renders
 * the same controller instead of reimplementing selection, folds and history.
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
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        androidMain.dependencies {
            implementation(compose.material3)
        }
    }
}

android {
    namespace = "com.cataiyst.editor"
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