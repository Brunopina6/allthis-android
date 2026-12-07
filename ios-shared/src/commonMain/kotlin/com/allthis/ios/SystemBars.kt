package com.allthis.ios

import androidx.compose.runtime.Composable

/** Barra de estado clara u oscura según el tema (en iPhone, hora y batería en blanco con los temas oscuros). */
@Composable
expect fun ApplySystemBars(dark: Boolean)
