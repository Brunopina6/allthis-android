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

rootProject.name = "allthis-android"

include(":app")
// Núcleo (nodos transversales)
include(":core-common")
include(":core-designsystem")
include(":core-database")
include(":core-data")
include(":core-notifications")
include(":core-alarms")
// Funcionalidades (nodos de producto)
include(":feature-dashboard")
include(":feature-countdown")
include(":feature-reminders")
include(":feature-notes")
include(":feature-calendar")
include(":feature-settings")
