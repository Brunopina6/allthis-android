plugins {
    alias(libs.plugins.allthis.android.library)
    alias(libs.plugins.allthis.android.compose)
}

android { namespace = "com.allthis.core.alarms" }

dependencies {
    implementation(project(":core-common"))
    implementation(project(":core-data"))
    implementation(project(":core-notifications"))
    implementation(project(":core-designsystem"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.work.runtime)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
