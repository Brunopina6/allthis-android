plugins {
    alias(libs.plugins.allthis.android.library)
}

android {
    namespace = "com.allthis.core.backup"
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    api(project(":core-data"))
    implementation(project(":core-common"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.work.runtime)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.work.testing)
}
