plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.work" }

dependencies {
    implementation(project(":core-scan"))
}
