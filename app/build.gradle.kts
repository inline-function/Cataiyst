import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * Endpoints and keys never enter source. They live in local.properties (untracked)
 * and reach the app as BuildConfig fields at compile time.
 */
val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) FileInputStream(file).use { load(it) }
}

fun prop(key: String, default: String = ""): String =
    (localProps.getProperty(key) ?: System.getenv(key.replace('.', '_').uppercase()) ?: default)
        .replace("\\", "\\\\").replace("\"", "\\\"")

android {
    namespace = "com.cataiyst.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.cataiyst.app"
        // SELinux denies app_data_file:execute_no_trans to apps targeting API 29 and above, which
        // is what stops a binary unpacked into our own data dir from being exec'd. Termux still
        // ships at 28 for this reason. -Pcataiyst.legacyExec builds the side that can exec.
        val legacyExec = providers.gradleProperty("cataiyst.legacyExec").isPresent
        minSdk = 29
        targetSdk = if (legacyExec) 28 else 36
        versionCode = 1
        versionName = "0.1-demo"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Unit tests run on the JVM; android.util.Log has no implementation there. Returning defaults
    // keeps logging in production code without a test-only abstraction.
    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        // The spike asks whether a binary the installer itself extracts can be exec'd; that only
        // has a chance when native libs land as real files instead of being mapped from the apk.
        jniLibs.useLegacyPackaging = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(projects.editor)
    implementation(projects.plugin)
    implementation(projects.design)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    // Parsing is bought, rendering is not: the AST comes out of commonmark with its source spans,
    // and every block is then drawn by this module. See MarkdownAst.kt for why the seam sits there.
    implementation(libs.commonmark)
    implementation(libs.commonmark.ext.gfm.tables)
    implementation(libs.commonmark.ext.gfm.strikethrough)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Shizuku hands Cataiyst ADB-level (shell uid) privileges, but only when the user grants them
    // in the Shizuku manager; the provider is the binder channel, and nothing here uses the grant
    // for more than showing it is held until a runtime tier leans on it.
    // Plugin scripts run on one engine on both platforms; Rhino is pure Java, so the same semantics
    // are available on Android and later on the desktop JVM.
    implementation("org.mozilla:rhino:1.7.15")

    testImplementation("junit:junit:4.13.2")
    testImplementation(kotlin("test"))

    implementation("dev.rikka.shizuku:api:13.1.5")
    // The service's own AIDL: `Shizuku.newProcess` is gone in 13, but `IShizukuService.newProcess`
    // is still the supported way to run a shell command, so the stub has to be on the classpath.
    implementation("dev.rikka.shizuku:aidl:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
