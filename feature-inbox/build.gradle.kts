plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.inbox" }

dependencies {
    implementation(libs.coil.compose)
}
