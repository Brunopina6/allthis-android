plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

// CyberLab (NODE-CYB): lógica pura y comprobable de uso DEFENSIVO sobre la red y los equipos propios
// (IP privadas y subredes, barrido suave limitado, puertos de un equipo autorizado, análisis de URL, hashes,
// tipos por bytes, contraseñas, certificados, señales de APK e informes).
// Sin dependencias de Android; las pruebas usan sockets en 127.0.0.1, nunca Internet ni la red real.
dependencies {
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
