plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.cleandroid" }

dependencies {
    // Lógica pura de CleanDroid (políticas, duplicados, tamaños, revisión e historial). Nunca otro feature.
    implementation(project(":core-cleandroid"))
}
