pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        maven("https://repo1.maven.org/maven2")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // Caché local para artefactos grandes de Robolectric descargados manualmente.
        mavenLocal { content { includeGroup("org.robolectric") } }
        google()
        maven("https://repo1.maven.org/maven2")
        mavenCentral()
    }
}

rootProject.name = "allthis-android"

// -Pallthis.iosOnly=true: solo la app de iPhone (lo usa Xcode en GitHub, donde no hace falta el SDK de Android).
val iosOnly = providers.gradleProperty("allthis.iosOnly").orNull == "true"
if (!iosOnly) {
include(":app")
// Núcleo (nodos transversales)
include(":core-common")
include(":core-designsystem")
include(":core-database")
include(":core-data")
include(":core-notifications")
include(":core-alarms")
include(":core-scan")
include(":core-security")
include(":core-backup")
include(":core-cloud")
include(":core-finance")
include(":core-bank")
include(":core-mobility")
include(":core-shopping")
include(":core-organize")
include(":core-location")
include(":core-maps")
include(":core-ai")
include(":core-cleandroid")
include(":core-iptv")
include(":core-devicetools")
include(":core-finder")
include(":core-cyberlab")
include(":feature-inbox")
include(":feature-documents")
include(":feature-finance")
include(":feature-work")
include(":feature-mobility")
include(":feature-shopping")
include(":feature-family")
include(":feature-health")
include(":feature-home")
include(":feature-orders")
include(":feature-ai")
include(":feature-planner")
include(":feature-tools")
include(":feature-records")
include(":feature-cleandroid")
include(":feature-iptv")
include(":feature-devicetools")
include(":feature-finder")
include(":feature-cyberlab")
// Funcionalidades (nodos de producto)
include(":feature-dashboard")
include(":feature-countdown")
include(":feature-reminders")
include(":feature-notes")
include(":feature-calendar")
include(":feature-settings")
}
include(":ios-shared")
