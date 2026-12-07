plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

// Device Tools (NODE-DEV): lógica pura y comprobable sin Android ni red. Constructor de comandos con lista blanca
// (ningún texto libre llega al shell del TV), validación de IP privada, analizadores de salidas, clave ADB,
// catálogo y plan de optimización reversible. La conexión ADB real (dadb) vive en feature-devicetools.
dependencies {
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
