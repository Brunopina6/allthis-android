plugins {
    alias(libs.plugins.allthis.android.library)
}

android { namespace = "com.allthis.core.security" }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    // Huella / credencial del dispositivo. Requiere FragmentActivity.
    api(libs.androidx.biometric)
    api(libs.androidx.fragment.ktx)
}
