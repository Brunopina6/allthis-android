plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

// CleanDroid (NODE-CLN): lógica pura y comprobable sin Android (motor de políticas, duplicados, tamaños, revisión e historial).
// No borra nada: solo clasifica y propone. La única acción la ejecuta feature-cleandroid con la papelera del sistema.
dependencies {
    testImplementation(libs.junit)
}
