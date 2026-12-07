package com.allthis.ios

import androidx.compose.runtime.remember
import androidx.compose.ui.uikit.OnFocusBehavior
import androidx.compose.ui.window.ComposeUIViewController
import com.allthis.ios.data.Store
import platform.UIKit.UIViewController

/** Punto de entrada que usa la app de iPhone (iosApp/AllThis/AllThisApp.swift). */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Suppress("FunctionName", "unused")
fun MainViewController(): UIViewController = ComposeUIViewController(
    configure = {
        // La app ya deja sitio al teclado (márgenes de la ventana); que iOS no desplace además la pantalla.
        onFocusBehavior = OnFocusBehavior.DoNothing
        // Gesto de iOS de deslizar desde el borde para volver.
        enableBackGesture = true
    },
) { AllThisIosApp(remember { Store() }) }
