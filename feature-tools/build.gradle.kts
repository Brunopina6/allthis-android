plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.tools" }

dependencies {
    // Lector y generador de QR (servicio compartido; no es otro feature).
    implementation(project(":core-scan"))
    // PDF e imágenes: unir y sacar páginas sin perder el texto (Apache 2.0) y quitar la ubicación de las fotos.
    implementation(libs.pdfbox.android)
    implementation(libs.androidx.exifinterface)
    // Traductor sin conexión: modelos de ML Kit (gratuitos) que se descargan solo si el usuario lo pide.
    implementation(libs.mlkit.translate)
    implementation(libs.mlkit.language.id)
    implementation(libs.kotlinx.coroutines.play.services)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
