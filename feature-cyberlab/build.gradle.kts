plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.cyberlab" }

dependencies {
    // Lógica pura de CyberLab (IP privadas, barrido, puertos, URL, hashes, informes…). Nunca otro feature.
    implementation(project(":core-cyberlab"))
    // Lector de QR (Play Services y desde una foto): servicio compartido, no es otro feature.
    implementation(project(":core-scan"))
    implementation(libs.androidx.core.ktx)
}
