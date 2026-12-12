plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
}

/**
 * What a tab or a panel *is*, with no rendering in it.
 *
 * A shell renders a [ViewSpec]; a plugin declares one. Keeping the declared shape here — rather
 * than as a Compose function in the app — is what lets the phone's drawer and the desktop's dock
 * show the same contribution without either one owning the other's layout.
 */
kotlin {
    jvm()
    wasmJs {
        browser()
    }
    androidTarget()

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

android {
    namespace = "com.cataiyst.plugin"
    compileSdk = 36
    defaultConfig {
        minSdk = 29
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}