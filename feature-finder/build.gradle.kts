plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.finder" }

dependencies {
    // Lógica pura de File Finder (versiones, búsqueda, GitHub, verificación). Nunca otro feature.
    implementation(project(":core-finder"))
    // Avisos de versiones nuevas con el sistema de notificaciones de AllThis.
    implementation(project(":core-notifications"))
    implementation(libs.androidx.work.runtime)
}
