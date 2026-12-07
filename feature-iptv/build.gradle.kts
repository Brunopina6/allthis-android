plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.iptv" }

dependencies {
    // Lógica pura del IPTV Analyzer (parser, secretos, anti-SSRF, diagnóstico).
    implementation(project(":core-iptv"))
    // OCR local compartido (servicio, no es otro feature).
    implementation(project(":core-scan"))
    implementation(libs.androidx.core.ktx)
}
