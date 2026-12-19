import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension

plugins {
    id("org.jetbrains.kotlin.plugin.compose")
}

pluginManager.withPlugin("com.android.library") {
    extensions.configure<LibraryExtension> { buildFeatures.compose = true }
}
pluginManager.withPlugin("com.android.application") {
    extensions.configure<ApplicationExtension> { buildFeatures.compose = true }
}

dependencies {
    val bom = platform(catalog.lib("compose-bom"))
    "implementation"(bom)
    "implementation"(catalog.lib("compose-ui"))
    "implementation"(catalog.lib("compose-ui-graphics"))
    "implementation"(catalog.lib("compose-foundation"))
    "implementation"(catalog.lib("compose-material-ripple"))
    "implementation"(catalog.lib("compose-ui-tooling-preview"))
    "debugImplementation"(catalog.lib("compose-ui-tooling"))
    "testImplementation"(bom)
}
