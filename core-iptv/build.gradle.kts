plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

// IPTV Analyzer (NODE-IPT): lógica pura y comprobable (parser M3U, secretos, anti-SSRF, diagnóstico con HttpURLConnection).
// Sin dependencias de Android ni bibliotecas de red de terceros; las pruebas usan un servidor local del JDK, nunca Internet.
dependencies {
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
