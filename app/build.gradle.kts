plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "com.allthis.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.allthis.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 32
        versionName = "0.9.21"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // Clave de PRUEBAS (la de la app instalada en el móvil del propietario), siempre FUERA del repositorio.
        // Se activa con `allthis.testKeystore=<ruta>` en ~/.gradle/gradle.properties. Es una clave de depuración estándar
        // (alias androiddebugkey, contraseña android); se pueden cambiar con allthis.testKeystore.password / .alias.
        providers.gradleProperty("allthis.testKeystore").orNull?.let { path ->
            create("allthisTest") {
                storeFile = file(path)
                storePassword = providers.gradleProperty("allthis.testKeystore.password").getOrElse("android")
                keyAlias = providers.gradleProperty("allthis.testKeystore.alias").getOrElse("androiddebugkey")
                keyPassword = providers.gradleProperty("allthis.testKeystore.password").getOrElse("android")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Firma de producción: configurar keystore.properties (no versionado). Sin él se firma con la clave debug
            // SOLO para poder probar la APK optimizada; no publicar esa APK.
            signingConfig = signingConfigs.findByName("allthisTest") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // El OCR offline (ML Kit empaquetado) añade ~11 MB de librería nativa por ABI: se generan APK por ABI
    // (para instalar en un móvil basta app-arm64-v8a-release.apk) además de la universal.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }
    testOptions.unitTests.isIncludeAndroidResources = true
    packaging.resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    // Tablas de criptografía post-cuántica de BouncyCastle (llega con PDFBox): AllThis no las usa y ocupan ~8 MB.
    packaging.resources.excludes += "org/bouncycastle/pqc/**"
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core-common"))
    implementation(project(":core-designsystem"))
    implementation(project(":core-database"))
    implementation(project(":core-data"))
    implementation(project(":core-notifications"))
    implementation(project(":core-alarms"))
    implementation(project(":feature-dashboard"))
    implementation(project(":feature-countdown"))
    implementation(project(":feature-reminders"))
    implementation(project(":feature-notes"))
    implementation(project(":feature-calendar"))
    implementation(project(":feature-settings"))
    implementation(project(":feature-inbox"))
    implementation(project(":feature-documents"))
    implementation(project(":feature-finance"))
    implementation(project(":feature-work"))
    implementation(project(":feature-mobility"))
    implementation(project(":feature-shopping"))
    implementation(project(":feature-family"))
    implementation(project(":feature-health"))
    implementation(project(":feature-home"))
    implementation(project(":feature-orders"))
    implementation(project(":feature-ai"))
    implementation(project(":feature-planner"))
    implementation(project(":feature-tools"))
    implementation(project(":feature-records"))
    implementation(project(":feature-cleandroid"))
    implementation(project(":feature-iptv"))
    implementation(project(":feature-devicetools"))
    implementation(project(":feature-finder"))
    implementation(project(":feature-cyberlab"))
    testImplementation(project(":core-ai"))
    testImplementation(project(":core-iptv"))
    implementation(project(":core-location"))
    implementation(project(":core-maps"))
    implementation(project(":core-bank"))
    implementation(project(":core-scan"))
    implementation(project(":core-security"))
    implementation(project(":core-backup"))
    implementation(project(":core-cloud"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    // Widget de escritorio (A10).
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.lifecycle.process)
    // Tema AppCompat: lo exige el diálogo de huella de androidx.biometric en Android 8–9.
    implementation(libs.androidx.appcompat)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}

roborazzi { outputDir.set(file("screenshots")) }
