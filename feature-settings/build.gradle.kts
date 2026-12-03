plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.settings" }

dependencies {
    implementation(project(":core-alarms"))
    implementation(project(":core-notifications"))
}
