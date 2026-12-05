plugins {
    alias(libs.plugins.allthis.android.library)
    alias(libs.plugins.allthis.android.compose)
}

android { namespace = "com.allthis.core.scan" }

dependencies {
    implementation(project(":core-common"))
    implementation(project(":core-data"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.exifinterface)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    // OCR incluido en la APK (funciona sin conexión y sin Google Play Services).
    implementation(libs.mlkit.text.recognition)
    // Escáner de documentos y de códigos: interfaz de Google Play Services, sin permiso de cámara en AllThis.
    implementation(libs.mlkit.document.scanner)
    implementation(libs.mlkit.code.scanner)
    // Generar códigos QR en el propio móvil.
    implementation(libs.zxing.core)
}
