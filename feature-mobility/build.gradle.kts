plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.mobility" }

dependencies {
    implementation(project(":core-maps"))
    implementation(project(":core-location"))
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
