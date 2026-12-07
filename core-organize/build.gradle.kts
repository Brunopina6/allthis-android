plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core-common"))
    // Garaje (0.9.21): distancia en línea recta y coordenadas de core-mobility (JVM puro, sin ciclos).
    implementation(project(":core-mobility"))
    testImplementation(libs.junit)
}
