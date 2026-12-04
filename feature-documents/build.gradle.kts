plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.documents" }

dependencies {
    implementation(project(":core-scan"))
    implementation(libs.coil.compose)
}
