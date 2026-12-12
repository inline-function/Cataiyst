plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * The browser shell. It owns no editor logic: the text kernel comes from :editor, the panel
 * vocabulary from :plugin and the palette, spacing and glyphs from :design. What is here is
 * layout and wiring, the same split the Android shell keeps.
 *
 * Only the wasmJs target is declared: this module exists to be opened in a browser, and a
 * JVM or Android artifact of it would be a shell nobody runs.
 */
kotlin {
    wasmJs {
        browser()
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.components.resources)
            implementation(compose.ui)
            implementation(projects.design)
            implementation(projects.editor)
            implementation(projects.plugin)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.coroutines.core)
        }
    }
}
