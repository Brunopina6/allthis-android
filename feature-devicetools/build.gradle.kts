plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.devicetools" }

dependencies {
    // Lógica pura de Device Tools (comandos en lista blanca, IP privada, analizadores, catálogo y plan). Nunca otro feature.
    implementation(project(":core-devicetools"))
    // Cliente ADB (Apache-2.0). Conexión TCP clásica con la clave RSA propia de AllThis.
    implementation(libs.dadb)
}
