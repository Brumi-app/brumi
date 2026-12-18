pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Brumi"

include(
    ":app-phone",
    ":app-car",
    ":core-model",
    ":core-theme",
    ":core-map",
    ":core-navigation",
    ":core-data",
)
