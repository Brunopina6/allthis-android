plugins {
    alias(libs.plugins.allthis.android.library)
}

android { namespace = "com.allthis.core.data" }

dependencies {
    api(project(":core-common"))
    api(project(":core-database"))
    api(project(":core-security"))
    api(project(":core-finance"))
    api(project(":core-mobility"))
    api(project(":core-shopping"))
    api(project(":core-organize"))
    api(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
