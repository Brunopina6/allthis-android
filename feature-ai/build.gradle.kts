plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.ai" }

dependencies {
    implementation(project(":core-ai"))
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
