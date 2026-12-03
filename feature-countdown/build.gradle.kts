plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.countdown" }

dependencies {
    implementation(project(":core-alarms"))
    implementation(libs.coil.compose)
    implementation(libs.androidx.activity.compose)
}
