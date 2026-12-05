plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.tools" }

dependencies {
    // Lector y generador de QR (servicio compartido; no es otro feature).
    implementation(project(":core-scan"))
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
