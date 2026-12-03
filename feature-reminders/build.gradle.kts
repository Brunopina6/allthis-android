plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.reminders" }

dependencies {
    implementation(project(":core-alarms"))
    implementation(libs.androidx.activity.compose)
}
