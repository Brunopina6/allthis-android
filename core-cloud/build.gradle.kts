plugins {
    alias(libs.plugins.allthis.android.library)
}

android {
    namespace = "com.allthis.core.cloud"
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    // NODE-NUB: copias en Google Drive. Depende de core-backup (la copia ya cifrada); ningún feature depende de otro.
    api(project(":core-backup"))
    implementation(project(":core-data"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.play.services.auth)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
