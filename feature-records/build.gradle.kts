plugins {
    alias(libs.plugins.allthis.android.feature)
}

android { namespace = "com.allthis.feature.records" }

// 0.9.18 · Registros personales y ciclo menstrual. Solo depende de core-* (nunca de otro feature).
dependencies {
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
