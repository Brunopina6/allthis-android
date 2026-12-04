plugins {
    alias(libs.plugins.allthis.android.library)
}

android { namespace = "com.allthis.core.ai" }

dependencies {
    implementation(project(":core-common"))
    implementation(project(":core-data"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    // Motor local de Google (Apache 2.0). Solo se usa si el usuario activa la IA y descarga un modelo.
    implementation(libs.litertlm.android)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)
}
