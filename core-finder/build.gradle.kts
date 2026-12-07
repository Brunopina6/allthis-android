plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

// File Finder (NODE-FND): lógica pura y comprobable sin Android ni red (versiones, búsqueda, filtros, orden y agrupación,
// lector del JSON de la API REST oficial de GitHub, límite de tasa, nombres seguros, tipo real por bytes mágicos,
// SHA-256 y seguimiento de versiones). La red va tras la interfaz FinderHttp: las pruebas usan respuestas sintéticas.
dependencies {
    implementation(project(":core-common"))
    testImplementation(libs.junit)
}
