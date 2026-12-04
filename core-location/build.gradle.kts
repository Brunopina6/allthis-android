plugins {
    alias(libs.plugins.allthis.android.library)
    alias(libs.plugins.allthis.android.compose)
}

android { namespace = "com.allthis.core.location" }

dependencies {
    implementation(project(":core-common"))
    implementation(project(":core-data"))
    implementation(project(":core-notifications"))
    implementation(project(":core-alarms"))
    implementation(project(":core-designsystem"))
    implementation(project(":core-maps"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.play.services.location)
    implementation(libs.kotlinx.coroutines.play.services)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
