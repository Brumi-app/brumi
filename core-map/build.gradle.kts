plugins {
    id("brumi.android.library")
    id("brumi.android.compose")
}

android {
    namespace = "app.brumi.core.map"
}

dependencies {
    api(project(":core-theme"))
    implementation(libs.maplibre.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.lifecycle.runtime.compose)
    testImplementation(libs.junit)
}
