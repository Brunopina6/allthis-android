plugins {
    alias(libs.plugins.allthis.android.library)
}

android { namespace = "com.allthis.core.notifications" }

dependencies {
    implementation(libs.androidx.core.ktx)
}
