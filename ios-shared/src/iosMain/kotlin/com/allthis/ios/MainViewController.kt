package com.allthis.ios

import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import com.allthis.ios.data.Store
import platform.UIKit.UIViewController

/** Punto de entrada que usa la app de iPhone (iosApp/ContentView.swift). */
@Suppress("FunctionName", "unused")
fun MainViewController(): UIViewController = ComposeUIViewController { AllThisIosApp(remember { Store() }) }
