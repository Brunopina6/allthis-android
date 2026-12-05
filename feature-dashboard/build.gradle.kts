plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.dashboard" }

dependencies {
    // Foto de la cuenta atrás en la tarjeta grande del diseño nuevo de Inicio (vista previa).
    implementation(libs.coil.compose)
}
