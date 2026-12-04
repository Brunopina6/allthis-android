plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.shopping" }

dependencies {
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
