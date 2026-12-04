plugins {
    alias(libs.plugins.allthis.android.library)
    alias(libs.plugins.allthis.android.compose)
}

android { namespace = "com.allthis.core.maps" }

dependencies {
    implementation(project(":core-common"))
    implementation(project(":core-designsystem"))
    api(project(":core-mobility"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.osmdroid)
}
