plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.settings" }

dependencies {
    implementation(project(":core-alarms"))
    implementation(project(":core-notifications"))
    implementation(project(":core-backup"))
    implementation(project(":core-cloud"))
    implementation(project(":core-security"))
    implementation(libs.androidx.work.runtime)
    implementation(libs.coil.compose)
}
