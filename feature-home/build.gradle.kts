plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.home" }

dependencies {
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
