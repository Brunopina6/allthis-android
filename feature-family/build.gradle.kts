plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.family" }

dependencies {
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
