plugins {
    alias(libs.plugins.allthis.android.library)
    alias(libs.plugins.allthis.android.compose)
}

android { namespace = "com.allthis.core.designsystem" }

dependencies {
    implementation(project(":core-common"))
    api(libs.compose.material3)
    api(libs.compose.material.icons)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
}
