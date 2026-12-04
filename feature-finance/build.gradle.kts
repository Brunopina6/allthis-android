plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.finance" }

dependencies {
    implementation(project(":core-scan"))
    implementation(project(":core-bank"))
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
