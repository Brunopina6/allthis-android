plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.planner" }

dependencies {
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
